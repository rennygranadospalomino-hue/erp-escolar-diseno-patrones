package com.premium.erp.ia;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IA explicable: modelos de puntaje transparentes (reglas y pesos visibles), sin cajas negras.
 * Principios: solo informan, toda alerta requiere revision humana y nunca se ejecuta una accion automatica sobre un alumno.
 */
@Service
public class IaService {
    private final JdbcClient jdbc;
    private final AuditService audit;

    public IaService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ---------------- DTOs ----------------
    public record RiesgoDto(Long alumnoId, Long matriculaId, String alumno, String nivelAcademico, String grado, String seccion, int puntaje,
                            String nivel, List<String> factores, String accionSugerida, Double pctFaltas, Double promedio, BigDecimal deudaVencida) {}
    public record MorosidadDto(Long alumnoId, String alumno, int puntaje, String nivel, BigDecimal deudaVencida, int cuotasVencidas,
                               List<String> factores, String accionSugerida) {}
    public record LeadScoreDto(Long id, String codigo, String apoderado, String alumno, String etapa, String canal, int probabilidad,
                               String nivel, List<String> factores, String siguienteAccion) {}
    public record AlertaDto(Long id, String tipo, Long alumnoId, String alumno, int puntaje, String nivel, List<String> factores,
                            String accionSugerida, String estado, String notaRevision, LocalDateTime generadoEn, LocalDateTime revisadoEn) {}
    record AlertaRow(Long id, String tipo, Long alumnoId, String alumno, int puntaje, String nivel, String factores,
                             String accionSugerida, String estado, String notaRevision, LocalDateTime generadoEn, LocalDateTime revisadoEn) {}

