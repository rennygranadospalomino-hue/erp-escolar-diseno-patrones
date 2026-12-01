package com.premium.erp.reportes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class ExportadorTest {
    private Tabla ejemplo() {
        List<Object[]> filas = List.of(
                new Object[]{"AL000001", "Perez Gomez, Ana", LocalDate.of(2027, 3, 15), new BigDecimal("300.00")},
                new Object[]{"AL000002", "Ramos, Luis", null, new BigDecimal("150.50")});
        return new Tabla("deuda", "Deuda vencida", "Al 2027-04-01", List.of("Codigo", "Alumno", "Vence", "Saldo"), filas, List.of(3), false);
    }

    @Test
    void excelTieneCabecerasDatosYTotal() throws Exception {
        byte[] b = Exportador.xlsx(ejemplo(), "Colegio Demo");
        assertTrue(b.length > 100 && b[0] == 'P' && b[1] == 'K');
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(b))) {
            Sheet sh = wb.getSheetAt(0);
            assertEquals("Codigo", sh.getRow(3).getCell(0).getStringCellValue());
            assertEquals("Perez Gomez, Ana", sh.getRow(4).getCell(1).getStringCellValue());
            assertEquals("15/03/2027", sh.getRow(4).getCell(2).getStringCellValue());
            assertEquals(300.0, sh.getRow(4).getCell(3).getNumericCellValue(), 0.001);
            assertEquals("TOTAL", sh.getRow(6).getCell(0).getStringCellValue());
            assertEquals(450.5, sh.getRow(6).getCell(3).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void pdfEsValido() {
        byte[] b = Exportador.pdf(ejemplo(), "Colegio Demo");
        assertTrue(b.length > 500);
        assertEquals("%PDF", new String(b, 0, 4));
    }

    @Test
    void textoFormateaFechasYNulos() {
        assertEquals("", Exportador.texto(null));
        assertEquals("01/02/2027", Exportador.texto(LocalDate.of(2027, 2, 1)));
        assertEquals("12", Exportador.texto(new BigDecimal("12.000")));
    }
}
