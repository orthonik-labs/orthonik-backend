package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.identity.dto.LoginRequest;
import com.orthonik.backend.modules.identity.dto.RegisterRequest;
import com.orthonik.backend.modules.identity.entity.RefreshToken;
import com.orthonik.backend.modules.identity.entity.RefreshTokenStatus;
import com.orthonik.backend.modules.identity.exception.InvalidRefreshTokenException;
import com.orthonik.backend.modules.identity.repository.RefreshTokenRepository;
import com.orthonik.backend.modules.user.dto.UserResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The race test cannot run inside a test transaction: the two threads need to see committed data.
 * So it commits real rows with a unique email and deletes them afterwards.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RefreshTokenConcurrencyIntegrationTest {

    private static final String PASSWORD = "S3cret-pass";

    @Autowired
    private AuthService authService;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final String email = "race-" + UUID.randomUUID() + "@example.com";
    private UUID userId;

    @BeforeEach
    void setUp() {
        UserResponse user = authService.register(new RegisterRequest(email, PASSWORD, "Race Tester"));
        userId = user.id();
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("delete from refresh_tokens where user_id = ?", userId);
        jdbcTemplate.update("delete from users where id = ?", userId);
    }

    @Test
    void twoSimultaneousRefreshesWithTheSameToken_onlyOneSucceeds() throws Exception {
        String token = authService.login(new LoginRequest(email, PASSWORD)).refreshToken().token();

        int threads = 2;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier startTogether = new CyclicBarrier(threads);
        List<Object> outcomes = new ArrayList<>();
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<Object> task = () -> {
                    startTogether.await(10, TimeUnit.SECONDS);
                    try {
                        return authService.refresh(token);
                    } catch (InvalidRefreshTokenException e) {
                        return e;
                    }
                };
                futures.add(pool.submit(task));
            }
            for (Future<Object> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        long successes = outcomes.stream().filter(AuthResult.class::isInstance).count();
        long rejections = outcomes.stream().filter(InvalidRefreshTokenException.class::isInstance).count();
        assertThat(successes).as("exactly one refresh may win").isEqualTo(1);
        assertThat(rejections).as("the other one must be rejected").isEqualTo(1);

        // Strict reuse detection: the loser looks exactly like a replay, so the session is revoked
        // and not even the winner's new token stays usable. A frontend must send one refresh at a time.
        List<RefreshToken> tokens = refreshTokenRepository.findAll().stream()
                .filter(t -> t.getUserId().equals(userId))
                .toList();
        assertThat(tokens).isNotEmpty();
        assertThat(tokens).noneMatch(t -> t.getStatus() == RefreshTokenStatus.ACTIVE);
    }

    @Test
    void sequentialRefreshes_neverLeaveMoreThanOneActiveToken() {
        String token = authService.login(new LoginRequest(email, PASSWORD)).refreshToken().token();

        for (int i = 0; i < 5; i++) {
            token = authService.refresh(token).refreshToken().token();
        }

        List<RefreshToken> tokens = refreshTokenRepository.findAll().stream()
                .filter(t -> t.getUserId().equals(userId))
                .toList();
        assertThat(tokens).hasSize(6);
        assertThat(tokens).filteredOn(t -> t.getStatus() == RefreshTokenStatus.ACTIVE).hasSize(1);
    }
}