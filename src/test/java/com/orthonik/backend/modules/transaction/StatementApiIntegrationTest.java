package com.orthonik.backend.modules.transaction;

import com.lowagie.text.pdf.PdfReader;
import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.service.StatementService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class StatementApiIntegrationTest {

    private static final String FEB = "from=2025-02-01&to=2025-02-28&currency=BDT";

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private StatementService statementService;

    private MockMvc mockMvc;
    private TransactionSeeder seed;
    private UUID alice;
    private UUID bob;
    private UUID carol;
    private UUID aliceBdt;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();

        seed = new TransactionSeeder(jdbcTemplate);
        alice = seed.user("alice@example.com", "Alice Rahman");
        bob = seed.user("bob@example.com", "Bob Karim");
        carol = seed.user("carol@example.com", "Carol Das");
        aliceBdt = seed.wallet(alice, "BDT");
        UUID aliceUsd = seed.wallet(alice, "USD");
        UUID bobBdt = seed.wallet(bob, "BDT");

        // Alice's BDT balance trail: 1000 -> 700 (sent 300 to Bob) -> 750. The USD top-up is separate.
        seed.topUp("BDT", new BigDecimal("1000.0000"), Instant.parse("2025-01-15T05:00:00Z"),
                alice, aliceBdt, new BigDecimal("1000.0000"));
        seed.transfer("COMPLETED", "BDT", new BigDecimal("300.0000"), Instant.parse("2025-02-05T05:00:00Z"),
                alice, aliceBdt, new BigDecimal("700.0000"), bob, bobBdt, new BigDecimal("300.0000"));
        seed.topUp("USD", new BigDecimal("10.0000"), Instant.parse("2025-02-06T05:00:00Z"),
                alice, aliceUsd, new BigDecimal("10.0000"));
        seed.topUp("BDT", new BigDecimal("50.0000"), Instant.parse("2025-02-20T05:00:00Z"),
                alice, aliceBdt, new BigDecimal("750.0000"));
    }

    private String bearer(UUID userId, String email) {
        return "Bearer " + jwtService.generateAccessToken(UserDetailsImpl.fromClaims(userId, email, "USER"));
    }

    private ResultActions statement(UUID userId, String email, String query) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/statements?" + query)
                .header("Authorization", bearer(userId, email)));
    }

    private MockHttpServletResponse aliceDownload(String query) throws Exception {
        return statement(alice, "alice@example.com", query).andExpect(status().isOk())
                .andReturn().getResponse();
    }

    @Test
    void computesOpeningClosingAndRowCountFromTheLedgerCopy() {
        StatementSummary february = statementService.prepare(alice, LocalDate.of(2025, 2, 1),
                LocalDate.of(2025, 2, 28), "BDT", "csv");
        assertThat(february.openingBalance()).isEqualByComparingTo("1000");
        assertThat(february.closingBalance()).isEqualByComparingTo("750");
        assertThat(february.rowCount()).isEqualTo(2);

        StatementSummary january = statementService.prepare(alice, LocalDate.of(2025, 1, 1),
                LocalDate.of(2025, 1, 31), "BDT", "csv");
        assertThat(january.openingBalance()).isEqualByComparingTo("0");
        assertThat(january.closingBalance()).isEqualByComparingTo("1000");
        assertThat(january.rowCount()).isEqualTo(1);

        StatementSummary march = statementService.prepare(alice, LocalDate.of(2025, 3, 1),
                LocalDate.of(2025, 3, 31), "BDT", "csv");
        assertThat(march.openingBalance()).isEqualByComparingTo("750");
        assertThat(march.closingBalance()).isEqualByComparingTo("750");
        assertThat(march.rowCount()).isZero();

        StatementSummary usd = statementService.prepare(alice, LocalDate.of(2025, 2, 1),
                LocalDate.of(2025, 2, 28), "USD", "csv");
        assertThat(usd.openingBalance()).isEqualByComparingTo("0");
        assertThat(usd.closingBalance()).isEqualByComparingTo("10");
        assertThat(usd.rowCount()).isEqualTo(1);
    }

    @Test
    void downloadsACsvWithOldestFirstRowsAndRunningBalance() throws Exception {
        MockHttpServletResponse response = aliceDownload(FEB + "&format=csv");

        assertThat(response.getContentType()).startsWith("text/csv");
        assertThat(response.getHeader("Content-Disposition"))
                .contains("statement-BDT-2025-02-01_2025-02-28.csv");
        String csv = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF");
        String[] lines = csv.split("\r\n");
        assertThat(lines).hasSize(3); // header + 2 BDT rows; the USD row is excluded
        assertThat(lines[1]).contains(",TRANSFER,").contains("bob@example.com").contains(",DEBIT,")
                .endsWith(",BDT,700.0000");
        assertThat(lines[2]).contains(",TOPUP,").contains(",CREDIT,").endsWith(",BDT,750.0000");
    }

    @Test
    void downloadsAPdf() throws Exception {
        MockHttpServletResponse response = aliceDownload(FEB + "&format=pdf");

        assertThat(response.getContentType()).startsWith("application/pdf");
        assertThat(response.getHeader("Content-Disposition"))
                .contains("statement-BDT-2025-02-01_2025-02-28.pdf");
        byte[] pdf = response.getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(new PdfReader(pdf).getNumberOfPages()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void anotherUserOnlyGetsTheHeader() throws Exception {
        String csv = statement(carol, "carol@example.com", FEB + "&format=csv")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(csv.split("\r\n")).hasSize(1);
    }

    @Test
    void neutralisesSpreadsheetFormulasInCounterpartyNames() throws Exception {
        UUID dave = seed.user("dave@example.com", "=SUM(1,2)");
        UUID daveBdt = seed.wallet(dave, "BDT");
        seed.transfer("COMPLETED", "BDT", new BigDecimal("20.0000"), Instant.parse("2025-02-25T05:00:00Z"),
                alice, aliceBdt, new BigDecimal("730.0000"), dave, daveBdt, new BigDecimal("20.0000"));

        String csv = aliceDownload(FEB + "&format=csv").getContentAsString(StandardCharsets.UTF_8);

        assertThat(csv).contains("\"'=SUM(1,2)\"");
        assertThat(csv).doesNotContain(",=SUM(1,2),");
    }

    @Test
    void rejectsBadRequestsAsJson() throws Exception {
        statement(alice, "alice@example.com", "from=2025-02-01&to=2025-02-28&format=csv")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        statement(alice, "alice@example.com", FEB + "&format=xml")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        statement(alice, "alice@example.com", "from=2025-02-28&to=2025-02-01&currency=BDT&format=csv")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        statement(alice, "alice@example.com", "from=2024-01-01&to=2025-01-01&currency=BDT&format=csv")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        statement(alice, "alice@example.com", "from=not-a-date&to=2025-02-01&currency=BDT&format=csv")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/statements?" + FEB + "&format=csv"))
                .andExpect(status().isUnauthorized());
    }
}