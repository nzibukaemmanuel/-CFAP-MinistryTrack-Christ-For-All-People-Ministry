package com.cfap.ministrytrack.exports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class ExportWriterTest {
    private final ExportWriter writer = new ExportWriter();
    private final ExportTable table = new ExportTable("Test", List.of("Name", "Note"), List.of(
            List.of("=HYPERLINK(\"http://evil\")", "plain"), List.of("Comma, Inc", "say \"hi\""), List.of("+1 (555)", "@sum")));

    @Test
    void csvNeutralisesFormulasAndEscapesSpecialCharacters() {
        String csv = new String(writer.write(table, ExportWriter.Format.CSV), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFFName,Note\r\n");
        assertThat(csv).contains("\"'=HYPERLINK(\"\"http://evil\"\")\",plain");  // formula prefixed, quotes doubled
        assertThat(csv).contains("\"Comma, Inc\",\"say \"\"hi\"\"\"");
        assertThat(csv).contains("'+1 (555),'@sum");
    }

    @Test
    void xlsxContainsTheHeaderAndRowsAsText() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(writer.write(table, ExportWriter.Format.XLSX)))) {
            var sheet = wb.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Name");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("'=HYPERLINK(\"http://evil\")");
            assertThat(sheet.getLastRowNum()).isEqualTo(3);
        }
    }

    @Test
    void pdfIsAValidDocumentEvenWhenEmpty() {
        byte[] pdf = writer.write(new ExportTable("Empty", List.of("A"), List.of()), ExportWriter.Format.PDF);
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        assertThat(writer.write(table, ExportWriter.Format.PDF).length).isGreaterThan(500);
    }
}
