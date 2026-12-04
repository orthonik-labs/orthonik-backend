package com.orthonik.backend.modules.identity.controller;

import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.identity.entity.RefreshToken;
import com.orthonik.backend.modules.identity.entity.RefreshTokenStatus;
import com.orthonik.backend.modules.identity.repository.RefreshTokenRepository;
import com.orthonik.backend.modules.user.entity.User;
import com.orthonik.backend.modules.user.entity.UserStatus;
import com.orthonik.backend.modules.user.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End to end for refresh and logout: real HTTP layer, real security filter chain, real PostgreSQL.
 * Rolled back after every test. (The two-threads race is in RefreshTokenConcurrencyIntegrationTest,
 * which cannot run inside a test transaction.)
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class AuthRefreshIntegrationTest {

    private static final String EMAIL = "ali@example.com";
    private static final String PASSWORD = "S3cret-pass";
    private static final String COOKIE_NAME = "refresh_token";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD
                                + "\",\"fullName\":\"Ali Khan\"}"))
                .andExpect(status().isCreated());
    }

    // ---- login ----

    @Test
    void login_setsAHardenedRefreshCookie_andKeepsTheTokenOutOfTheBody() throws Exception {
        MvcResult result = login()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .startsWith(COOKIE_NAME + "=")
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Strict")
                .contains("Path=/api/v1/auth")
                .contains("Max-Age=604800");
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");

        // the database holds a hash, never the token itself
        String rawToken = cookieValue(result);
        List<RefreshToken> rows = allTokens();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        assertThat(rows.get(0).getTokenHash()).hasSize(64).isNotEqualTo(rawToken);
    }

    @Test
    void login_twice_startsTwoIndependentSessions() throws Exception {
        MvcResult first = login().andExpect(status().isOk()).andReturn();
        MvcResult second = login().andExpect(status().isOk()).andReturn();

        assertThat(cookieValue(first)).isNotEqualTo(cookieValue(second));
        List<RefreshToken> rows = allTokens();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getFamilyId()).isNotEqualTo(rows.get(1).getFamilyId());
    }

    // ---- refresh ----

    @Test
    void refresh_rotatesTheToken_andTheNewAccessTokenWorks() throws Exception {
        String oldCookie = cookieValue(login().andExpect(status().isOk()).andReturn());

        MvcResult refreshed = refresh(oldCookie)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String newCookie = cookieValue(refreshed);
        assertThat(newCookie).isNotEqualTo(oldCookie);

        List<RefreshToken> rows = allTokens();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getStatus()).isEqualTo(RefreshTokenStatus.ROTATED);
        assertThat(rows.get(1).getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        assertThat(rows.get(1).getFamilyId()).isEqualTo(rows.get(0).getFamilyId());
        assertThat(rows.get(1).getSessionExpiresAt()).isEqualTo(rows.get(0).getSessionExpiresAt());

        String newAccessToken = JsonPath.read(refreshed.getResponse().getContentAsString(), "$.accessToken");
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + newAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL));
    }

    @Test
    void refresh_repeatedly_keepsExactlyOneActiveToken() throws Exception {
        String cookie = cookieValue(login().andExpect(status().isOk()).andReturn());
        for (int i = 0; i < 3; i++) {
            cookie = cookieValue(refresh(cookie).andExpect(status().isOk()).andReturn());
        }

        List<RefreshToken> rows = allTokens();
        assertThat(rows).hasSize(4);
        assertThat(rows).filteredOn(t -> t.getStatus() == RefreshTokenStatus.ACTIVE).hasSize(1);
        assertThat(rows).filteredOn(t -> t.getStatus() == RefreshTokenStatus.ROTATED).hasSize(3);
        assertThat(rows).extracting(RefreshToken::getFamilyId).containsOnly(rows.get(0).getFamilyId());
    }

    @Test
    void refresh_replayOfAnOldToken_revokesTheWholeSession() throws Exception {
        String oldCookie = cookieValue(login().andExpect(status().isOk()).andReturn());
        String newCookie = cookieValue(refresh(oldCookie).andExpect(status().isOk()).andReturn());

        // someone presents the already-used token again
        refresh(oldCookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andExpect(cookieIsCleared());

        // so even the newest token of that session is dead now
        refresh(newCookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        assertThat(allTokens()).extracting(RefreshToken::getStatus).containsOnly(RefreshTokenStatus.REVOKED);
    }

    @Test
    void refresh_replayDoesNotAffectAnotherSession() throws Exception {
        String sessionA = cookieValue(login().andExpect(status().isOk()).andReturn());
        String sessionB = cookieValue(login().andExpect(status().isOk()).andReturn());

        String sessionANext = cookieValue(refresh(sessionA).andExpect(status().isOk()).andReturn());
        refresh(sessionA).andExpect(status().isUnauthorized());   // replay kills session A
        refresh(sessionANext).andExpect(status().isUnauthorized());

        refresh(sessionB).andExpect(status().isOk());              // session B is untouched
    }

    @Test
    void refresh_withoutCookie_returns401AndClearsTheCookie() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andExpect(cookieIsCleared());
    }

    @Test
    void refresh_withUnknownCookieValue_returns401() throws Exception {
        refresh("this-token-was-never-issued")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andExpect(cookieIsCleared());
    }

    @Test
    void refresh_withExpiredToken_returns401AndLeavesTheRowAlone() throws Exception {
        String cookie = cookieValue(login().andExpect(status().isOk()).andReturn());

        entityManager.createNativeQuery(
                "update refresh_tokens set issued_at = now() - interval '2 hours', "
                        + "expires_at = now() - interval '1 hour'").executeUpdate();
        entityManager.flush();
        entityManager.clear();

        refresh(cookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        assertThat(allTokens()).hasSize(1);
        assertThat(allTokens().get(0).getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = {"FROZEN", "CLOSED"})
    void refresh_afterTheAccountIsBlocked_returns401AndEndsTheSession(UserStatus blocked) throws Exception {
        String cookie = cookieValue(login().andExpect(status().isOk()).andReturn());

        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        user.setStatus(blocked);
        userRepository.saveAndFlush(user);

        refresh(cookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andExpect(cookieIsCleared());

        assertThat(allTokens()).extracting(RefreshToken::getStatus).containsOnly(RefreshTokenStatus.REVOKED);
    }

    @Test
    void refresh_andLogout_ignoreAGarbageBearerHeader() throws Exception {
        String cookie = cookieValue(login().andExpect(status().isOk()).andReturn());

        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token")
                        .cookie(new Cookie(COOKIE_NAME, cookie)))
                .andExpect(status().isOk())
                .andReturn();

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token")
                        .cookie(new Cookie(COOKIE_NAME, cookieValue(refreshed))))
                .andExpect(status().isNoContent());
    }

    // ---- logout ----

    @Test
    void logout_endsTheSession_andClearsTheCookie() throws Exception {
        String cookie = cookieValue(login().andExpect(status().isOk()).andReturn());

        logout(cookie)
                .andExpect(status().isNoContent())
                .andExpect(cookieIsCleared());

        refresh(cookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        assertThat(allTokens()).extracting(RefreshToken::getStatus).containsOnly(RefreshTokenStatus.REVOKED);
    }

    @Test
    void logout_onlyEndsTheSessionItBelongsTo() throws Exception {
        String laptop = cookieValue(login().andExpect(status().isOk()).andReturn());
        String phone = cookieValue(login().andExpect(status().isOk()).andReturn());

        logout(laptop).andExpect(status().isNoContent());

        refresh(laptop).andExpect(status().isUnauthorized());
        refresh(phone).andExpect(status().isOk());
    }

    @Test
    void logout_withAnAlreadyRotatedToken_stillEndsTheSession() throws Exception {
        String oldCookie = cookieValue(login().andExpect(status().isOk()).andReturn());
        String newCookie = cookieValue(refresh(oldCookie).andExpect(status().isOk()).andReturn());

        logout(oldCookie).andExpect(status().isNoContent());

        refresh(newCookie).andExpect(status().isUnauthorized());
    }

    @Test
    void logout_withoutCookie_returns204() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isNoContent())
                .andExpect(cookieIsCleared());
    }

    @Test
    void logout_calledTwice_returns204BothTimes() throws Exception {
        String cookie = cookieValue(login().andExpect(status().isOk()).andReturn());

        logout(cookie).andExpect(status().isNoContent());
        logout(cookie).andExpect(status().isNoContent());
    }

    // ---- helpers ----

    private ResultActions login() throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}"));
    }

    private ResultActions refresh(String cookieValue) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(COOKIE_NAME, cookieValue)));
    }

    private ResultActions logout(String cookieValue) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/logout").cookie(new Cookie(COOKIE_NAME, cookieValue)));
    }

    private String cookieValue(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie(COOKIE_NAME);
        assertThat(cookie).as("response should set the %s cookie", COOKIE_NAME).isNotNull();
        return cookie.getValue();
    }

    private List<RefreshToken> allTokens() {
        return refreshTokenRepository.findAll(Sort.by("id"));
    }

    private ResultMatcher cookieIsCleared() {
        return result -> assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains(COOKIE_NAME + "=;")
                .contains("Max-Age=0")
                .contains("Path=/api/v1/auth");
    }
}