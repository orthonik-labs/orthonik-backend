package com.orthonik.backend.modules.wallet;

import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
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
class WalletCreationConcurrencyTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    private UUID userId;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void concurrentCreatesProduceExactlyOneWallet() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (email, password_hash, full_name) "
                        + "VALUES ('race@example.com', 'hash', 'Test User') RETURNING id",
                UUID.class);
        String token = "Bearer " + jwtService.generateAccessToken(
                UserDetailsImpl.fromClaims(userId, "race@example.com", "USER"));

        int requests = 8;
        CountDownLatch start = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
            Callable<Integer> create = () -> {
                start.await();
                return mockMvc.perform(post("/api/v1/wallets")
                                .header(HttpHeaders.AUTHORIZATION, token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"currency\":\"BDT\"}"))
                        .andReturn().getResponse().getStatus();
            };
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                results.add(executor.submit(create));
            }
            start.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
        }

        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
        Integer wallets = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM wallets WHERE user_id = ?", Integer.class, userId);
        assertThat(wallets).isEqualTo(1);
    }
}
