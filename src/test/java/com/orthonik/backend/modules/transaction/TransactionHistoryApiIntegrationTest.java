package com.orthonik.backend.modules.transaction;

import com.jayway.jsonpath.JsonPath;
import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class TransactionHistoryApiIntegrationTest {

    private static final Instant T1 = Instant.parse("2025-01-31T17:59:59Z"); // 31 Jan 23:59:59 Dhaka
    private static final Instant T2 = Instant.parse("2025-01-31T18:30:00Z"); // 1 Feb 00:30 Dhaka
    private static final Instant T3 = Instant.parse("2025-02-10T05:00:00Z");
    private static final Instant T4 = Instant.parse("2025-02-10T06:00:00Z");
    private static final Instant T5 = Instant.parse("2025-02-11T05:00:00Z");

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;
    private UUID alice;
    private UUID bob;
    private UUID carol;
    // Alice's rows, oldest to newest: tx1 transfer to Bob, tx2 top-up, tx3 withdrawal,
    // tx4 USD top-up, tx5 FAILED transfer from Bob.
    private UUID tx1;
    private UUID tx2;
    private UUID tx3;
    private UUID tx4;
    private UUID tx5;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();

        TransactionSeeder seed = new TransactionSeeder(jdbcTemplate);
        alice = seed.user("alice@example.com", "Alice Rahman");
        bob = seed.user("bob@example.com", "Bob Karim");
        carol = seed.user("carol@example.com", "Carol Das");
        UUID aliceBdt = seed.wallet(alice, "BDT");
        UUID aliceUsd = seed.wallet(alice, "USD");
        UUID bobBdt = seed.wallet(bob, "BDT");

        tx1 = seed.transfer("COMPLETED", "BDT", new BigDecimal("500.0000"), T1,
                alice, aliceBdt, new BigDecimal("500.0000"), bob, bobBdt, new BigDecimal("500.0000"));
        tx2 = seed.topUp("BDT", new BigDecimal("1000.0000"), T2, alice, aliceBdt, new BigDecimal("1500.0000"));
        tx3 = seed.withdrawal("BDT", new BigDecimal("200.0000"), T3, alice, aliceBdt, new BigDecimal("1300.0000"));
        tx4 = seed.topUp("USD", new BigDecimal("10.0000"), T4, alice, aliceUsd, new BigDecimal("10.0000"));
        tx5 = seed.transfer("FAILED", "BDT", new BigDecimal("50.0000"), T5,
                bob, bobBdt, new BigDecimal("450.0000"), alice, aliceBdt, new BigDecimal("1350.0000"));
    }

    private String bearer(UUID userId, String email) {
        return "Bearer " + jwtService.generateAccessToken(UserDetailsImpl.fromClaims(userId, email, "USER"));
    }

    private ResultActions asAlice(String query) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/transactions" + query)
                .header("Authorization", bearer(alice, "alice@example.com")));
    }

    private ResultActions asBob(String query) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/transactions" + query)
                .header("Authorization", bearer(bob, "bob@example.com")));
    }

    @Test
    void senderSeesTheRecipientWithFullEmail() throws Exception {
        asAlice("?type=TRANSFER&status=COMPLETED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx1.toString()))
                .andExpect(jsonPath("$.content[0].direction").value("DEBIT"))
                .andExpect(jsonPath("$.content[0].amount").value("500.0000"))
                .andExpect(jsonPath("$.content[0].counterparty.fullName").value("Bob Karim"))
                .andExpect(jsonPath("$.content[0].counterparty.email").value("bob@example.com"));
    }

    @Test
    void recipientSeesTheSender() throws Exception {
        asBob("?type=TRANSFER&status=COMPLETED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx1.toString()))
                .andExpect(jsonPath("$.content[0].direction").value("CREDIT"))
                .andExpect(jsonPath("$.content[0].counterparty.fullName").value("Alice Rahman"))
                .andExpect(jsonPath("$.content[0].counterparty.email").value("alice@example.com"));
    }

    @Test
    void topUpHasNoCounterparty() throws Exception {
        String body = asAlice("?type=TOPUP&currency=BDT").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> item = JsonPath.read(body, "$.content[0]");
        assertThat(item.get("id")).isEqualTo(tx2.toString());
        assertThat(item.get("direction")).isEqualTo("CREDIT");
        assertThat(item.get("counterparty")).isNull();
    }

    @Test
    void listsEveryRowNewestFirst() throws Exception {
        asAlice("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.content[0].id").value(tx5.toString()))
                .andExpect(jsonPath("$.content[1].id").value(tx4.toString()))
                .andExpect(jsonPath("$.content[2].id").value(tx3.toString()))
                .andExpect(jsonPath("$.content[3].id").value(tx2.toString()))
                .andExpect(jsonPath("$.content[4].id").value(tx1.toString()));
    }

    @Test
    void filtersByTypeStatusAndCurrency() throws Exception {
        asAlice("?type=WITHDRAWAL").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx3.toString()));
        asAlice("?status=FAILED").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx5.toString()));
        asAlice("?currency=USD").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx4.toString()));
        asAlice("?currency=usd").andExpect(jsonPath("$.totalElements").value(1));
        asAlice("?currency=BDT").andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    void dateFilterUsesAsiaDhakaDays() throws Exception {
        // T2 is 1 Feb in Dhaka, even though it is still 31 Jan in UTC.
        asAlice("?from=2025-02-01&to=2025-02-01").andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx2.toString()));
        // T1 is 31 Jan 23:59:59 in Dhaka.
        asAlice("?from=2025-01-31&to=2025-01-31").andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx1.toString()));
        asAlice("?from=2025-02-01").andExpect(jsonPath("$.totalElements").value(4));
        asAlice("?to=2025-01-31").andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void usersOnlySeeTheirOwnRows() throws Exception {
        asBob("").andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/transactions")
                        .header("Authorization", bearer(carol, "carol@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void pagesResults() throws Exception {
        asAlice("?size=2&page=0").andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content[0].id").value(tx5.toString()));
        asAlice("?size=2&page=2").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tx1.toString()));
    }

    @Test
    void capsThePageSizeAndIgnoresSortParameters() throws Exception {
        asAlice("?size=500").andExpect(status().isOk()).andExpect(jsonPath("$.size").value(100));
        asAlice("?sort=amount,asc").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(tx5.toString()));
    }

    @Test
    void rejectsInvalidFilters() throws Exception {
        asAlice("?from=2025-02-02&to=2025-02-01").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        asAlice("?from=not-a-date").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        asAlice("?type=NOPE").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        asAlice("?currency=BD").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/transactions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}