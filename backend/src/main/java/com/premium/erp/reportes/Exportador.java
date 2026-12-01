package com.premium.erp.reportes;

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
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Convierte una Tabla a Excel o PDF. No usa AWT para medir columnas, asi funciona en servidores sin fuentes. */
public final class Exportador {
    private Exportador() {}

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Texto de una celda tal como se muestra al usuario (fechas dd/MM/yyyy, nulos vacios). */
    public static String texto(Object v) {
        if (v == null) return "";
        if (v instanceof java.sql.Date d) return d.toLocalDate().format(FECHA);
        if (v instanceof LocalDate d) return d.format(FECHA);
        if (v instanceof Timestamp t) return t.toLocalDateTime().format(FECHA_HORA);
        if (v instanceof LocalDateTime t) return t.format(FECHA_HORA);
        if (v instanceof BigDecimal b) return b.stripTrailingZeros().scale() < 0 ? b.setScale(0).toPlainString() : b.toPlainString();
        return String.valueOf(v);
    }

    private static String monto(Object v) {
        return v instanceof Number n ? String.format(java.util.Locale.US, "%,.2f", n.doubleValue()) : texto(v);
    }

    private static BigDecimal sumar(List<Object[]> filas, int col) {
        BigDecimal t = BigDecimal.ZERO;
        for (Object[] f : filas) if (f[col] instanceof Number n) t = t.add(new BigDecimal(n.toString()));
        return t;
    }

    public static byte[] xlsx(Tabla t, String colegio) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sh = wb.createSheet(t.titulo().length() > 30 ? t.titulo().substring(0, 30) : t.titulo());
            XSSFFont negrita = wb.createFont();
            negrita.setBold(true);
            CellStyle cab = wb.createCellStyle();
            cab.setFont(negrita);
            cab.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            cab.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            DataFormat fmt = wb.createDataFormat();
            CellStyle dinero = wb.createCellStyle();
            dinero.setDataFormat(fmt.getFormat("#,##0.00"));
            CellStyle total = wb.createCellStyle();
            total.setFont(negrita);
            total.setDataFormat(fmt.getFormat("#,##0.00"));

            int r = 0;
            Row titulo = sh.createRow(r++);
            titulo.createCell(0).setCellValue(colegio + " - " + t.titulo());
            titulo.getCell(0).setCellStyle(cab);
            sh.createRow(r++).createCell(0).setCellValue(t.subtitulo() == null ? "" : t.subtitulo());
            r++;
            Row h = sh.createRow(r++);
            int n = t.columnas().size();
            int[] ancho = new int[n];
            for (int c = 0; c < n; c++) {
                h.createCell(c).setCellValue(t.columnas().get(c));
                h.getCell(c).setCellStyle(cab);
                ancho[c] = t.columnas().get(c).length();
            }
            for (Object[] f : t.filas()) {
                Row row = sh.createRow(r++);
                for (int c = 0; c < n; c++) {
                    Object v = f[c];
                    if (v instanceof Number num) {
                        row.createCell(c).setCellValue(num.doubleValue());
                        if (t.columnasMonto().contains(c)) row.getCell(c).setCellStyle(dinero);
                        ancho[c] = Math.max(ancho[c], 12);
                    } else {
                        String s = texto(v);
                        row.createCell(c).setCellValue(s);
                        ancho[c] = Math.max(ancho[c], Math.min(s.length(), 60));
                    }
                }
            }
            if (!t.columnasMonto().isEmpty()) {
                Row row = sh.createRow(r++);
                row.createCell(0).setCellValue("TOTAL");
                row.getCell(0).setCellStyle(cab);
                for (int c : t.columnasMonto()) {
                    row.createCell(c).setCellValue(sumar(t.filas(), c).doubleValue());
                    row.getCell(c).setCellStyle(total);
                }
            }
            if (t.truncado()) sh.createRow(r).createCell(0).setCellValue("Aviso: el reporte se corto en el limite de filas. Acote los filtros.");
            for (int c = 0; c < n; c++) sh.setColumnWidth(c, Math.min(255, ancho[c] + 2) * 256);
            sh.createFreezePane(0, 4);
            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el Excel", e);
        }
    }

    public static byte[] pdf(Tabla t, String colegio) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 28, 28, 30, 30);
            PdfWriter.getInstance(doc, out);
            doc.open();
            Font ft = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13);
            Font fs = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.DARK_GRAY);
            Font fh = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8);
            Font fc = FontFactory.getFont(FontFactory.HELVETICA, 8);
            doc.add(new Paragraph(colegio, fs));
            doc.add(new Paragraph(t.titulo(), ft));
            Paragraph sub = new Paragraph((t.subtitulo() == null ? "" : t.subtitulo() + "   ") + "Generado: "
                    + LocalDateTime.now().format(FECHA_HORA), fs);
            sub.setSpacingAfter(8);
            doc.add(sub);
            int n = t.columnas().size();
            float[] w = new float[n];
            for (int c = 0; c < n; c++) {
                int max = t.columnas().get(c).length();
                for (Object[] f : t.filas().subList(0, Math.min(t.filas().size(), 200))) max = Math.max(max, Math.min(texto(f[c]).length(), 40));
                w[c] = Math.max(6, max);
            }
            PdfPTable tb = new PdfPTable(n);
            tb.setWidthPercentage(100);
            tb.setWidths(w);
            tb.setHeaderRows(1);
            for (String c : t.columnas()) {
                PdfPCell cell = new PdfPCell(new Phrase(c, fh));
                cell.setBackgroundColor(new Color(225, 232, 245));
                cell.setPadding(4);
                tb.addCell(cell);
            }
            for (Object[] f : t.filas()) {
                for (int c = 0; c < n; c++) {
                    boolean m = t.columnasMonto().contains(c);
                    PdfPCell cell = new PdfPCell(new Phrase(m ? monto(f[c]) : texto(f[c]), fc));
                    cell.setPadding(3);
                    if (m || f[c] instanceof Number) cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
                    tb.addCell(cell);
                }
            }
            if (!t.columnasMonto().isEmpty()) {
                for (int c = 0; c < n; c++) {
                    String s = c == 0 ? "TOTAL" : t.columnasMonto().contains(c) ? monto(sumar(t.filas(), c)) : "";
                    PdfPCell cell = new PdfPCell(new Phrase(s, fh));
                    cell.setBackgroundColor(new Color(240, 240, 240));
                    cell.setPadding(4);
                    if (t.columnasMonto().contains(c)) cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
                    tb.addCell(cell);
                }
            }
            doc.add(tb);
            if (t.truncado()) doc.add(new Paragraph("Aviso: el reporte se corto en el limite de filas. Acote los filtros.", fs));
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el PDF", e);
        }
    }
}
