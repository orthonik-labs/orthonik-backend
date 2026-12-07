package com.orthonik.backend.modules.transaction;

import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.identity.security.JwtService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Not @Transactional: each request must commit or roll back as in production. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MoneyMovementApiIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;
    private MoneyTestData data;

    private UUID senderId;
    private UUID senderWallet;
    private String senderToken;
    private UUID recipientId;
    private UUID recipientWallet;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        data = new MoneyTestData(jdbcTemplate, jwtService);

        senderId = data.insertUser("sender@example.com");
        senderWallet = data.insertWallet(senderId, "BDT");
        senderToken = data.bearer(senderId, "sender@example.com");
        recipientId = data.insertUser("recipient@example.com");
        recipientWallet = data.insertWallet(recipientId, "BDT");
    }

    @AfterEach
    void cleanUp() {
        data.cleanUp();
    }

    @Test
    void topUpCreditsWalletAndWritesBalancedEntries() throws Exception {
        topUp("key-1", senderWallet, "100")
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/api/v1/transactions/")))
                .andExpect(jsonPath("$.type").value("TOPUP"))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.amount").value("100.0000"));

        assertThat(data.balance(senderWallet)).isEqualByComparingTo("100");
        assertThat(data.systemBalance("BDT")).isEqualByComparingTo("-100");
        data.assertLedgerConsistent();

        // One history row for the user, with no counterparty because the other side is the system wallet.
        assertThat(data.participantCount()).isEqualTo(1);
        Map<String, Object> row = data.participant(senderId, "CREDIT");
        assertThat(row.get("wallet_id")).isEqualTo(senderWallet);
        assertThat((BigDecimal) row.get("balance_after")).isEqualByComparingTo("100");
        assertThat(row.get("counterparty_user_id")).isNull();
        data.assertParticipantsConsistent();
    }

    @Test
    void withdrawalDebitsWallet() throws Exception {
        fund("100");

        withdraw("key-1", senderWallet, "40").andExpect(status().isCreated());

        assertThat(data.balance(senderWallet)).isEqualByComparingTo("60");
        data.assertLedgerConsistent();

        // The top-up row and the withdrawal row.
        assertThat(data.participantCount()).isEqualTo(2);
        Map<String, Object> row = data.participant(senderId, "DEBIT");
        assertThat(row.get("wallet_id")).isEqualTo(senderWallet);
        assertThat((BigDecimal) row.get("balance_after")).isEqualByComparingTo("60");
        assertThat(row.get("counterparty_user_id")).isNull();
        data.assertParticipantsConsistent();
    }

    @Test
    void rejectedWithdrawalStoresNothingAndKeyCanBeRetried() throws Exception {
        withdraw("key-1", senderWallet, "40")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
        assertThat(data.transactionCount()).isZero();
        assertThat(data.participantCount()).isZero();

        fund("100");
        withdraw("key-1", senderWallet, "40").andExpect(status().isCreated());
    }

    @Test
    void transferMovesMoneyBetweenUsers() throws Exception {
        fund("100");

        transfer("key-1", senderWallet, recipientWallet, "30")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TRANSFER"));

        assertThat(data.balance(senderWallet)).isEqualByComparingTo("70");
        assertThat(data.balance(recipientWallet)).isEqualByComparingTo("30");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT initiated_by FROM transactions WHERE type = 'TRANSFER'", UUID.class))
                .isEqualTo(senderId);
        data.assertLedgerConsistent();

        // The top-up row plus one row per side of the transfer.
        assertThat(data.participantCount()).isEqualTo(3);
        Map<String, Object> sent = data.participant(senderId, "DEBIT");
        assertThat(sent.get("wallet_id")).isEqualTo(senderWallet);
        assertThat((BigDecimal) sent.get("balance_after")).isEqualByComparingTo("70");
        assertThat(sent.get("counterparty_user_id")).isEqualTo(recipientId);
        Map<String, Object> received = data.participant(recipientId, "CREDIT");
        assertThat(received.get("wallet_id")).isEqualTo(recipientWallet);
        assertThat((BigDecimal) received.get("balance_after")).isEqualByComparingTo("30");
        assertThat(received.get("counterparty_user_id")).isEqualTo(senderId);
        data.assertParticipantsConsistent();
    }

    @Test
    void transferToAnotherCurrencyIsRejected() throws Exception {
        UUID usdWallet = data.insertWallet(recipientId, "USD");
        fund("100");

        transfer("key-1", senderWallet, usdWallet, "10")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));
    }

    @Test
    void transferToFrozenUserIsRolledBack() throws Exception {
        fund("100");
        data.freezeUser(recipientId);

        transfer("key-1", senderWallet, recipientWallet, "30")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("RECIPIENT_NOT_ACTIVE"));

        assertThat(data.balance(senderWallet)).isEqualByComparingTo("100");
        assertThat(data.balance(recipientWallet)).isEqualByComparingTo("0");
        data.assertLedgerConsistent();

        // Only the funding top-up is left. The rolled-back transfer wrote no history rows.
        assertThat(data.participantCount()).isEqualTo(1);
    }

    @Test
    void frozenUserCannotMoveMoney() throws Exception {
        data.freezeUser(senderId);

        topUp("key-1", senderWallet, "10")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("USER_NOT_ACTIVE"));
    }

    @Test
    void anotherUsersWalletIsNotFound() throws Exception {
        topUp("key-1", recipientWallet, "10")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WALLET_NOT_FOUND"));
    }

    @Test
    void systemWalletCannotReceiveTransfer() throws Exception {
        UUID systemWallet = jdbcTemplate.queryForObject(
                "SELECT id FROM wallets WHERE type = 'SYSTEM' AND currency = 'BDT'", UUID.class);
        fund("100");

        transfer("key-1", senderWallet, systemWallet, "10")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WALLET_NOT_FOUND"));
    }

    @Test
    void sameKeyAndBodyReturnsOriginalResponseOnce() throws Exception {
        String first = topUp("key-1", senderWallet, "100")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        topUp("key-1", senderWallet, "100.00")
                .andExpect(status().isCreated())
                .andExpect(content().json(first));

        assertThat(data.balance(senderWallet)).isEqualByComparingTo("100");
        assertThat(data.transactionCount()).isEqualTo(1);
        assertThat(data.participantCount()).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentBodyIsConflict() throws Exception {
        topUp("key-1", senderWallet, "100").andExpect(status().isCreated());

        topUp("key-1", senderWallet, "200")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void missingIdempotencyKeyIsBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/top-ups")
                        .header(HttpHeaders.AUTHORIZATION, senderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(movementBody(senderWallet, "10")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void zeroAmountIsRejected() throws Exception {
        topUp("key-1", senderWallet, "0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/top-ups")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(movementBody(senderWallet, "10")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void amountAbovePerTransactionLimitIsRejected() throws Exception {
        topUp("key-1", senderWallet, "25000.0001")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PER_TRANSACTION_LIMIT_EXCEEDED"));
    }

    @Test
    void dailyLimitRejectionMovesNoMoney() throws Exception {
        topUp("key-1", senderWallet, "25000").andExpect(status().isCreated());
        topUp("key-2", senderWallet, "25000").andExpect(status().isCreated());

        topUp("key-3", senderWallet, "1")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));

        assertThat(data.balance(senderWallet)).isEqualByComparingTo("50000");
        data.assertLedgerConsistent();
    }

    @Test
    void limitsShowTodaysUsage() throws Exception {
        fund("100");

        mockMvc.perform(get("/api/v1/limits").header(HttpHeaders.AUTHORIZATION, senderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limits[?(@.currency == 'BDT' && @.type == 'TOPUP')].usedToday")
                        .value("100.0000"))
                .andExpect(jsonPath("$.limits[?(@.currency == 'BDT' && @.type == 'TOPUP')].remainingToday")
                        .value("49900.0000"));
    }

    private void fund(String amount) throws Exception {
        topUp("fund-key", senderWallet, amount).andExpect(status().isCreated());
    }

    private ResultActions topUp(String key, UUID walletId, String amount) throws Exception {
        return send("/api/v1/top-ups", key, movementBody(walletId, amount));
    }

    private ResultActions withdraw(String key, UUID walletId, String amount) throws Exception {
        return send("/api/v1/withdrawals", key, movementBody(walletId, amount));
    }

    private ResultActions transfer(String key, UUID source, UUID destination, String amount) throws Exception {
        return send("/api/v1/transfers", key, """
                {"sourceWalletId":"%s","destinationWalletId":"%s","amount":"%s"}
                """.formatted(source, destination, amount));
    }

    private String movementBody(UUID walletId, String amount) {
        return """
                {"walletId":"%s","amount":"%s"}
                """.formatted(walletId, amount);
    }

    private ResultActions send(String url, String key, String body) throws Exception {
        return mockMvc.perform(post(url)
                .header(HttpHeaders.AUTHORIZATION, senderToken)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}