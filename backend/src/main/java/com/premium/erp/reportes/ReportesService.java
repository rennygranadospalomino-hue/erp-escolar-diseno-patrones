package com.premium.erp.reportes;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.saas.SaasService;
import com.premium.erp.shared.ApiException;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Catalogo de reportes del colegio, exportacion a Excel/PDF y reportes programados con historial. */
@Service
public class ReportesService {
    private static final Logger log = LoggerFactory.getLogger(ReportesService.class);
    public static final int MAX_FILAS_XLSX = 20000;
    public static final int MAX_FILAS_PDF = 3000;
    private static final int HISTORIAL_POR_PROGRAMADO = 30;

    private final JdbcClient jdbc;
    private final SaasService saas;
    private final AuditService audit;

    public ReportesService(JdbcClient jdbc, SaasService saas, AuditService audit) {
        this.jdbc = jdbc;
        this.saas = saas;
        this.audit = audit;
    }

    public record Def(String id, String nombre, String descripcion, String modulo, String permiso, List<String> parametros) {}
    public record ProgRow(Long id, Long empresaId, String reporte, String formato, String frecuencia, Integer dia,
                          int diasAtras, boolean activo, LocalDate ultimaEjecucion) {}
    public record EjecucionDto(Long id, Long programadoId, String reporte, String nombre, String formato, int filas,
                               java.time.LocalDateTime generadoEn) {}
    public record Archivo(String nombre, String formato, byte[] contenido) {}

    private static final List<Def> DEFS = List.of(
            new Def("nomina", "Nomina de alumnos matriculados", "Alumnos por nivel, grado y seccion del anio", "ACADEMICO", "alumnos.read", List.of("anioId", "seccionId")),
            new Def("matriculas", "Matricula y vacantes por seccion", "Capacidad, matriculados y vacantes", "ACADEMICO", "matricula.read", List.of("anioId")),
            new Def("asistencia", "Asistencia por alumno", "Resumen de asistencia en un rango de fechas", "ACADEMICO", "asistencia.read", List.of("anioId", "seccionId", "desde", "hasta")),
            new Def("deuda", "Deuda vencida", "Cuotas vencidas pendientes de pago por alumno", "FINANZAS", "finanzas.read", List.of()),
            new Def("cobranza", "Cobranza por fechas", "Pagos registrados en un rango de fechas", "FINANZAS", "finanzas.read", List.of("desde", "hasta")));

    private static Def def(String id) {
        return DEFS.stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow(() -> ApiException.notFound("Reporte no encontrado"));
    }

    // ---------------- catalogo ----------------
    public List<Def> catalogo(long e) {
        return DEFS.stream().filter(d -> Tenant.tienePermiso(d.permiso()) && saas.tieneFuncion(e, d.modulo())).toList();
    }

    private void exigirAcceso(long e, Def d) {
        if (!Tenant.tienePermiso(d.permiso())) throw ApiException.forbidden("No tiene permiso para este reporte");
        if (!saas.tieneFuncion(e, d.modulo())) throw ApiException.forbidden("Su plan no incluye este reporte");
    }

    // ---------------- generacion ----------------
    private static LocalDate fecha(Map<String, String> p, String k, LocalDate def) {
        String v = p.get(k);
        if (v == null || v.isBlank()) return def;
        try {
            return LocalDate.parse(v.trim());
        } catch (DateTimeParseException ex) {
            throw ApiException.badRequest("Fecha invalida en " + k + " (use AAAA-MM-DD)");
        }
    }

    private Long anio(long e, Map<String, String> p) {
        String v = p.get("anioId");
        if (v != null && !v.isBlank()) {
            long id;
            try {
                id = Long.parseLong(v.trim());
            } catch (NumberFormatException ex) {
                throw ApiException.badRequest("anioId invalido");
            }
            Integer n = jdbc.sql("SELECT COUNT(*) FROM anio_escolar WHERE id = :a AND empresa_id = :e").param("a", id).param("e", e).query(Integer.class).single();
            if (n == null || n == 0) throw ApiException.notFound("Anio escolar no encontrado");
            return id;
        }
        return jdbc.sql("SELECT id FROM anio_escolar WHERE empresa_id = :e ORDER BY (estado = 'ACTIVO') DESC, anio DESC LIMIT 1")
                .param("e", e).query(Long.class).optional().orElseThrow(() -> ApiException.badRequest("El colegio aun no tiene un anio escolar"));
    }

