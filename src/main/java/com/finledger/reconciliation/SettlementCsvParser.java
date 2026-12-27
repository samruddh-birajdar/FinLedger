package com.finledger.reconciliation;

import com.finledger.common.ApiException;
import com.finledger.common.DateRange;
import com.finledger.common.Money;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Parses a bank settlement file.
 * <pre>
 * reference,amount[,settlement_date]
 * PAY-100001,2500.00,2026-12-27
 * </pre>
 * File-level problems (encoding, header, size) reject the whole upload with 400. Row-level problems are returned
 * as rows with an error so they can be reported and reviewed without hiding the valid rows.
 */
public final class SettlementCsvParser {
    public static final int MAX_ROWS = 10_000;
    private static final int MAX_LINE = 300;
    private static final Pattern REFERENCE = Pattern.compile("[A-Z0-9-]{1,30}");
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,8}(\\.\\d{1,2})?");
    private static final List<String> BASIC = List.of("reference", "amount");
    private static final List<String> DATED = List.of("reference", "amount", "settlement_date");

    private SettlementCsvParser() {}

    public record Row(int lineNumber, String reference, BigDecimal amount, LocalDate settlementDate, String error) {
        boolean valid() { return error == null; }
    }

    public static List<Row> parse(byte[] content) {
        if (content == null || content.length == 0) throw ApiException.badRequest("EMPTY_FILE", "The file is empty");
        String text = decode(content);
        if (text.indexOf('\0') >= 0) throw ApiException.badRequest("INVALID_FILE", "The file is not a text CSV file");
        if (text.startsWith("\uFEFF")) text = text.substring(1);

        String[] lines = text.split("\\r?\\n|\\r", -1);
        int headerIndex = 0;
        while (headerIndex < lines.length && lines[headerIndex].isBlank()) headerIndex++;
        if (headerIndex == lines.length) throw ApiException.badRequest("EMPTY_FILE", "The file is empty");

        List<String> header = Arrays.stream(lines[headerIndex].split(",", -1))
            .map(c -> unquote(c).toLowerCase(Locale.ROOT)).toList();
        if (!header.equals(BASIC) && !header.equals(DATED)) {
            throw ApiException.badRequest("INVALID_HEADER",
                "The first line must be 'reference,amount' or 'reference,amount,settlement_date'");
        }

        List<Row> rows = new ArrayList<>();
        for (int i = headerIndex + 1; i < lines.length; i++) {
            if (lines[i].isBlank()) continue;
            if (rows.size() == MAX_ROWS) {
                throw ApiException.badRequest("TOO_MANY_ROWS", "A file can contain at most " + MAX_ROWS + " rows");
            }
            rows.add(parseRow(i + 1, lines[i], header.size()));
        }
        if (rows.isEmpty()) throw ApiException.badRequest("NO_ROWS", "The file has a header but no settlement rows");
        return rows;
    }

    static Row parseRow(int lineNumber, String line, int columns) {
        if (line.length() > MAX_LINE) return invalid(lineNumber, null, "Line is longer than " + MAX_LINE + " characters");
        String[] cells = line.split(",", -1);
        String reference = cells.length > 0 ? unquote(cells[0]).toUpperCase(Locale.ROOT) : "";
        String shownReference = reference.length() > 64 ? reference.substring(0, 64) : reference;
        if (cells.length != columns) {
            return invalid(lineNumber, shownReference, "Expected " + columns + " columns but found " + cells.length);
        }
        if (!REFERENCE.matcher(reference).matches()) {
            return invalid(lineNumber, shownReference, "Reference must be 1-30 letters, digits or hyphens");
        }
        String amountText = unquote(cells[1]);
        if (!AMOUNT.matcher(amountText).matches()) {
            return invalid(lineNumber, reference, "Amount must be a positive number with at most two decimals");
        }
        BigDecimal amount = new BigDecimal(amountText).setScale(2);
        if (amount.signum() <= 0 || amount.compareTo(Money.MAX) > 0) {
            return invalid(lineNumber, reference, "Amount must be between 0.01 and 10000000.00");
        }
        LocalDate date = null;
        if (columns == 3) {
            String dateText = unquote(cells[2]);
            if (!dateText.isEmpty()) {
                try {
                    date = LocalDate.parse(dateText);
                } catch (DateTimeParseException e) {
                    return invalid(lineNumber, reference, "Settlement date must be YYYY-MM-DD");
                }
                if (date.isAfter(LocalDate.now(DateRange.ZONE))) {
                    return invalid(lineNumber, reference, "Settlement date is in the future");
                }
            }
        }
        return new Row(lineNumber, reference, amount, date, null);
    }

    private static Row invalid(int lineNumber, String reference, String error) {
        return new Row(lineNumber, reference == null || reference.isEmpty() ? null : reference, null, null, error);
    }

    private static String unquote(String cell) {
        String c = cell.trim();
        if (c.length() >= 2 && c.startsWith("\"") && c.endsWith("\"")) c = c.substring(1, c.length() - 1).trim();
        return c;
    }

    private static String decode(byte[] content) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            throw ApiException.badRequest("INVALID_ENCODING", "The file must be UTF-8 or ASCII text");
        }
    }
}
