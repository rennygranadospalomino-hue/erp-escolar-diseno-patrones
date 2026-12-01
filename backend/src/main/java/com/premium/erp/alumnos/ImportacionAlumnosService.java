package com.premium.erp.alumnos;

import com.premium.erp.shared.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Importacion masiva de alumnos desde un .xlsx (primera hoja, fila 1 con encabezados). */
@Service
public class ImportacionAlumnosService {
    static final int MAX_FILAS = 2000;
    private static final List<String> COLUMNAS = List.of("tipo_doc", "nro_doc", "nombres", "apellido_paterno",
            "apellido_materno", "fecha_nacimiento", "sexo", "direccion", "email", "telefono",
            "apoderado_tipo_doc", "apoderado_nro_doc", "apoderado_nombres", "apoderado_apellido_paterno", "apoderado_apellido_materno",
            "apoderado_telefono", "apoderado_email", "parentesco");
    private static final Set<String> PARENTESCOS = Set.of("PADRE", "MADRE", "TUTOR", "ABUELO", "TIO", "HERMANO", "OTRO");
    private static final List<DateTimeFormatter> FORMATOS_FECHA = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("d/M/yyyy"), DateTimeFormatter.ofPattern("d-M-yyyy"));

    private final AlumnoService alumnos;
    private final JdbcClient jdbc;

    public ImportacionAlumnosService(AlumnoService alumnos, JdbcClient jdbc) {
        this.alumnos = alumnos;
        this.jdbc = jdbc;
    }

    public record ErrorFila(int fila, String mensaje) {}
    public record Resultado(int filas, int creados, int omitidos, int apoderadosVinculados, boolean soloValidacion, List<ErrorFila> errores) {}

    /** Plantilla .xlsx con encabezados y una fila de ejemplo. */
    public byte[] plantilla() {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet hoja = wb.createSheet("Alumnos");
            Row cab = hoja.createRow(0);
            for (int i = 0; i < COLUMNAS.size(); i++) cab.createCell(i).setCellValue(COLUMNAS.get(i));
            String[] ejemplo = {"DNI", "12345678", "Maria Luisa", "Quispe", "Huaman", "2016-05-20", "F",
                    "Av. Los Olivos 123", "", "999888777",
                    "DNI", "40123456", "Rosa", "Huaman", "Flores", "987654321", "", "MADRE"};
            Row fila = hoja.createRow(1);
            for (int i = 0; i < ejemplo.length; i++) fila.createCell(i).setCellValue(ejemplo[i]);
            for (int i = 0; i < COLUMNAS.size(); i++) hoja.setColumnWidth(i, 5200);
            wb.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw ApiException.badRequest("No se pudo generar la plantilla");
        }
    }

    public Resultado importar(long e, MultipartFile archivo, boolean soloValidar) {
        if (archivo == null || archivo.isEmpty()) throw ApiException.badRequest("Adjunte el archivo Excel (.xlsx)");
        String nombre = archivo.getOriginalFilename() == null ? "" : archivo.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!nombre.endsWith(".xlsx")) throw ApiException.badRequest("El archivo debe ser .xlsx (Excel moderno)");

        Set<String> existentes = new HashSet<>(jdbc.sql("SELECT CONCAT(tipo_doc, '|', nro_doc) FROM alumno WHERE empresa_id = :e")
                .param("e", e).query(String.class).list());

        List<ErrorFila> errores = new ArrayList<>();
        int filas = 0, creados = 0, omitidos = 0, vinculados = 0;
        DataFormatter fmt = new DataFormatter();
        try (InputStream in = archivo.getInputStream(); Workbook wb = new XSSFWorkbook(in)) {
            Sheet hoja = wb.getSheetAt(0);
            Map<String, Integer> idx = encabezados(hoja.getRow(0), fmt);
            for (String req : List.of("nro_doc", "nombres", "apellido_paterno", "fecha_nacimiento", "sexo")) {
                if (!idx.containsKey(req)) throw ApiException.badRequest("Falta la columna obligatoria: " + req);
            }
            int ultima = hoja.getLastRowNum();
            if (ultima > MAX_FILAS) throw ApiException.badRequest("Maximo " + MAX_FILAS + " filas por archivo");
            Set<String> enArchivo = new HashSet<>();
            for (int r = 1; r <= ultima; r++) {
                Row row = hoja.getRow(r);
                if (row == null || filaVacia(row, fmt)) continue;
                filas++;
                int nroFila = r + 1;
                try {
                    String tipo = texto(row, idx.get("tipo_doc"), fmt);
                    tipo = tipo.isEmpty() ? "DNI" : tipo.toUpperCase(Locale.ROOT);
                    String nro = texto(row, idx.get("nro_doc"), fmt);
                    String clave = tipo + "|" + nro;
                    if (existentes.contains(clave)) { omitidos++; continue; }
                    if (!enArchivo.add(clave)) throw ApiException.badRequest("Documento repetido en el archivo: " + nro);
                    String nombres = texto(row, idx.get("nombres"), fmt);
                    String apPat = texto(row, idx.get("apellido_paterno"), fmt);
                    if (nombres.isEmpty() || apPat.isEmpty()) throw ApiException.badRequest("Nombres y apellido paterno son obligatorios");
                    String sexo = texto(row, idx.get("sexo"), fmt).toUpperCase(Locale.ROOT);
                    if (!sexo.equals("M") && !sexo.equals("F")) throw ApiException.badRequest("El sexo debe ser M o F");
                    LocalDate nac = fecha(row.getCell(idx.get("fecha_nacimiento")), fmt);
                    String email = texto(row, idx.get("email"), fmt);
                    if (!email.isEmpty() && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw ApiException.badRequest("Email invalido");
                    AlumnoService.Persona p = new AlumnoService.Persona(tipo, nro, nombres, apPat,
                            texto(row, idx.get("apellido_materno"), fmt), texto(row, idx.get("direccion"), fmt),
                            email, texto(row, idx.get("telefono"), fmt));
                    // apoderado opcional: se valida ANTES de crear al alumno para no dejarlo sin su apoderado si hay un error
                    String apNro = texto(row, idx.get("apoderado_nro_doc"), fmt);
                    AlumnoService.Persona pa = null;
                    String parentesco = null;
                    if (!apNro.isEmpty()) {
                        String apTipo = texto(row, idx.get("apoderado_tipo_doc"), fmt);
                        apTipo = apTipo.isEmpty() ? "DNI" : apTipo.toUpperCase(Locale.ROOT);
                        String apNom = texto(row, idx.get("apoderado_nombres"), fmt);
                        String apApe = texto(row, idx.get("apoderado_apellido_paterno"), fmt);
                        if (apNom.isEmpty() || apApe.isEmpty()) throw ApiException.badRequest("El apoderado necesita nombres y apellido paterno");
                        if ("DNI".equals(apTipo) && !apNro.matches("\\d{8}")) throw ApiException.badRequest("El DNI del apoderado debe tener 8 digitos");
                        String apMail = texto(row, idx.get("apoderado_email"), fmt);
                        if (!apMail.isEmpty() && !apMail.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw ApiException.badRequest("Email del apoderado invalido");
                        parentesco = texto(row, idx.get("parentesco"), fmt).toUpperCase(Locale.ROOT);
                        if (parentesco.isEmpty()) parentesco = "OTRO";
                        if (!PARENTESCOS.contains(parentesco)) throw ApiException.badRequest("Parentesco invalido (use " + PARENTESCOS + ")");
                        pa = new AlumnoService.Persona(apTipo, apNro, apNom, apApe, texto(row, idx.get("apoderado_apellido_materno"), fmt),
                                "", apMail, texto(row, idx.get("apoderado_telefono"), fmt));
                    }
                    if (!soloValidar) {
                        long alumnoId = alumnos.crear(e, p, nac, sexo);
                        if (pa != null) {
                            Long apId = jdbc.sql("SELECT id FROM apoderado WHERE empresa_id = :e AND tipo_doc = :t AND nro_doc = :n LIMIT 1")
                                    .param("e", e).param("t", pa.tipoDoc()).param("n", pa.nroDoc()).query(Long.class).optional().orElse(null);
                            if (apId == null) apId = alumnos.crearApoderado(e, pa, null);
                            alumnos.vincular(e, alumnoId, apId, parentesco, true, true);
                            vinculados++;
                        }
                    } else {
                        validarSinGuardar(tipo, nro, nac);
                        if (pa != null) vinculados++;
                    }
                    creados++;
                } catch (ApiException ex) {
                    errores.add(new ErrorFila(nroFila, ex.getMessage()));
                } catch (RuntimeException ex) {
                    errores.add(new ErrorFila(nroFila, "No se pudo procesar la fila"));
                }
            }
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.badRequest("No se pudo leer el archivo Excel");
        }
        return new Resultado(filas, creados, omitidos, vinculados, soloValidar, errores);
    }

    private static void validarSinGuardar(String tipo, String nro, LocalDate nac) {
        if ("DNI".equals(tipo) && !nro.matches("\\d{8}")) throw ApiException.badRequest("El DNI debe tener 8 digitos");
        if (nro.isEmpty()) throw ApiException.badRequest("Indique el numero de documento");
        if (nac.isAfter(LocalDate.now())) throw ApiException.badRequest("La fecha de nacimiento no puede ser futura");
    }

    private static Map<String, Integer> encabezados(Row cab, DataFormatter fmt) {
        if (cab == null) throw ApiException.badRequest("El archivo no tiene encabezados en la primera fila");
        Map<String, Integer> idx = new HashMap<>();
        for (Cell c : cab) {
            String n = Normalizer.normalize(fmt.formatCellValue(c), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                    .trim().toLowerCase(Locale.ROOT).replaceAll("[\\s.]+", "_");
            if (!n.isEmpty()) idx.put(n, c.getColumnIndex());
        }
        return idx;
    }

    private static boolean filaVacia(Row row, DataFormatter fmt) {
        for (Cell c : row) if (!fmt.formatCellValue(c).isBlank()) return false;
        return true;
    }

    private static String texto(Row row, Integer col, DataFormatter fmt) {
        if (col == null) return "";
        Cell c = row.getCell(col);
        return c == null ? "" : fmt.formatCellValue(c).trim();
    }

    private static LocalDate fecha(Cell c, DataFormatter fmt) {
        if (c == null) throw ApiException.badRequest("Falta la fecha de nacimiento");
        if (c.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(c)) {
            return c.getLocalDateTimeCellValue().toLocalDate();
        }
        String s = fmt.formatCellValue(c).trim();
        for (DateTimeFormatter f : FORMATOS_FECHA) {
            try { return LocalDate.parse(s, f); } catch (DateTimeParseException ignored) { /* prueba el siguiente */ }
        }
        throw ApiException.badRequest("Fecha de nacimiento invalida (use AAAA-MM-DD o DD/MM/AAAA): " + s);
    }
}
