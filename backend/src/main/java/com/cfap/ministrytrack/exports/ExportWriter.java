package com.cfap.ministrytrack.exports;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/** Renders an {@link ExportTable} as CSV, Excel (.xlsx) or PDF. */
@Component
public class ExportWriter {
    public enum Format {
        CSV("text/csv; charset=UTF-8", "csv"), XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"), PDF("application/pdf", "pdf");

        public final String contentType;
        public final String extension;

        Format(String contentType, String extension) { this.contentType = contentType; this.extension = extension; }
    }

    public byte[] write(ExportTable table, Format format) {
        try {
            return switch (format) { case CSV -> csv(table); case XLSX -> xlsx(table); case PDF -> pdf(table); };
        } catch (IOException e) {
            throw new IllegalStateException("Could not render the export", e);
        }
    }

    /**
     * Spreadsheet programs run cells starting with = + - @ (or tab / carriage return) as formulas, so data that begins that way
     * is prefixed with an apostrophe to keep it as plain text.
     */
    static String safe(String v) {
        if (v == null) return "";
        return !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
    }

    private static String csvCell(String v) {
        String s = safe(v);
        return s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private byte[] csv(ExportTable t) {
        StringBuilder sb = new StringBuilder("\uFEFF"); // BOM so Excel reads UTF-8 correctly
        sb.append(String.join(",", t.headers().stream().map(ExportWriter::csvCell).toList())).append("\r\n");
        for (List<String> row : t.rows()) sb.append(String.join(",", row.stream().map(ExportWriter::csvCell).toList())).append("\r\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private byte[] xlsx(ExportTable t) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSSFSheet sheet = wb.createSheet(t.title().length() > 30 ? t.title().substring(0, 30) : t.title().replaceAll("[\\\\/?*\\[\\]:]", " "));
            XSSFFont bold = wb.createFont();
            bold.setBold(true);
            CellStyle head = wb.createCellStyle();
            head.setFont(bold);
            Row h = sheet.createRow(0);
            for (int i = 0; i < t.headers().size(); i++) { Cell c = h.createCell(i); c.setCellValue(t.headers().get(i)); c.setCellStyle(head); }
            int r = 1;
            for (List<String> row : t.rows()) {
                Row x = sheet.createRow(r++);
                for (int i = 0; i < row.size(); i++) x.createCell(i).setCellValue(safe(row.get(i))); // always stored as text, never as a formula
            }
            for (int i = 0; i < t.headers().size(); i++) sheet.autoSizeColumn(i);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private byte[] pdf(ExportTable t) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 28, 28, 28, 36);
        PdfWriter.getInstance(doc, out);
        doc.open();
        Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14);
        Font small = FontFactory.getFont(FontFactory.HELVETICA, 8);
        Font headFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8);
        Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 8);
        doc.add(new Paragraph(t.title(), title));
        doc.add(new Paragraph("Generated " + Instant.now() + " - confidential, for authorised use only", small));
        doc.add(new Paragraph(" "));
        PdfPTable table = new PdfPTable(Math.max(1, t.headers().size()));
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String hd : t.headers()) {
            PdfPCell c = new PdfPCell(new Phrase(hd, headFont));
            c.setBackgroundColor(new java.awt.Color(230, 232, 240));
            table.addCell(c);
        }
        for (List<String> row : t.rows()) for (String v : row) table.addCell(new PdfPCell(new Phrase(v == null ? "" : v, cellFont)));
        if (t.rows().isEmpty()) {
            PdfPCell none = new PdfPCell(new Phrase("No data for the selected filters.", cellFont));
            none.setColspan(Math.max(1, t.headers().size()));
            none.setHorizontalAlignment(Element.ALIGN_CENTER);
            table.addCell(none);
        }
        doc.add(table);
        doc.close();
        return out.toByteArray();
    }
}
