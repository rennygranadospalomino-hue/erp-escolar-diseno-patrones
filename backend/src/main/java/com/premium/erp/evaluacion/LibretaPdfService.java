package com.premium.erp.evaluacion;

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
import com.premium.erp.shared.ApiException;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Genera la libreta de notas de una matricula en PDF (A4). */
@Service
public class LibretaPdfService {
    private static final BigDecimal APROBATORIA = new BigDecimal("11");

    private final EvaluacionService evaluacion;
    private final JdbcClient jdbc;

    public LibretaPdfService(EvaluacionService evaluacion, JdbcClient jdbc) {
        this.evaluacion = evaluacion;
        this.jdbc = jdbc;
    }

    public byte[] generar(long e, long matriculaId) {
        EvaluacionService.LibretaDto d = evaluacion.libreta(e, matriculaId);
        String colegio = jdbc.sql("SELECT razon_social FROM empresa WHERE id = :e").param("e", e)
                .query(String.class).optional().orElse("");
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font fTitulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
            Font fSub = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
            Font fNegrita = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
            Font fNormal = FontFactory.getFont(FontFactory.HELVETICA, 10);
            Font fCab = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE);
            Font fRojo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, new Color(180, 30, 30));

            Paragraph p = new Paragraph(colegio, fTitulo);
            p.setAlignment(Element.ALIGN_CENTER);
            doc.add(p);
            p = new Paragraph("LIBRETA DE NOTAS " + d.anio(), fNegrita);
            p.setAlignment(Element.ALIGN_CENTER);
            p.setSpacingAfter(12);
            doc.add(p);

            doc.add(new Paragraph("Alumno: " + d.alumno(), fNegrita));
            doc.add(new Paragraph("Codigo: " + d.codigo() + "    Nivel: " + d.nivel() + "    Grado: " + d.grado()
                    + "    Seccion: " + d.seccion(), fNormal));
            Paragraph fecha = new Paragraph("Emitida el " + LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), fSub);
            fecha.setSpacingAfter(12);
            doc.add(fecha);

            if (d.cursos().isEmpty()) {
                doc.add(new Paragraph("La seccion aun no tiene cursos asignados.", fNormal));
            } else {
                List<EvaluacionService.LibretaNota> periodos = d.cursos().get(0).notas();
                int cols = periodos.size() + 2;
                PdfPTable t = new PdfPTable(cols);
                t.setWidthPercentage(100);
                float[] w = new float[cols];
                w[0] = 4f;
                for (int i = 1; i < cols; i++) w[i] = 1.4f;
                t.setWidths(w);

                t.addCell(celda("Curso", fCab, Element.ALIGN_LEFT, new Color(40, 70, 120)));
                for (EvaluacionService.LibretaNota n : periodos) t.addCell(celda(n.periodo(), fCab, Element.ALIGN_CENTER, new Color(40, 70, 120)));
                t.addCell(celda("Promedio", fCab, Element.ALIGN_CENTER, new Color(40, 70, 120)));

                for (EvaluacionService.LibretaFila c : d.cursos()) {
                    t.addCell(celda(c.curso(), fNormal, Element.ALIGN_LEFT, null));
                    for (EvaluacionService.LibretaNota n : c.notas()) t.addCell(celdaNota(n.nota(), fNormal, fRojo));
                    t.addCell(celdaNota(c.promedio(), fNegrita, fRojo));
                }
                PdfPCell etiqueta = celda("Promedio general", fNegrita, Element.ALIGN_LEFT, new Color(235, 235, 235));
                etiqueta.setColspan(cols - 1);
                t.addCell(etiqueta);
                PdfPCell general = celdaNota(d.promedioGeneral(), fNegrita, fRojo);
                general.setBackgroundColor(new Color(235, 235, 235));
                t.addCell(general);
                doc.add(t);

                Paragraph nota = new Paragraph("Escala vigesimal (0-20). Nota aprobatoria: " + APROBATORIA.toPlainString()
                        + ". Las notas en rojo estan por debajo de la nota aprobatoria.", fSub);
                nota.setSpacingBefore(8);
                doc.add(nota);
            }

            Paragraph firmas = new Paragraph("\n\n\n______________________________          ______________________________\n"
                    + "          Direccion                                          Tutor(a)", fSub);
            firmas.setAlignment(Element.ALIGN_CENTER);
            doc.add(firmas);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw ApiException.badRequest("No se pudo generar el PDF de la libreta");
        }
    }

    private static PdfPCell celda(String texto, Font f, int alineacion, Color fondo) {
        PdfPCell c = new PdfPCell(new Phrase(texto == null ? "" : texto, f));
        c.setHorizontalAlignment(alineacion);
        c.setPadding(5);
        if (fondo != null) c.setBackgroundColor(fondo);
        return c;
    }

    private static PdfPCell celdaNota(BigDecimal nota, Font normal, Font rojo) {
        if (nota == null) return celda("-", normal, Element.ALIGN_CENTER, null);
        Font f = nota.compareTo(APROBATORIA) < 0 ? rojo : normal;
        return celda(nota.setScale(1, java.math.RoundingMode.HALF_UP).toPlainString(), f, Element.ALIGN_CENTER, null);
    }
}