    // ---------------- utilidades ----------------
    private static double d(Object o) { return o == null ? 0 : ((Number) o).doubleValue(); }
    private static long l(Object o) { return o == null ? 0 : ((Number) o).longValue(); }
    private static BigDecimal bd(Object o) { return o == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(o)).setScale(2, RoundingMode.HALF_UP); }
    private static String soles(BigDecimal v) { return String.format(Locale.ROOT, "S/ %.2f", v); }
    private static String nivelRiesgo(int p) { return p >= 50 ? "ALTO" : p >= 25 ? "MEDIO" : "BAJO"; }

    // ---------------- Riesgo de desercion / rendimiento ----------------
    /** Puntaje 0-100 de atencion por alumno matriculado en el anio activo (asistencia, notas, deuda, tendencia). */
    public List<RiesgoDto> riesgo(long e, Long alumnoId, String nivelFiltro) {
        List<Map<String, Object>> base = jdbc.sql("SELECT m.id AS matricula_id, a.id AS alumno_id, CONCAT_WS(' ', a.apellido_paterno, a.apellido_materno, a.nombres) AS alumno, "
                        + "n.nombre AS nivel, g.nombre AS grado, s.nombre AS seccion FROM matricula m JOIN alumno a ON a.id = m.alumno_id "
                        + "JOIN anio_escolar an ON an.id = m.anio_escolar_id JOIN seccion s ON s.id = m.seccion_id JOIN grado g ON g.id = s.grado_id "
                        + "JOIN nivel n ON n.id = g.nivel_id WHERE m.empresa_id = :e AND m.estado = 'MATRICULADO' AND an.estado = 'ACTIVO' "
                        + "AND (:al IS NULL OR a.id = :al)").param("e", e).param("al", alumnoId).query().listOfRows();
        Map<Long, long[]> asis = new HashMap<>();
        jdbc.sql("SELECT matricula_id, COUNT(*) AS total, SUM(CASE WHEN estado = 'FALTA' THEN 1 ELSE 0 END) AS faltas FROM asistencia "
                        + "WHERE empresa_id = :e AND fecha >= DATE_SUB(CURDATE(), INTERVAL 60 DAY) GROUP BY matricula_id").param("e", e).query().listOfRows()
                .forEach(f -> asis.put(l(f.get("matricula_id")), new long[]{l(f.get("total")), l(f.get("faltas"))}));
        Map<Long, List<double[]>> notas = new HashMap<>();   // matricula -> [orden, promedio, desaprobados] ordenado por periodo
        jdbc.sql("SELECT n.matricula_id, p.orden, AVG(n.nota) AS prom, SUM(CASE WHEN n.nota < 11 THEN 1 ELSE 0 END) AS desap FROM nota n "
                        + "JOIN periodo p ON p.id = n.periodo_id WHERE n.empresa_id = :e GROUP BY n.matricula_id, p.orden ORDER BY n.matricula_id, p.orden")
                .param("e", e).query().listOfRows()
                .forEach(f -> notas.computeIfAbsent(l(f.get("matricula_id")), k -> new ArrayList<>()).add(new double[]{d(f.get("orden")), d(f.get("prom")), d(f.get("desap"))}));
        Map<Long, double[]> deuda = new HashMap<>();   // alumno -> [monto vencido, dias maximos de atraso]
        jdbc.sql("SELECT alumno_id, SUM(monto - descuento - monto_pagado) AS vencida, MAX(DATEDIFF(CURDATE(), fecha_vencimiento)) AS dias FROM cuota "
                        + "WHERE empresa_id = :e AND estado IN ('PENDIENTE','PARCIAL') AND fecha_vencimiento < CURDATE() AND monto - descuento - monto_pagado > 0 "
                        + "GROUP BY alumno_id").param("e", e).query().listOfRows()
                .forEach(f -> deuda.put(l(f.get("alumno_id")), new double[]{d(f.get("vencida")), d(f.get("dias"))}));

        List<RiesgoDto> out = new ArrayList<>();
        for (Map<String, Object> b : base) {
            long mid = l(b.get("matricula_id")), aid = l(b.get("alumno_id"));
            int pts = 0;
            List<String> f = new ArrayList<>();
            boolean porAsistencia = false, porNotas = false, porDeuda = false;
            Double pct = null, prom = null;
            long[] as = asis.get(mid);
            if (as != null && as[0] >= 5) {
                pct = as[1] * 100.0 / as[0];
                int p = pct >= 20 ? 30 : pct >= 10 ? 18 : pct >= 5 ? 8 : 0;
                if (p > 0) { pts += p; porAsistencia = true;
                    f.add(String.format(Locale.ROOT, "Inasistencias: %.0f%% (%d faltas en %d registros de los ultimos 60 dias) +%d", pct, as[1], as[0], p)); }
            }
            List<double[]> ns = notas.get(mid);
            if (ns != null && !ns.isEmpty()) {
                double[] ult = ns.get(ns.size() - 1);
                prom = ult[1];
                int p = ult[1] < 11 ? 25 : ult[1] < 13 ? 12 : 0;
                int q = ult[2] >= 3 ? 10 : ult[2] >= 1 ? 5 : 0;
                int rend = Math.min(35, p + q);
                if (rend > 0) { pts += rend; porNotas = true;
                    f.add(String.format(Locale.ROOT, "Rendimiento: promedio %.1f en el ultimo periodo y %d curso(s) desaprobado(s) +%d", ult[1], (long) ult[2], rend)); }
                if (ns.size() >= 2 && ns.get(ns.size() - 2)[1] - ult[1] >= 2) {
                    pts += 10; porNotas = true;
                    f.add(String.format(Locale.ROOT, "Tendencia: el promedio bajo de %.1f a %.1f entre periodos +10", ns.get(ns.size() - 2)[1], ult[1]));
                }
            }
            BigDecimal vencida = BigDecimal.ZERO;
            double[] dd = deuda.get(aid);
            if (dd != null) {
                vencida = bd(dd[0]);
                int p = dd[1] > 60 ? 25 : dd[1] > 30 ? 15 : 8;
                pts += p; porDeuda = true;
                f.add(String.format(Locale.ROOT, "Deuda vencida de %s con hasta %d dias de atraso +%d", soles(vencida), (long) dd[1], p));
            }
            pts = Math.min(100, pts);
            String nivel = nivelRiesgo(pts);
            List<String> acc = new ArrayList<>();
            if (!"BAJO".equals(nivel)) {
                if (porNotas) acc.add("Conversar con el tutor y la familia y evaluar apoyo academico");
                if (porAsistencia) acc.add("Citar al apoderado para conocer el motivo de las inasistencias");
                if (porDeuda) acc.add("Coordinar con tesoreria un acuerdo de pago");
            }
            if (nivelFiltro != null && !nivelFiltro.isBlank() && !nivelFiltro.equalsIgnoreCase(nivel)) continue;
            out.add(new RiesgoDto(aid, mid, (String) b.get("alumno"), (String) b.get("nivel"), (String) b.get("grado"), (String) b.get("seccion"), pts, nivel, f,
                    acc.isEmpty() ? null : String.join("; ", acc), pct, prom, vencida));
        }
        out.sort(Comparator.comparingInt(RiesgoDto::puntaje).reversed().thenComparing(RiesgoDto::alumno));
        return out;
    }

    // ---------------- Morosidad prevista ----------------
    /** Probabilidad de atraso: deuda vencida actual + historial de pagos tardios + cuotas por vencer. */
    public List<MorosidadDto> morosidad(long e, String nivelFiltro) {
        Map<Long, String> nombres = new HashMap<>();
        jdbc.sql("SELECT id, CONCAT_WS(' ', apellido_paterno, apellido_materno, nombres) AS nombre FROM alumno WHERE empresa_id = :e AND estado = 'ACTIVO'")
                .param("e", e).query().listOfRows().forEach(f -> nombres.put(l(f.get("id")), (String) f.get("nombre")));
        Map<Long, double[]> hist = new HashMap<>();   // alumno -> [pagadas, tardes, media de dias de retraso]
        jdbc.sql("SELECT t.alumno_id, COUNT(*) AS pagadas, SUM(CASE WHEN t.pf > t.venc THEN 1 ELSE 0 END) AS tardes, "
                        + "AVG(CASE WHEN t.pf > t.venc THEN DATEDIFF(t.pf, t.venc) END) AS media FROM "
                        + "(SELECT q.id, q.alumno_id, q.fecha_vencimiento AS venc, DATE(MAX(p.fecha)) AS pf FROM cuota q "
                        + "JOIN pago_detalle d ON d.cuota_id = q.id JOIN pago p ON p.id = d.pago_id AND p.estado = 'ACTIVO' "
                        + "WHERE q.empresa_id = :e AND q.estado = 'PAGADA' GROUP BY q.id, q.alumno_id, q.fecha_vencimiento) t GROUP BY t.alumno_id")
                .param("e", e).query().listOfRows()
                .forEach(f -> hist.put(l(f.get("alumno_id")), new double[]{d(f.get("pagadas")), d(f.get("tardes")), d(f.get("media"))}));
        Map<Long, double[]> venc = new HashMap<>();   // alumno -> [cuotas vencidas, monto, dias maximos]
        jdbc.sql("SELECT alumno_id, COUNT(*) AS n, SUM(monto - descuento - monto_pagado) AS monto, MAX(DATEDIFF(CURDATE(), fecha_vencimiento)) AS dias FROM cuota "
                        + "WHERE empresa_id = :e AND estado IN ('PENDIENTE','PARCIAL') AND fecha_vencimiento < CURDATE() AND monto - descuento - monto_pagado > 0 GROUP BY alumno_id")
                .param("e", e).query().listOfRows()
                .forEach(f -> venc.put(l(f.get("alumno_id")), new double[]{d(f.get("n")), d(f.get("monto")), d(f.get("dias"))}));
        Map<Long, Long> prox = new HashMap<>();
        jdbc.sql("SELECT alumno_id, COUNT(*) AS n FROM cuota WHERE empresa_id = :e AND estado IN ('PENDIENTE','PARCIAL') "
                        + "AND fecha_vencimiento BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 15 DAY) GROUP BY alumno_id")
                .param("e", e).query().listOfRows().forEach(f -> prox.put(l(f.get("alumno_id")), l(f.get("n"))));
        Set<Long> ids = new HashSet<>(venc.keySet());
        ids.addAll(hist.keySet());
        ids.addAll(prox.keySet());
        List<MorosidadDto> out = new ArrayList<>();
        for (Long id : ids) {
            String nombre = nombres.get(id);
            if (nombre == null) continue;
            int pts = 0;
            List<String> f = new ArrayList<>();
            double[] v = venc.get(id), h = hist.get(id);
            BigDecimal monto = BigDecimal.ZERO;
            int nVenc = 0;
            if (v != null) {
                monto = bd(v[1]); nVenc = (int) v[0];
                int p = v[2] > 60 ? 40 : v[2] > 30 ? 30 : 20;
                pts += p;
                f.add(String.format(Locale.ROOT, "%d cuota(s) vencida(s) por %s, atraso maximo de %d dias +%d", nVenc, soles(monto), (long) v[2], p));
            }
            double pctTarde = 0;
            if (h != null && h[0] >= 2) {
                pctTarde = h[1] * 100.0 / h[0];
                int p = pctTarde >= 50 ? 25 : pctTarde >= 25 ? 12 : 0;
                if (p > 0) { pts += p; f.add(String.format(Locale.ROOT, "Historial: %.0f%% de las cuotas pagadas se pago tarde (%d de %d) +%d", pctTarde, (long) h[1], (long) h[0], p)); }
                int q = h[2] >= 15 ? 15 : h[2] >= 5 ? 8 : 0;
                if (q > 0) { pts += q; f.add(String.format(Locale.ROOT, "Retraso medio de %.0f dias cuando paga tarde +%d", h[2], q)); }
            }
            Long np = prox.get(id);
            if (np != null && np > 0 && pctTarde >= 25) {
                pts += 10;
                f.add(String.format(Locale.ROOT, "Tiene %d cuota(s) por vencer en 15 dias y suele pagar tarde +10", np));
            }
            pts = Math.min(100, pts);
            String nivel = nivelRiesgo(pts);
            if ("BAJO".equals(nivel) && v == null) continue;
            if (nivelFiltro != null && !nivelFiltro.isBlank() && !nivelFiltro.equalsIgnoreCase(nivel)) continue;
            String acc = null;
            if ("ALTO".equals(nivel)) acc = "Contactar al apoderado responsable por llamada y proponer un acuerdo de pago";
            else if ("MEDIO".equals(nivel)) acc = v != null ? "Enviar recordatorio de la deuda vencida (correo o WhatsApp)" : "Enviar un recordatorio preventivo unos dias antes del vencimiento";
            out.add(new MorosidadDto(id, nombre, pts, nivel, monto, nVenc, f, acc));
        }
        out.sort(Comparator.comparingInt(MorosidadDto::puntaje).reversed().thenComparing(MorosidadDto::alumno));
        return out;
    }

    // ---------------- Scoring de admision (leads) ----------------
    /** Probabilidad estimada de matricula para cada prospecto abierto, con su explicacion y la siguiente accion sugerida. */
    public Map<String, Object> leads(long e) {
        List<Map<String, Object>> rows = jdbc.sql("SELECT l.id, l.codigo, CONCAT_WS(' ', l.apoderado_nombres, l.apoderado_apellidos) AS apoderado, "
                        + "CONCAT_WS(' ', l.alumno_nombres, l.alumno_apellidos) AS alumno, l.etapa, l.canal, DATEDIFF(CURDATE(), l.creado_en) AS dias, "
                        + "(SELECT COUNT(*) FROM lead_interaccion i WHERE i.lead_id = l.id) AS interacciones, "
                        + "(SELECT DATEDIFF(CURDATE(), MAX(i.fecha)) FROM lead_interaccion i WHERE i.lead_id = l.id) AS dias_ult, "
                        + "(SELECT COUNT(*) FROM lead_tarea t WHERE t.lead_id = l.id AND t.hecha = 0 AND t.vence < CURDATE()) AS tareas_vencidas "
                        + "FROM crm_lead l WHERE l.empresa_id = :e AND l.estado = 'ABIERTO'").param("e", e).query().listOfRows();
        Map<String, Integer> puntosEtapa = Map.of("NUEVO", 0, "CONTACTADO", 10, "VISITA", 20, "ENTREVISTA", 30, "VACANTE", 40);
        List<LeadScoreDto> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String etapa = (String) r.get("etapa"), canal = (String) r.get("canal");
            long dias = l(r.get("dias")), inter = l(r.get("interacciones")), tv = l(r.get("tareas_vencidas"));
            Long diasUlt = r.get("dias_ult") == null ? null : l(r.get("dias_ult"));
            int p = 20;
            List<String> f = new ArrayList<>();
            f.add("Punto de partida 20");
            int pe = puntosEtapa.getOrDefault(etapa, 0);
            if (pe > 0) { p += pe; f.add("Etapa " + etapa + " +" + pe); }
            if (inter >= 3) { p += 10; f.add(inter + " interacciones registradas +10"); } else if (inter >= 1) { p += 5; f.add(inter + " interaccion(es) registrada(s) +5"); }
            if (diasUlt == null) { if (dias > 7) { p -= 10; f.add("Sin ningun contacto registrado tras " + dias + " dias -10"); } }
            else if (diasUlt <= 7) { p += 10; f.add("Contacto reciente (hace " + diasUlt + " dias) +10"); }
            else if (diasUlt > 30) { p -= 15; f.add("Ultimo contacto hace " + diasUlt + " dias -15"); }
            if ("REFERIDO".equals(canal)) { p += 10; f.add("Llego por referido +10"); } else if ("VISITA_DIRECTA".equals(canal)) { p += 5; f.add("Llego por visita directa +5"); }
            if (tv > 0) { p -= 5; f.add(tv + " tarea(s) de seguimiento vencida(s) -5"); }
            if (dias > 90) { p -= 10; f.add("Abierto hace mas de 90 dias -10"); }
            p = Math.max(5, Math.min(95, p));
            String accion;
            if (diasUlt == null) accion = "Hacer el primer contacto hoy";
            else if (diasUlt > 14) accion = "Retomar el contacto con una llamada o WhatsApp";
            else accion = switch (etapa) {
                case "VISITA" -> "Agendar la entrevista con direccion";
                case "ENTREVISTA" -> "Ofrecer la vacante y detallar costos";
                case "VACANTE" -> "Cerrar la matricula: solicitar documentos y pago";
                default -> "Programar una visita al colegio";
            };
            out.add(new LeadScoreDto(l(r.get("id")), (String) r.get("codigo"), (String) r.get("apoderado"), (String) r.get("alumno"), etapa, canal, p,
                    p >= 60 ? "ALTA" : p >= 35 ? "MEDIA" : "BAJA", f, accion));
        }
        out.sort(Comparator.comparingInt(LeadScoreDto::probabilidad).reversed());
        Map<String, Object> hist = jdbc.sql("SELECT SUM(CASE WHEN estado = 'GANADO' THEN 1 ELSE 0 END) AS g, SUM(CASE WHEN estado = 'PERDIDO' THEN 1 ELSE 0 END) AS p "
                + "FROM crm_lead WHERE empresa_id = :e").param("e", e).query().singleRow();
        long g = l(hist.get("g")), pe = l(hist.get("p"));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("tasaHistorica", g + pe == 0 ? null : Math.round(g * 1000.0 / (g + pe)) / 10.0);
        r.put("cerrados", g + pe);
        r.put("leads", out);
        return r;
    }

    // ---------------- Alertas con revision humana ----------------
    /** Genera o actualiza alertas pendientes de riesgo y morosidad (nivel MEDIO o ALTO). No repite alertas ya revisadas en los ultimos 30 dias. */
    @Transactional
    public Map<String, Object> generarAlertas(long e) {
        int creadas = 0, actualizadas = 0, omitidas = 0;
        List<Object[]> candidatas = new ArrayList<>();   // tipo, alumno, puntaje, nivel, factores, accion
        for (RiesgoDto r : riesgo(e, null, null)) if (!"BAJO".equals(r.nivel())) candidatas.add(new Object[]{"RIESGO", r.alumnoId(), r.puntaje(), r.nivel(), r.factores(), r.accionSugerida()});
        for (MorosidadDto m : morosidad(e, null)) if (!"BAJO".equals(m.nivel())) candidatas.add(new Object[]{"MOROSIDAD", m.alumnoId(), m.puntaje(), m.nivel(), m.factores(), m.accionSugerida()});
        for (Object[] c : candidatas) {
            @SuppressWarnings("unchecked") List<String> fl = (List<String>) c[4];
            String factores = String.join("\n", fl);
            if (factores.length() > 1000) factores = factores.substring(0, 997) + "...";
            List<Long> ex = jdbc.sql("SELECT id FROM ia_alerta WHERE empresa_id = :e AND tipo = :t AND alumno_id = :a AND estado = 'PENDIENTE'")
                    .param("e", e).param("t", c[0]).param("a", c[1]).query(Long.class).list();
            if (!ex.isEmpty()) {
                jdbc.sql("UPDATE ia_alerta SET puntaje = :p, nivel = :n, factores = :f, accion_sugerida = :s, actualizado_en = CURRENT_TIMESTAMP(3) WHERE id = :id")
                        .param("p", c[2]).param("n", c[3]).param("f", factores).param("s", c[5]).param("id", ex.get(0)).update();
                actualizadas++;
                continue;
            }
            Integer recientes = jdbc.sql("SELECT COUNT(*) FROM ia_alerta WHERE empresa_id = :e AND tipo = :t AND alumno_id = :a AND estado <> 'PENDIENTE' "
                            + "AND revisado_en >= DATE_SUB(NOW(), INTERVAL 30 DAY)").param("e", e).param("t", c[0]).param("a", c[1]).query(Integer.class).single();
            if (recientes != null && recientes > 0) { omitidas++; continue; }
            jdbc.sql("INSERT INTO ia_alerta (empresa_id, tipo, alumno_id, puntaje, nivel, factores, accion_sugerida) VALUES (:e, :t, :a, :p, :n, :f, :s)")
                    .param("e", e).param("t", c[0]).param("a", c[1]).param("p", c[2]).param("n", c[3]).param("f", factores).param("s", c[5]).update();
            creadas++;
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("creadas", creadas);
        r.put("actualizadas", actualizadas);
        r.put("omitidas", omitidas);
        audit.registrar(e, "GENERAR", "ia_alerta", null, r);
        return r;
    }

    public List<AlertaDto> alertas(long e, String estado, String tipo) {
        return jdbc.sql("SELECT x.id, x.tipo, x.alumno_id, CONCAT_WS(' ', a.apellido_paterno, a.apellido_materno, a.nombres) AS alumno, x.puntaje, x.nivel, x.factores, "
                        + "x.accion_sugerida, x.estado, x.nota_revision, x.generado_en, x.revisado_en FROM ia_alerta x JOIN alumno a ON a.id = x.alumno_id "
                        + "WHERE x.empresa_id = :e AND (:s IS NULL OR x.estado = :s) AND (:t IS NULL OR x.tipo = :t) ORDER BY x.puntaje DESC, x.id DESC LIMIT 500")
                .param("e", e).param("s", vacio(estado)).param("t", vacio(tipo)).query(AlertaRow.class).list().stream()
                .map(r -> new AlertaDto(r.id(), r.tipo(), r.alumnoId(), r.alumno(), r.puntaje(), r.nivel(), List.of(r.factores().split("\n")),
                        r.accionSugerida(), r.estado(), r.notaRevision(), r.generadoEn(), r.revisadoEn())).toList();
    }

    @Transactional
    public void revisar(long e, long id, String estado, String nota) {
        if (!"REVISADA".equals(estado) && !"DESCARTADA".equals(estado)) throw ApiException.badRequest("Estado invalido: REVISADA o DESCARTADA");
        int n = jdbc.sql("UPDATE ia_alerta SET estado = :s, nota_revision = :n, revisado_por = :u, revisado_en = CURRENT_TIMESTAMP(3) "
                        + "WHERE id = :id AND empresa_id = :e AND estado = 'PENDIENTE'")
                .param("s", estado).param("n", vacio(nota)).param("u", Tenant.user().id()).param("id", id).param("e", e).update();
        if (n == 0) {
            Integer existe = jdbc.sql("SELECT COUNT(*) FROM ia_alerta WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).query(Integer.class).single();
            if (existe == null || existe == 0) throw ApiException.notFound("Alerta no encontrada");
            throw ApiException.conflict("La alerta ya fue revisada");
        }
        audit.registrar(e, "REVISAR", "ia_alerta", id, Map.of("estado", estado));
    }

    // ---------------- Resumen automatico ----------------
    /** Borrador de informe de seguimiento del alumno, generado con plantillas a partir de sus datos. Requiere revision del tutor. */
    public Map<String, Object> resumenAlumno(long e, long alumnoId) {
        List<Map<String, Object>> al = jdbc.sql("SELECT CONCAT_WS(' ', apellido_paterno, apellido_materno, nombres) AS nombre FROM alumno WHERE id = :id AND empresa_id = :e")
                .param("id", alumnoId).param("e", e).query().listOfRows();
        if (al.isEmpty()) throw ApiException.notFound("Alumno no encontrado");
        List<RiesgoDto> rs = riesgo(e, alumnoId, null);
        StringBuilder t = new StringBuilder();
        t.append("INFORME DE SEGUIMIENTO (borrador automatico)\n");
        t.append("Alumno: ").append(al.get(0).get("nombre"));
        if (rs.isEmpty()) {
            t.append("\nNo tiene matricula vigente en el anio escolar activo; no hay datos suficientes para el informe.");
        } else {
            RiesgoDto r = rs.get(0);
            t.append(" - ").append(r.nivelAcademico()).append(" ").append(r.grado()).append(" \"").append(r.seccion()).append("\"\n");
            t.append(r.pctFaltas() == null ? "Asistencia: aun no hay registros suficientes en los ultimos 60 dias.\n"
                    : String.format(Locale.ROOT, "Asistencia: %.0f%% de inasistencias en los ultimos 60 dias.\n", r.pctFaltas()));
            t.append(r.promedio() == null ? "Rendimiento: aun no hay notas registradas.\n"
                    : String.format(Locale.ROOT, "Rendimiento: promedio %.1f en el ultimo periodo evaluado.\n", r.promedio()));
            t.append(r.deudaVencida().signum() > 0 ? "Pagos: tiene una deuda vencida de " + soles(r.deudaVencida()) + ".\n" : "Pagos: sin deuda vencida.\n");
            t.append("Nivel de atencion sugerido: ").append(r.nivel()).append(" (").append(r.puntaje()).append(" de 100).\n");
            if (!r.factores().isEmpty()) { t.append("Factores considerados:\n"); r.factores().forEach(x -> t.append(" - ").append(x).append("\n")); }
            if (r.accionSugerida() != null) t.append("Acciones sugeridas: ").append(r.accionSugerida()).append(".\n");
        }
        t.append("\nNota: texto generado automaticamente con reglas transparentes. No es un diagnostico ni una decision; debe ser revisado por el tutor o la direccion antes de usarse.");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("alumnoId", alumnoId);
        out.put("texto", t.toString());
        out.put("riesgo", rs.isEmpty() ? null : rs.get(0));
        audit.registrar(e, "RESUMEN", "alumno", alumnoId, null);
        return out;
    }

    // ---------------- Gobernanza ----------------
    public Map<String, Object> gobernanza() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enfoque", "Modelos de puntaje transparentes (reglas y pesos visibles). No son modelos de aprendizaje automatico: no hay entrenamiento con datos de menores.");
        m.put("principios", List.of(
                "Explicabilidad: cada puntaje lista los factores y los puntos que aporta cada uno.",
                "Supervision humana: las alertas solo informan; una persona debe revisarlas o descartarlas.",
                "Sin decisiones automaticas: el sistema nunca matricula, retira, sanciona ni cobra por si solo.",
                "Aislamiento: cada colegio solo accede a sus propios datos y el asistente solo ve los alumnos vinculados al usuario.",
                "Privacidad: no se guarda el texto de las preguntas al asistente, solo la intencion detectada."));
        m.put("riesgoAcademico", Map.of("maximo", 100, "niveles", "ALTO >= 50, MEDIO >= 25",
                "factores", List.of("Inasistencias (60 dias): >=20% 30 pts, >=10% 18, >=5% 8 (minimo 5 registros)",
                        "Rendimiento (ultimo periodo): promedio <11 25 pts, <13 12; cursos desaprobados >=3 10 pts, >=1 5 (tope 35)",
                        "Tendencia: caida de 2 o mas puntos entre periodos 10 pts",
                        "Deuda vencida: >60 dias 25 pts, >30 dias 15, otra 8")));
        m.put("morosidad", Map.of("maximo", 100, "niveles", "ALTO >= 50, MEDIO >= 25",
                "factores", List.of("Deuda vencida: >60 dias 40 pts, >30 dias 30, otra 20",
                        "Historial: >=50% de cuotas pagadas tarde 25 pts, >=25% 12 (minimo 2 cuotas pagadas)",
                        "Retraso medio al pagar tarde: >=15 dias 15 pts, >=5 dias 8",
                        "Cuotas por vencer en 15 dias con historial de pagos tardios 10 pts")));
        m.put("admision", Map.of("rango", "5% a 95%", "niveles", "ALTA >= 60, MEDIA >= 35",
                "factores", List.of("Base 20; etapa del embudo: contactado 10, visita 20, entrevista 30, vacante 40",
                        "Interacciones registradas y recencia del ultimo contacto", "Canal (referido +10, visita directa +5)",
                        "Penalizaciones: sin contacto, contacto antiguo, tareas vencidas, mas de 90 dias abierto")));
        m.put("limitaciones", List.of("Los pesos son una primera propuesta y deben validarse con el equipo pedagogico y la direccion.",
                "Con pocos datos (pocos registros de asistencia o notas) el puntaje puede ser poco representativo.",
                "El asistente virtual usa reglas por palabras clave; aun no usa un modelo de lenguaje."));
        return m;
    }

    private static String vacio(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    static String normalizar(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    static LocalDate hoy() { return LocalDate.now(); }
}
