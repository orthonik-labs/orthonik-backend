package com.orthonik.backend.modules.wallet;

import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import jakarta.servlet.Filter;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class WalletApiIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;
    private UUID userId;
    private String token;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        userId = insertUser("owner@example.com");
        token = "Bearer " + jwtService.generateAccessToken(
                UserDetailsImpl.fromClaims(userId, "owner@example.com", "USER"));
    }

    @Test
    void createReturnsActiveWalletWithZeroBalance() throws Exception {
        createWallet("{\"currency\":\"BDT\"}")
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/api/v1/wallets/")))
                .andExpect(jsonPath("$.currency").value("BDT"))
                .andExpect(jsonPath("$.balance").value("0.0000"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createAllowsOneWalletPerCurrency() throws Exception {
        createWallet("{\"currency\":\"BDT\"}").andExpect(status().isCreated());
        createWallet("{\"currency\":\"USD\"}").andExpect(status().isCreated());

        createWallet("{\"currency\":\"BDT\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WALLET_ALREADY_EXISTS"));
    }

    @Test
    void createRejectsUnsupportedCurrency() throws Exception {
        createWallet("{\"currency\":\"EUR\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void createRejectsMissingCurrency() throws Exception {
        createWallet("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void getByIdReturnsOwnWallet() throws Exception {
        UUID walletId = insertWallet(userId, "BDT", "2026-01-01T00:00:00Z");

        mockMvc.perform(get("/api/v1/wallets/{id}", walletId).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(walletId.toString()));
    }

    @Test
    void getByIdHidesAnotherUsersWallet() throws Exception {
        UUID otherWalletId = insertWallet(insertUser("other@example.com"), "BDT", "2026-01-01T00:00:00Z");

        mockMvc.perform(get("/api/v1/wallets/{id}", otherWalletId).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WALLET_NOT_FOUND"));
    }

    @Test
    void listReturnsOnlyOwnWalletsNewestFirst() throws Exception {
        insertWallet(userId, "BDT", "2026-01-01T00:00:00Z");
        insertWallet(userId, "USD", "2026-02-01T00:00:00Z");
        insertWallet(insertUser("other@example.com"), "BDT", "2026-03-01T00:00:00Z");

        mockMvc.perform(get("/api/v1/wallets").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].currency").value("USD"))
                .andExpect(jsonPath("$.content[1].currency").value("BDT"));
    }

    @Test
    void listCapsPageSize() throws Exception {
        mockMvc.perform(get("/api/v1/wallets?size=500").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/wallets"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private ResultActions createWallet(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/wallets")
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private UUID insertUser(String email) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (email, password_hash, full_name) VALUES (?, 'hash', 'Test User') RETURNING id",
                UUID.class, email);
    }

    private UUID insertWallet(UUID ownerId, String currency, String createdAt) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO wallets (user_id, currency, created_at) VALUES (?, ?, ?::timestamptz) RETURNING id",
                UUID.class, ownerId, currency, createdAt);
    }
}
