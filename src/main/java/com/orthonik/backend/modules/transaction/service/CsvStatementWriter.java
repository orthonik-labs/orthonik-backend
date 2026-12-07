package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.user.dto.UserSummary;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

@Component
public class CsvStatementWriter implements StatementWriter {

    private static final String LINE_END = "\r\n";
    // Spreadsheets run cells that start with these as formulas.
    private static final String FORMULA_STARTS = "=+-@\t\r";

    @Override
    public StatementFormat format() {
        return StatementFormat.CSV;
    }

    @Override
    public void write(StatementSummary summary, UserSummary holder, Iterator<StatementLine> lines,
                      OutputStream out) throws IOException {
        Writer writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        writer.write('\uFEFF'); // lets Excel detect UTF-8
        writeRow(writer, "date", "reference", "type", "description", "counterpartyName",
                "counterpartyEmail", "direction", "amount", "currency", "balanceAfter");

        while (lines.hasNext()) {
            StatementLine line = lines.next();
            writeRow(writer,
                    line.createdAt().toString(),
                    cell(line.reference()),
                    line.type().name(),
                    cell(line.description()),
                    cell(line.counterpartyName()),
                    cell(line.counterpartyEmail()),
                    line.direction() == ParticipantDirection.DEBIT ? "DEBIT" : "CREDIT",
                    line.amount().toPlainString(),
                    summary.currency(),
                    line.balanceAfter().toPlainString());
        }
        writer.flush();
    }

    private void writeRow(Writer writer, String... values) throws IOException {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(quote(values[i]));
        }
        writer.write(LINE_END);
    }

    private String cell(String value) {
        if (value == null) {
            return "";
        }
        if (!value.isEmpty() && FORMULA_STARTS.indexOf(value.charAt(0)) >= 0) {
            return "'" + value;
        }
        return value;
    }

    private String quote(String value) {
        if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }
}