    private String nombreAnio(long id) {
        return jdbc.sql("SELECT nombre FROM anio_escolar WHERE id = :id").param("id", id).query(String.class).optional().orElse("");
    }

    private List<Object[]> filas(String sql, Map<String, Object> params, int cols, int max) {
        return jdbc.sql(sql + " LIMIT " + (max + 1)).params(params).query((ResultSet rs, int i) -> {
            Object[] f = new Object[cols];
            for (int c = 0; c < cols; c++) f[c] = rs.getObject(c + 1);
            return f;
        }).list();
    }

    private Tabla tabla(String id, String titulo, String sub, List<String> cols, List<Object[]> filas, List<Integer> montos, int max) {
        boolean cortado = filas.size() > max;
        return new Tabla(id, titulo, sub, cols, cortado ? new ArrayList<>(filas.subList(0, max)) : filas, montos, cortado);
    }

    private static final String ALUMNO = "CONCAT(a.apellido_paterno, ' ', COALESCE(a.apellido_materno, ''), ', ', a.nombres)";

    /** Genera la tabla de un reporte sin comprobar permisos (los comprueba quien llama). */
    public Tabla generar(long e, String id, Map<String, String> p, int max) {
        Def d = def(id);
        Map<String, Object> q = new HashMap<>();
        q.put("e", e);
        switch (id) {
            case "nomina" -> {
                long a = anio(e, p);
                q.put("a", a);
                String sec = "";
                if (p.get("seccionId") != null && !p.get("seccionId").isBlank()) {
                    sec = " AND m.seccion_id = :s";
                    q.put("s", Long.parseLong(p.get("seccionId").trim()));
                }
                return tabla(id, d.nombre(), nombreAnio(a), List.of("Codigo", "Alumno", "Documento", "Nivel", "Grado", "Seccion", "Estado"),
                        filas("SELECT a.codigo, " + ALUMNO + ", CONCAT(a.tipo_doc, ' ', a.nro_doc), n.nombre, g.nombre, s.nombre, m.estado "
                                + "FROM matricula m JOIN alumno a ON a.id = m.alumno_id JOIN seccion s ON s.id = m.seccion_id "
                                + "JOIN grado g ON g.id = s.grado_id JOIN nivel n ON n.id = g.nivel_id "
                                + "WHERE m.empresa_id = :e AND m.anio_escolar_id = :a" + sec
                                + " ORDER BY n.orden, g.orden, s.nombre, a.apellido_paterno, a.nombres", q, 7, max),
                        List.of(), max);
            }
            case "matriculas" -> {
                long a = anio(e, p);
                q.put("a", a);
                return tabla(id, d.nombre(), nombreAnio(a), List.of("Nivel", "Grado", "Seccion", "Capacidad", "Matriculados", "Vacantes"),
                        filas("SELECT n.nombre, g.nombre, s.nombre, s.capacidad, COUNT(m.id), s.capacidad - COUNT(m.id) "
                                + "FROM seccion s JOIN grado g ON g.id = s.grado_id JOIN nivel n ON n.id = g.nivel_id "
                                + "LEFT JOIN matricula m ON m.seccion_id = s.id AND m.estado = 'MATRICULADO' "
                                + "WHERE s.empresa_id = :e AND s.anio_escolar_id = :a AND s.activo = 1 "
                                + "GROUP BY n.orden, n.nombre, g.orden, g.nombre, s.id, s.nombre, s.capacidad "
                                + "ORDER BY n.orden, g.orden, s.nombre", q, 6, max),
                        List.of(), max);
            }
            case "asistencia" -> {
                long a = anio(e, p);
                LocalDate h = fecha(p, "hasta", LocalDate.now(SaasService.ZONA));
                LocalDate dsd = fecha(p, "desde", h.minusDays(30));
                q.put("a", a);
                q.put("d", dsd);
                q.put("h", h);
                String sec = "";
                if (p.get("seccionId") != null && !p.get("seccionId").isBlank()) {
                    sec = " AND m.seccion_id = :s";
                    q.put("s", Long.parseLong(p.get("seccionId").trim()));
                }
                return tabla(id, d.nombre(), nombreAnio(a) + " | " + dsd + " al " + h,
                        List.of("Codigo", "Alumno", "Grado y seccion", "Asistio", "Faltas", "Tardanzas", "Justificadas", "Dias", "% asistencia"),
                        filas("SELECT a.codigo, " + ALUMNO + ", CONCAT(g.nombre, ' ', s.nombre), "
                                + "SUM(x.estado = 'ASISTIO'), SUM(x.estado = 'FALTA'), SUM(x.estado = 'TARDANZA'), SUM(x.estado = 'JUSTIFICADO'), "
                                + "COUNT(x.id), ROUND(100 * SUM(x.estado IN ('ASISTIO','TARDANZA')) / COUNT(x.id), 1) "
                                + "FROM asistencia x JOIN matricula m ON m.id = x.matricula_id JOIN alumno a ON a.id = m.alumno_id "
                                + "JOIN seccion s ON s.id = m.seccion_id JOIN grado g ON g.id = s.grado_id "
                                + "WHERE x.empresa_id = :e AND m.anio_escolar_id = :a AND x.fecha BETWEEN :d AND :h" + sec
                                + " GROUP BY m.id, a.codigo, a.apellido_paterno, a.apellido_materno, a.nombres, g.orden, g.nombre, s.nombre "
                                + "ORDER BY g.orden, s.nombre, a.apellido_paterno, a.nombres", q, 9, max),
                        List.of(), max);
            }
            case "deuda" -> {
                LocalDate h = LocalDate.now(SaasService.ZONA);
                q.put("h", h);
                return tabla(id, d.nombre(), "Al " + h, List.of("Codigo", "Alumno", "Concepto", "Vencimiento", "Importe", "Pagado", "Saldo", "Dias de atraso"),
                        filas("SELECT a.codigo, " + ALUMNO + ", c.descripcion, c.fecha_vencimiento, c.monto - c.descuento, c.monto_pagado, "
                                + "c.monto - c.descuento - c.monto_pagado, DATEDIFF(:h, c.fecha_vencimiento) "
                                + "FROM cuota c JOIN alumno a ON a.id = c.alumno_id "
                                + "WHERE c.empresa_id = :e AND c.estado IN ('PENDIENTE','PARCIAL') AND c.fecha_vencimiento < :h "
                                + "ORDER BY DATEDIFF(:h, c.fecha_vencimiento) DESC, a.apellido_paterno, a.nombres", q, 8, max),
                        List.of(4, 5, 6), max);
            }
            case "cobranza" -> {
                LocalDate h = fecha(p, "hasta", LocalDate.now(SaasService.ZONA));
                LocalDate dsd = fecha(p, "desde", h.withDayOfMonth(1));
                q.put("d", dsd);
                q.put("h", h.plusDays(1));
                return tabla(id, d.nombre(), dsd + " al " + h, List.of("Recibo", "Fecha", "Alumno", "Medio", "Referencia", "Monto"),
                        filas("SELECT p.numero, p.fecha, " + ALUMNO + ", p.medio, p.referencia, p.monto_total "
                                + "FROM pago p JOIN alumno a ON a.id = p.alumno_id "
                                + "WHERE p.empresa_id = :e AND p.estado = 'ACTIVO' AND p.fecha >= :d AND p.fecha < :h "
                                + "ORDER BY p.fecha", q, 6, max),
                        List.of(5), max);
            }
            default -> throw ApiException.notFound("Reporte no encontrado");
        }
    }

