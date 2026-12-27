package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finledger.common.ApiException;
import com.finledger.reconciliation.SettlementCsvParser;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Pure unit tests for CSV validation (no database). */
class SettlementCsvParserTest {
    private static byte[] csv(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    private static String code(Runnable r) {
        try { r.run(); return null; } catch (ApiException e) { return e.code(); }
    }

    @Test
    void parsesValidRowsWithOptionalDateBomAndCrlf() {
        var rows = SettlementCsvParser.parse(csv("\uFEFFReference,Amount,Settlement_Date\r\nPAY-1,10.5,2026-01-02\r\n\r\npay-2,\"7\",\r\n"));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).reference()).isEqualTo("PAY-1");
        assertThat(rows.get(0).amount()).isEqualByComparingTo("10.50");
        assertThat(rows.get(0).settlementDate()).hasToString("2026-01-02");
        assertThat(rows.get(1).reference()).isEqualTo("PAY-2");
        assertThat(rows.get(1).settlementDate()).isNull();
        assertThat(rows.get(1).lineNumber()).isEqualTo(4);
    }

    @Test
    void rejectsFileLevelProblems() {
        assertThat(code(() -> SettlementCsvParser.parse(new byte[0]))).isEqualTo("EMPTY_FILE");
        assertThat(code(() -> SettlementCsvParser.parse(csv("ref,amt\nPAY-1,1")))).isEqualTo("INVALID_HEADER");
        assertThat(code(() -> SettlementCsvParser.parse(csv("reference,amount\n")))).isEqualTo("NO_ROWS");
        assertThat(code(() -> SettlementCsvParser.parse(new byte[] {(byte) 0xff, (byte) 0xfe, 0x00}))).isEqualTo("INVALID_ENCODING");
        assertThat(code(() -> SettlementCsvParser.parse(csv("reference,amount\n" + "PAY-1,1\n".repeat(10_001))))).isEqualTo("TOO_MANY_ROWS");
    }

    @Test
    void reportsRowLevelProblemsWithoutRejectingTheFile() {
        var rows = SettlementCsvParser.parse(csv("""
            reference,amount,settlement_date
            PAY-1,abc,
            PAY 2,10,
            PAY-3,0,
            PAY-4,1.234,
            PAY-5,10
            PAY-6,10,2999-01-01
            PAY-7,10,31/12/2026
            =CMD(),10,
            PAY-8,99999999.99,
            PAY-9,10,
            """));
        assertThat(rows).hasSize(10);
        assertThat(rows.subList(0, 9)).allSatisfy(r -> assertThat(r.error()).isNotNull());
        assertThat(rows.get(9).error()).isNull();
        assertThat(rows.get(4).error()).contains("columns");
        assertThat(rows.get(5).error()).contains("future");
    }

    @Test
    void apiExceptionsAreThrownNotSwallowed() {
        assertThatThrownBy(() -> SettlementCsvParser.parse(csv("hello"))).isInstanceOf(ApiException.class);
    }
}
