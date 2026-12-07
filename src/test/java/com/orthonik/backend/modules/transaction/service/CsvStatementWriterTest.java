package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.user.dto.UserSummary;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.orthonik.backend.modules.transaction.service.StatementTestData.USER_ID;
import static com.orthonik.backend.modules.transaction.service.StatementTestData.line;
import static com.orthonik.backend.modules.transaction.service.StatementTestData.summary;
import static org.assertj.core.api.Assertions.assertThat;

class CsvStatementWriterTest {

    private static final String HEADER = "date,reference,type,description,counterpartyName,counterpartyEmail,"
            + "direction,amount,currency,balanceAfter\r\n";

    private final CsvStatementWriter writer = new CsvStatementWriter();

    private String write(StatementLine... lines) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writer.write(summary(StatementFormat.CSV, lines.length),
                new UserSummary(USER_ID, "Alice", "alice@example.com"), List.of(lines).iterator(), out);
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    void writesBomAndHeaderEvenWithoutRows() throws IOException {
        assertThat(write()).isEqualTo("\uFEFF" + HEADER);
    }

    @Test
    void writesOneRowPerLine() throws IOException {
        String csv = write(line("Wallet transfer", "Bob", "bob@example.com"));

        assertThat(csv).isEqualTo("\uFEFF" + HEADER
                + "2025-01-31T18:30:00Z,TXN-1,TRANSFER,Wallet transfer,Bob,bob@example.com,CREDIT,"
                + "100.0000,BDT,1100.0000\r\n");
    }

    @Test
    void leavesCounterpartyCellsEmptyWhenThereIsNone() throws IOException {
        assertThat(write(line("Top-up", null, null))).contains(",Top-up,,,CREDIT,");
    }

    @Test
    void prefixesCellsThatSpreadsheetsWouldRunAsFormulas() throws IOException {
        String csv = write(line("-cmd", "=SUM(1,2)", "+x@y.com"));

        // The name also contains a comma, so it is quoted after the prefix is added.
        assertThat(csv).contains(",'-cmd,\"'=SUM(1,2)\",'+x@y.com,CREDIT,");
    }

    @Test
    void prefixesAtSignAndTabAsWell() throws IOException {
        String csv = write(line("@home", "\tTab", "a@b.com"));

        assertThat(csv).contains(",'@home,'\tTab,a@b.com,");
    }

    @Test
    void quotesCommasQuotesAndNewlines() throws IOException {
        assertThat(write(line("Say \"hi\", ok", "Bob", "bob@example.com")))
                .contains(",\"Say \"\"hi\"\", ok\",Bob,");
        assertThat(write(line("two\nlines", "Bob", "bob@example.com")))
                .contains(",\"two\nlines\",Bob,");
    }
}