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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Not @Transactional: the threads need committed data and their own transactions. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MoneyMovementConcurrencyTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private MockMvc mockMvc;
    private MoneyTestData data;

    private UUID walletA;
    private String tokenA;
    private UUID walletB;
    private String tokenB;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        data = new MoneyTestData(jdbcTemplate, jwtService);

        UUID userA = data.insertUser("a@example.com");
        walletA = data.insertWallet(userA, "BDT");
        tokenA = data.bearer(userA, "a@example.com");
        UUID userB = data.insertUser("b@example.com");
        walletB = data.insertWallet(userB, "BDT");
        tokenB = data.bearer(userB, "b@example.com");
    }

    @AfterEach
    void cleanUp() {
        data.cleanUp();
    }

    @Test
    void parallelWithdrawalsCannotOverspend() throws Exception {
        fund(tokenA, walletA, "100");

        List<Callable<MockHttpServletResponse>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String key = "withdraw-" + i;
            requests.add(() -> send(tokenA, "/api/v1/withdrawals", key, movementBody(walletA, "30")));
        }
        List<MockHttpServletResponse> responses = runTogether(requests);

        assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(3);
        assertThat(responses).filteredOn(r -> r.getStatus() == 422).hasSize(5);
        assertThat(data.balance(walletA)).isEqualByComparingTo("10");
        data.assertLedgerConsistent();

        // The funding top-up plus the 3 withdrawals that succeeded. The 5 rejected ones left nothing.
        assertThat(data.participantCount()).isEqualTo(4);
        data.assertParticipantsConsistent();
    }

    @Test
    void oppositeTransfersDoNotDeadlock() throws Exception {
        fund(tokenA, walletA, "1000");
        fund(tokenB, walletB, "1000");

        List<Callable<MockHttpServletResponse>> requests = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String key = "transfer-" + i;
            requests.add(() -> send(tokenA, "/api/v1/transfers", key, transferBody(walletA, walletB, "10")));
            requests.add(() -> send(tokenB, "/api/v1/transfers", key, transferBody(walletB, walletA, "10")));
        }
        List<MockHttpServletResponse> responses = runTogether(requests);

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(201);
        assertThat(data.balance(walletA)).isEqualByComparingTo("1000");
        assertThat(data.balance(walletB)).isEqualByComparingTo("1000");
        data.assertLedgerConsistent();

        // 2 funding top-ups plus 20 transfers with one row per side.
        assertThat(data.participantCount()).isEqualTo(42);
        data.assertParticipantsConsistent();
    }

    @Test
    void duplicateKeysExecuteOnlyOnce() throws Exception {
        List<Callable<MockHttpServletResponse>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            requests.add(() -> send(tokenA, "/api/v1/top-ups", "same-key", movementBody(walletA, "100")));
        }
        List<MockHttpServletResponse> responses = runTogether(requests);

        // 201: executed or replayed. 409: arrived while the first was still running.
        assertThat(responses).extracting(MockHttpServletResponse::getStatus)
                .containsAnyOf(201)
                .isSubsetOf(201, 409);
        assertThat(data.transactionCount()).isEqualTo(1);
        assertThat(data.balance(walletA)).isEqualByComparingTo("100");
        data.assertLedgerConsistent();

        assertThat(data.participantCount()).isEqualTo(1);
        data.assertParticipantsConsistent();
    }

    @Test
    void dailyLimitHoldsUnderParallelRequests() throws Exception {
        List<Callable<MockHttpServletResponse>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String key = "top-up-" + i;
            requests.add(() -> send(tokenA, "/api/v1/top-ups", key, movementBody(walletA, "10000")));
        }
        List<MockHttpServletResponse> responses = runTogether(requests);

        assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(5);
        assertThat(responses).filteredOn(r -> r.getStatus() == 422).hasSize(3);
        assertThat(data.balance(walletA)).isEqualByComparingTo("50000");
        data.assertLedgerConsistent();

        assertThat(data.participantCount()).isEqualTo(5);
        data.assertParticipantsConsistent();
    }

    @Test
    void lockTimeoutReturnsConflictAndRetrySucceeds() throws Exception {
        Callable<MockHttpServletResponse> topUp =
                () -> send(tokenA, "/api/v1/top-ups", "locked-key", movementBody(walletA, "10"));

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            // This thread holds the row lock while the request runs on another thread.
            new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                jdbcTemplate.queryForList("SELECT id FROM wallets WHERE id = ? FOR UPDATE", walletA);
                MockHttpServletResponse blocked = await(executor.submit(topUp));
                assertThat(blocked.getStatus()).isEqualTo(409);
                assertThat(body(blocked)).contains("RESOURCE_BUSY");
            });
        }

        assertThat(topUp.call().getStatus()).isEqualTo(201);
        assertThat(data.balance(walletA)).isEqualByComparingTo("10");

        // The blocked attempt wrote nothing, so only the retry left a history row.
        assertThat(data.participantCount()).isEqualTo(1);
        data.assertParticipantsConsistent();
    }

    private void fund(String token, UUID walletId, String amount) throws Exception {
        MockHttpServletResponse response =
                send(token, "/api/v1/top-ups", "fund-key", movementBody(walletId, amount));
        assertThat(response.getStatus()).isEqualTo(201);
    }

    private MockHttpServletResponse send(String token, String url, String key, String body) throws Exception {
        return mockMvc.perform(post(url)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse();
    }

    /** Releases all requests at the same moment and waits for every response. */
    private List<MockHttpServletResponse> runTogether(List<Callable<MockHttpServletResponse>> requests) {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(requests.size())) {
            List<Future<MockHttpServletResponse>> futures = requests.stream()
                    .map(request -> executor.submit(() -> {
                        start.await();
                        return request.call();
                    }))
                    .toList();
            start.countDown();
            return futures.stream().map(this::await).toList();
        }
    }

    private MockHttpServletResponse await(Future<MockHttpServletResponse> future) {
        try {
            return future.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("Request did not complete", e);
        }
    }

    private String body(MockHttpServletResponse response) {
        try {
            return response.getContentAsString();
        } catch (java.io.UnsupportedEncodingException e) {
            throw new AssertionError(e);
        }
    }

    private String movementBody(UUID walletId, String amount) {
        return """
                {"walletId":"%s","amount":"%s"}
                """.formatted(walletId, amount);
    }

    private String transferBody(UUID source, UUID destination, String amount) {
        return """
                {"sourceWalletId":"%s","destinationWalletId":"%s","amount":"%s"}
                """.formatted(source, destination, amount);
    }
}