package com.finledger.common;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Builds CSV downloads. Every value is quoted, and values that a spreadsheet would treat as a formula
 * (starting with =, +, -, @, tab or carriage return) are prefixed with an apostrophe to prevent CSV injection.
 */
public final class Csv {
    private Csv() {}

    public static String cell(Object value) {
        String text = value == null ? "" : value.toString();
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 && !isNumber(text)) {
            text = "'" + text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    public static String write(List<String> header, List<? extends List<?>> rows) {
        StringBuilder out = new StringBuilder();
        out.append(String.join(",", header.stream().map(Csv::cell).toList())).append("\r\n");
        for (List<?> row : rows) {
            out.append(String.join(",", row.stream().map(Csv::cell).toList())).append("\r\n");
        }
        return out.toString();
    }

    public static ResponseEntity<byte[]> download(String fileName, String csv) {
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isNumber(String text) {
        return text.matches("-?\\d+(\\.\\d+)?");
    }
}
