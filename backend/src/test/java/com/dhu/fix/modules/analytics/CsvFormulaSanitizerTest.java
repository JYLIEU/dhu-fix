package com.dhu.fix.modules.analytics;

import com.dhu.fix.modules.analytics.util.CsvFormulaSanitizer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CsvFormulaSanitizerTest {

    @Test
    void shouldPrefixDangerousFormulaCharsAndQuoteProperly() {
        assertThat(CsvFormulaSanitizer.escapeCell("=SUM(A1:A2)")).isEqualTo("\"'=SUM(A1:A2)\"");
        assertThat(CsvFormulaSanitizer.escapeCell("+cmd|' /C calc'!A0")).isEqualTo("\"'+cmd|' /C calc'!A0\"");
        assertThat(CsvFormulaSanitizer.escapeCell("-1+2")).isEqualTo("\"'-1+2\"");
        assertThat(CsvFormulaSanitizer.escapeCell("@SUM(1,1)")).isEqualTo("\"'@SUM(1,1)\"");
        assertThat(CsvFormulaSanitizer.escapeCell("\t=1")).isEqualTo("\"'\t=1\"");
        assertThat(CsvFormulaSanitizer.escapeCell("\r=1")).isEqualTo("\"'\r=1\"");
        assertThat(CsvFormulaSanitizer.escapeCell("\n=1")).isEqualTo("\"'\n=1\"");
        assertThat(CsvFormulaSanitizer.escapeCell("  =SUM(1,2)")).isEqualTo("\"'  =SUM(1,2)\"");
        assertThat(CsvFormulaSanitizer.escapeCell(" \u00A0+1")).isEqualTo("\"' \u00A0+1\"");
        assertThat(CsvFormulaSanitizer.escapeCell("水电\"主管道\"")).isEqualTo("\"水电\"\"主管道\"\"\"");
        assertThat(CsvFormulaSanitizer.escapeCell(null)).isEmpty();
    }
}
