package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.finledger.common.Csv;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvTest {
    @Test
    void quotesValuesAndNeutralisesFormulas() {
        assertThat(Csv.cell("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(Csv.cell("+91 999")).isEqualTo("\"'+91 999\"");
        assertThat(Csv.cell("-12.50")).isEqualTo("\"-12.50\"");
        assertThat(Csv.cell(null)).isEqualTo("\"\"");
        assertThat(Csv.write(List.of("a", "b"), List.of(List.of("x,y", 1)))).isEqualTo("\"a\",\"b\"\r\n\"x,y\",\"1\"\r\n");
    }
}