    private String colegio(long e) {
        return jdbc.sql("SELECT razon_social FROM empresa WHERE id = :e").param("e", e).query(String.class).optional().orElse("");
    }

    private Archivo archivo(long e, Tabla t, String formato) {
        String f = formato == null ? "XLSX" : formato.trim().toUpperCase();
        String base = t.id() + "_" + LocalDate.now(SaasService.ZONA);
        if (f.equals("PDF")) return new Archivo(base + ".pdf", "PDF", Exportador.pdf(t, colegio(e)));
        if (f.equals("XLSX")) return new Archivo(base + ".xlsx", "XLSX", Exportador.xlsx(t, colegio(e)));
        throw ApiException.badRequest("Formato invalido (JSON, XLSX o PDF)");
    }

    /** Reporte pedido por un usuario: valida permisos, plan y formato. */
    public Object exportar(long e, String id, String formato, Map<String, String> p) {
        Def d = def(id);
        exigirAcceso(e, d);
        String f = formato == null || formato.isBlank() ? "JSON" : formato.trim().toUpperCase();
        if (!f.equals("JSON") && !f.equals("XLSX") && !f.equals("PDF")) throw ApiException.badRequest("Formato invalido (JSON, XLSX o PDF)");
        Tabla t = generar(e, id, p, f.equals("PDF") ? MAX_FILAS_PDF : MAX_FILAS_XLSX);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("reporte", id);
        det.put("formato", f);
        det.put("filas", t.filas().size());
        audit.registrar(e, "REPORTE_EXPORTAR", "reporte", id, det);
        return f.equals("JSON") ? t : archivo(e, t, f);
    }

