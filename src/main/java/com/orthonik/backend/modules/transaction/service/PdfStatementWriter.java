package com.orthonik.backend.modules.transaction.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.user.dto.UserSummary;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;

/**
 * Builds the whole table in memory, so the service caps the row count for PDFs.
 * Uses the built-in Helvetica font, so characters outside Latin-1 are printed as '?'.
 */
@Component
public class PdfStatementWriter implements StatementWriter {

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
    private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Font TEXT = FontFactory.getFont(FontFactory.HELVETICA, 9);
    private static final Color HEADER_BACKGROUND = new Color(0xE6, 0xE6, 0xE6);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static final String[] HEADERS =
            {"Date (UTC)", "Reference", "Type", "Details", "Debit", "Credit", "Balance"};

    @Override
    public StatementFormat format() {
        return StatementFormat.PDF;
    }

    @Override
    public void write(StatementSummary summary, UserSummary holder, Iterator<StatementLine> lines,
                      OutputStream out) throws IOException {
        Document document = new Document(PageSize.A4.rotate(), 36, 36, 36, 36);
        try {
            PdfWriter.getInstance(document, out);
            document.open();

            document.add(new Paragraph("Orthonik account statement", TITLE));
            document.add(new Paragraph("Account holder: " + printable(holder.fullName())
                    + " (" + printable(holder.email()) + ")", TEXT));
            document.add(new Paragraph("Currency: " + summary.currency() + "    Period: " + summary.from()
                    + " to " + summary.to() + " (Asia/Dhaka)", TEXT));
            document.add(new Paragraph("Opening balance: " + summary.openingBalance().toPlainString()
                    + "    Closing balance: " + summary.closingBalance().toPlainString(), BOLD));
            document.add(new Paragraph(" ", TEXT));

            if (!lines.hasNext()) {
                document.add(new Paragraph("No transactions in this period.", TEXT));
            } else {
                document.add(buildTable(lines));
            }
        } catch (DocumentException e) {
            throw new IOException("Could not build the PDF statement", e);
        } finally {
            document.close();
        }
    }

    private PdfPTable buildTable(Iterator<StatementLine> lines) throws DocumentException {
        PdfPTable table = new PdfPTable(HEADERS.length);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{13, 22, 9, 26, 10, 10, 10});
        table.setHeaderRows(1);

        for (String header : HEADERS) {
            PdfPCell cell = cell(header, BOLD, Element.ALIGN_LEFT);
            cell.setBackgroundColor(HEADER_BACKGROUND);
            table.addCell(cell);
        }

        while (lines.hasNext()) {
            StatementLine line = lines.next();
            boolean debit = line.direction() == ParticipantDirection.DEBIT;
            table.addCell(cell(DATE_TIME.format(line.createdAt()), TEXT, Element.ALIGN_LEFT));
            table.addCell(cell(line.reference(), TEXT, Element.ALIGN_LEFT));
            table.addCell(cell(line.type().name(), TEXT, Element.ALIGN_LEFT));
            table.addCell(cell(details(line), TEXT, Element.ALIGN_LEFT));
            table.addCell(cell(debit ? line.amount().toPlainString() : "", TEXT, Element.ALIGN_RIGHT));
            table.addCell(cell(debit ? "" : line.amount().toPlainString(), TEXT, Element.ALIGN_RIGHT));
            table.addCell(cell(line.balanceAfter().toPlainString(), TEXT, Element.ALIGN_RIGHT));
        }
        return table;
    }

    private String details(StatementLine line) {
        StringBuilder text = new StringBuilder(line.description() == null ? "" : line.description());
        if (line.counterpartyName() != null) {
            String label = line.direction() == ParticipantDirection.DEBIT ? "To: " : "From: ";
            text.append("\n").append(label).append(line.counterpartyName());
            if (line.counterpartyEmail() != null) {
                text.append(" <").append(line.counterpartyEmail()).append(">");
            }
        }
        return text.toString();
    }

    private PdfPCell cell(String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(printable(text), font));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(3);
        return cell;
    }

    // Helvetica cannot draw characters above Latin-1, so show '?' instead of dropping them.
    private String printable(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder result = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            if (c == '\n') {
                result.append(c);
            } else if (c < 0x20 || c == 0x7F) {
                result.append(' ');
            } else if (c > 0xFF) {
                result.append('?');
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }
}