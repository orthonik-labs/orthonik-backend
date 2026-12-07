package com.orthonik.backend.modules.transaction.service;

import com.lowagie.text.pdf.PdfReader;
import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.user.dto.UserSummary;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static com.orthonik.backend.modules.transaction.service.StatementTestData.USER_ID;
import static com.orthonik.backend.modules.transaction.service.StatementTestData.line;
import static com.orthonik.backend.modules.transaction.service.StatementTestData.summary;
import static org.assertj.core.api.Assertions.assertThat;

class PdfStatementWriterTest {

    private final PdfStatementWriter writer = new PdfStatementWriter();

    private byte[] write(UserSummary holder, List<StatementLine> lines) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writer.write(summary(StatementFormat.PDF, lines.size()), holder, lines.iterator(), out);
        return out.toByteArray();
    }

    private void assertValidPdf(byte[] pdf) throws IOException {
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        PdfReader reader = new PdfReader(pdf);
        assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void writesAValidPdfForAnEmptyStatement() throws IOException {
        assertValidPdf(write(new UserSummary(USER_ID, "Alice", "alice@example.com"), List.of()));
    }

    @Test
    void doesNotFailOnNonLatinNamesOrControlCharacters() throws IOException {
        String bengaliName = "\u09B8\u09BE\u0995\u09BF\u09AC";
        List<StatementLine> lines = List.of(
                line("Wallet transfer", bengaliName, "sakib@example.com"),
                line("tab\there", null, null));

        assertValidPdf(write(new UserSummary(USER_ID, bengaliName, "sakib@example.com"), lines));
    }

    @Test
    void continuesOverSeveralPagesForLongStatements() throws IOException {
        List<StatementLine> lines = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            lines.add(line("Wallet transfer " + i, "Bob Karim", "bob@example.com"));
        }

        byte[] pdf = write(new UserSummary(USER_ID, "Alice", "alice@example.com"), lines);

        assertThat(new PdfReader(pdf).getNumberOfPages()).isGreaterThan(1);
    }
}