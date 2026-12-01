package com.premium.erp.reportes;

import com.premium.erp.core.security.Tenant;
import com.premium.erp.saas.SaasService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Tableros por rol. Cada bloque aparece solo si el usuario tiene el permiso y el plan incluye el modulo. */
@Service
public class DashboardService {
    private final JdbcClient jdbc;
    private final SaasService saas;

    public DashboardService(JdbcClient jdbc, SaasService saas) {
        this.jdbc = jdbc;
        this.saas = saas;
    }

    private boolean ok(long e, String permiso, String modulo) {
        return Tenant.tienePermiso(permiso) && saas.tieneFuncion(e, modulo);
    }

    private BigDecimal dinero(String sql, Map<String, Object> p) {
        BigDecimal v = jdbc.sql(sql).params(p).query(BigDecimal.class).single();
        return v == null ? BigDecimal.ZERO : v;
    }

    private Integer entero(String sql, Map<String, Object> p) {
        Integer v = jdbc.sql(sql).params(p).query(Integer.class).single();
        return v == null ? 0 : v;
    }

    public Map<String, Object> direccion(long e) {
        LocalDate hoy = LocalDate.now(SaasService.ZONA);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("fecha", hoy);
        Map<String, Object> pe = Map.of("e", e);

        if (ok(e, "matricula.read", "ACADEMICO")) {
            Long anio = jdbc.sql("SELECT id FROM anio_escolar WHERE empresa_id = :e ORDER BY (estado = 'ACTIVO') DESC, anio DESC LIMIT 1")
                    .param("e", e).query(Long.class).optional().orElse(null);
            if (anio != null) {
                Map<String, Object> pa = Map.of("e", e, "a", anio);
                int mat = entero("SELECT COUNT(*) FROM matricula WHERE empresa_id = :e AND anio_escolar_id = :a AND estado = 'MATRICULADO'", pa);
                int cap = entero("SELECT COALESCE(SUM(capacidad), 0) FROM seccion WHERE empresa_id = :e AND anio_escolar_id = :a AND activo = 1", pa);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("matriculados", mat);
                m.put("capacidad", cap);
                m.put("ocupacionPct", cap == 0 ? 0 : Math.round(100.0 * mat / cap));
                r.put("matricula", m);
            }
        }
        if (ok(e, "asistencia.read", "ACADEMICO")) {
            r.put("asistencia7d", jdbc.sql("SELECT x.fecha AS fecha, COUNT(*) AS registros, "
                            + "ROUND(100 * SUM(x.estado IN ('ASISTIO','TARDANZA')) / COUNT(*), 1) AS porcentaje "
                            + "FROM asistencia x WHERE x.empresa_id = :e AND x.fecha >= :d GROUP BY x.fecha ORDER BY x.fecha")
                    .param("e", e).param("d", hoy.minusDays(6)).query().listOfRows());
        }
        if (ok(e, "finanzas.read", "FINANZAS")) {
            Map<String, Object> pf = Map.of("e", e, "h", hoy);
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("deudaVencida", dinero("SELECT COALESCE(SUM(monto - descuento - monto_pagado), 0) FROM cuota WHERE empresa_id = :e "
                    + "AND estado IN ('PENDIENTE','PARCIAL') AND fecha_vencimiento < :h", pf));
            f.put("alumnosMorosos", entero("SELECT COUNT(DISTINCT alumno_id) FROM cuota WHERE empresa_id = :e "
                    + "AND estado IN ('PENDIENTE','PARCIAL') AND fecha_vencimiento < :h", pf));
            LocalDate mes = hoy.withDayOfMonth(1);
            f.put("recaudoMes", dinero("SELECT COALESCE(SUM(monto_total), 0) FROM pago WHERE empresa_id = :e AND estado = 'ACTIVO' AND fecha >= :d",
                    Map.of("e", e, "d", mes)));
            f.put("recaudoMesAnterior", dinero("SELECT COALESCE(SUM(monto_total), 0) FROM pago WHERE empresa_id = :e AND estado = 'ACTIVO' "
                    + "AND fecha >= :d AND fecha < :h", Map.of("e", e, "d", mes.minusMonths(1), "h", mes)));
            f.put("recaudoPorMes", jdbc.sql("SELECT DATE_FORMAT(fecha, '%Y-%m') AS mes, SUM(monto_total) AS monto FROM pago "
                            + "WHERE empresa_id = :e AND estado = 'ACTIVO' AND fecha >= :d GROUP BY DATE_FORMAT(fecha, '%Y-%m') ORDER BY mes")
                    .param("e", e).param("d", mes.minusMonths(5)).query().listOfRows());
            r.put("finanzas", f);
        }
        if (ok(e, "ia.read", "IA")) {
            Map<String, Object> ia = new LinkedHashMap<>();
            ia.put("pendientes", entero("SELECT COUNT(*) FROM ia_alerta WHERE empresa_id = :e AND estado = 'PENDIENTE'", pe));
            ia.put("altas", entero("SELECT COUNT(*) FROM ia_alerta WHERE empresa_id = :e AND estado = 'PENDIENTE' AND nivel = 'ALTO'", pe));
            r.put("alertasIa", ia);
        }
        if (ok(e, "crm.read", "ADMISION")) {
            r.put("admision", Map.of("prospectosAbiertos", entero("SELECT COUNT(*) FROM crm_lead WHERE empresa_id = :e AND estado = 'ABIERTO'", pe)));
        }
        return r;
    }