    // ---------------- programados ----------------
    public List<ProgRow> programados(long e) {
        return jdbc.sql("SELECT id, empresa_id, reporte, formato, frecuencia, dia, dias_atras, activo, ultima_ejecucion "
                + "FROM reporte_programado WHERE empresa_id = :e ORDER BY id DESC").param("e", e).query(ProgRow.class).list();
    }

    @Transactional
    public long crearProgramado(long e, String reporte, String formato, String frecuencia, Integer dia, Integer diasAtras) {
        Def d = def(reporte);
        exigirAcceso(e, d);
        String fo = formato == null ? "XLSX" : formato.trim().toUpperCase();
        if (!fo.equals("XLSX") && !fo.equals("PDF")) throw ApiException.badRequest("Formato invalido (XLSX o PDF)");
        String fr = frecuencia == null ? "" : frecuencia.trim().toUpperCase();
        if (!List.of("DIARIA", "SEMANAL", "MENSUAL").contains(fr)) throw ApiException.badRequest("Frecuencia invalida (DIARIA, SEMANAL o MENSUAL)");
        if (fr.equals("SEMANAL") && (dia == null || dia < 1 || dia > 7)) throw ApiException.badRequest("Para SEMANAL indique el dia (1 lunes a 7 domingo)");
        if (fr.equals("MENSUAL") && (dia == null || dia < 1 || dia > 28)) throw ApiException.badRequest("Para MENSUAL indique el dia del mes (1 a 28)");
        int da = diasAtras == null ? 30 : diasAtras;
        if (da < 1 || da > 366) throw ApiException.badRequest("Los dias hacia atras deben estar entre 1 y 366");
        var kh = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.sql("INSERT INTO reporte_programado (empresa_id, reporte, formato, frecuencia, dia, dias_atras, creado_por) VALUES (:e, :r, :f, :fr, :d, :da, :u)")
                .param("e", e).param("r", reporte).param("f", fo).param("fr", fr).param("d", fr.equals("DIARIA") ? null : dia).param("da", da)
                .param("u", Tenant.userOrNull() == null ? null : Tenant.userOrNull().id()).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "reporte_programado", id, null);
        return id;
    }

    @Transactional
    public void activoProgramado(long e, long id, boolean activo) {
        int n = jdbc.sql("UPDATE reporte_programado SET activo = :a WHERE id = :id AND empresa_id = :e").param("a", activo).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Reporte programado no encontrado");
        audit.registrar(e, activo ? "ACTIVAR" : "DESACTIVAR", "reporte_programado", id, null);
    }

    private ProgRow programado(long e, long id) {
        return jdbc.sql("SELECT id, empresa_id, reporte, formato, frecuencia, dia, dias_atras, activo, ultima_ejecucion FROM reporte_programado "
                + "WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).query(ProgRow.class).optional()
                .orElseThrow(() -> ApiException.notFound("Reporte programado no encontrado"));
    }

    /** Genera y guarda el archivo de un programado. Devuelve el id de la ejecucion. */
    @Transactional
    public long ejecutar(ProgRow pr, LocalDate hoy) {
        Map<String, String> p = new HashMap<>();
        p.put("hasta", hoy.toString());
        p.put("desde", hoy.minusDays(pr.diasAtras()).toString());
        boolean pdf = "PDF".equals(pr.formato());
        Tabla t = generar(pr.empresaId(), pr.reporte(), p, pdf ? MAX_FILAS_PDF : MAX_FILAS_XLSX);
        Archivo a = archivo(pr.empresaId(), t, pr.formato());
        var kh = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.sql("INSERT INTO reporte_ejecucion (empresa_id, programado_id, reporte, nombre, formato, filas, contenido) VALUES (:e, :p, :r, :n, :f, :fi, :c)")
                .param("e", pr.empresaId()).param("p", pr.id()).param("r", pr.reporte()).param("n", a.nombre()).param("f", a.formato())
                .param("fi", t.filas().size()).param("c", a.contenido()).update(kh);
        jdbc.sql("UPDATE reporte_programado SET ultima_ejecucion = :h WHERE id = :id").param("h", hoy).param("id", pr.id()).update();
        jdbc.sql("DELETE FROM reporte_ejecucion WHERE programado_id = :p AND id NOT IN (SELECT id FROM (SELECT id FROM reporte_ejecucion "
                + "WHERE programado_id = :p ORDER BY id DESC LIMIT " + HISTORIAL_POR_PROGRAMADO + ") x)").param("p", pr.id()).update();
        return kh.getKey().longValue();
    }

    public long ejecutarAhora(long e, long id) {
        ProgRow pr = programado(e, id);
        exigirAcceso(e, def(pr.reporte()));
        long r = ejecutar(pr, LocalDate.now(SaasService.ZONA));
        audit.registrar(e, "REPORTE_PROGRAMADO_EJECUTAR", "reporte_programado", id, null);
        return r;
    }

    /** Tarea diaria: ejecuta lo que toca hoy. Un fallo en un reporte no detiene a los demas. */
    public int ejecutarPendientes(LocalDate hoy) {
        List<ProgRow> l = jdbc.sql("SELECT id, empresa_id, reporte, formato, frecuencia, dia, dias_atras, activo, ultima_ejecucion FROM reporte_programado "
                + "WHERE activo = 1 AND (ultima_ejecucion IS NULL OR ultima_ejecucion < :h)").param("h", hoy).query(ProgRow.class).list();
        int n = 0;
        for (ProgRow pr : l) {
            boolean toca = switch (pr.frecuencia()) {
                case "DIARIA" -> true;
                case "SEMANAL" -> pr.dia() != null && hoy.getDayOfWeek().getValue() == pr.dia();
                case "MENSUAL" -> pr.dia() != null && hoy.getDayOfMonth() == pr.dia();
                default -> false;
            };
            if (!toca) continue;
            try {
                Def d = def(pr.reporte());
                if (!saas.disponible(pr.empresaId(), d.modulo())) continue;
                ejecutar(pr, hoy);
                n++;
            } catch (Exception ex) {
                log.error("Fallo el reporte programado {}", pr.id(), ex);
            }
        }
        return n;
    }

    public List<EjecucionDto> ejecuciones(long e) {
        return jdbc.sql("SELECT id, programado_id, reporte, nombre, formato, filas, generado_en FROM reporte_ejecucion "
                + "WHERE empresa_id = :e ORDER BY id DESC LIMIT 100").param("e", e).query(EjecucionDto.class).list();
    }

    public Archivo ejecucion(long e, long id) {
        return jdbc.sql("SELECT nombre, formato, contenido FROM reporte_ejecucion WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query((rs, i) -> new Archivo(rs.getString(1), rs.getString(2), rs.getBytes(3)))
                .optional().orElseThrow(() -> ApiException.notFound("Archivo no encontrado"));
    }
}