    /** Tablero del docente: sus cursos del anio activo, asistencia de hoy y notas del periodo abierto. */
    public Map<String, Object> docente(long e) {
        long u = Tenant.user().id();
        LocalDate hoy = LocalDate.now(SaasService.ZONA);
        Long periodo = jdbc.sql("SELECT p.id FROM periodo p JOIN anio_escolar a ON a.id = p.anio_escolar_id WHERE p.empresa_id = :e "
                        + "AND a.estado = 'ACTIVO' AND p.estado = 'ABIERTO' ORDER BY p.orden DESC LIMIT 1")
                .param("e", e).query(Long.class).optional().orElse(null);
        List<Map<String, Object>> cursos = jdbc.sql("SELECT cs.id AS cursoSeccionId, s.id AS seccionId, CONCAT(g.nombre, ' ', s.nombre) AS seccion, c.nombre AS curso, "
                        + "(SELECT COUNT(*) FROM matricula m WHERE m.seccion_id = s.id AND m.estado = 'MATRICULADO') AS alumnos, "
                        + "(SELECT COUNT(*) FROM asistencia x JOIN matricula m2 ON m2.id = x.matricula_id WHERE m2.seccion_id = s.id AND x.fecha = :h) AS asistenciaHoy, "
                        + "(SELECT COUNT(*) FROM nota n WHERE n.curso_seccion_id = cs.id AND n.periodo_id = :p) AS notasRegistradas "
                        + "FROM curso_seccion cs JOIN seccion s ON s.id = cs.seccion_id JOIN grado g ON g.id = s.grado_id "
                        + "JOIN curso c ON c.id = cs.curso_id JOIN anio_escolar a ON a.id = s.anio_escolar_id "
                        + "WHERE cs.empresa_id = :e AND cs.docente_usuario_id = :u AND a.estado = 'ACTIVO' ORDER BY g.orden, s.nombre, c.nombre")
                .param("e", e).param("u", u).param("h", hoy).param("p", periodo == null ? -1L : periodo).query().listOfRows();
        long sinAsistencia = cursos.stream().filter(c -> ((Number) c.get("asistenciaHoy")).intValue() == 0).map(c -> c.get("seccionId")).distinct().count();
        long notasPendientes = cursos.stream().filter(c -> ((Number) c.get("notasRegistradas")).intValue() < ((Number) c.get("alumnos")).intValue()).count();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("fecha", hoy);
        r.put("periodoAbierto", periodo != null);
        r.put("cursos", cursos);
        r.put("seccionesSinAsistenciaHoy", sinAsistencia);
        r.put("cursosConNotasPendientes", periodo == null ? 0 : notasPendientes);
        return r;
    }
}
