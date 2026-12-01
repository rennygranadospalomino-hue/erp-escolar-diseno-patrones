package com.premium.erp.ia;

import com.premium.erp.academico.HorarioService;
import com.premium.erp.comunicaciones.ComunicacionesService;
import com.premium.erp.comunicaciones.PortalService;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Asistente virtual basado en reglas (palabras clave). Solo responde con datos a los que el usuario ya tiene acceso:
 * las familias ven unicamente a los alumnos vinculados a su usuario; el personal, segun sus permisos.
 */
@Service
public class AsistenteService {
    private static final String AVISO = "Respuesta automatica basada en los datos del sistema. Para casos particulares, comunicate con el colegio.";
    private final PortalService portal;
    private final ComunicacionesService comunicaciones;
    private final IaService ia;
    private final JdbcClient jdbc;
    private final AuditService audit;

    public AsistenteService(PortalService portal, ComunicacionesService comunicaciones, IaService ia, JdbcClient jdbc, AuditService audit) {
        this.portal = portal;
        this.comunicaciones = comunicaciones;
        this.ia = ia;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    private static boolean tiene(String t, String... claves) {
        for (String c : claves) if (t.contains(c)) return true;
        return false;
    }

    private static String soles(Object v) { return String.format(Locale.ROOT, "S/ %.2f", new BigDecimal(String.valueOf(v))); }

    public Map<String, Object> responder(long e, String pregunta) {
        String t = IaService.normalizar(pregunta);
        String intencion;
        String respuesta;
        boolean familia = Tenant.tienePermiso("portal.read");
        if (tiene(t, "morosid", "morosos", "deudores")) {
            intencion = "MOROSIDAD";
            respuesta = Tenant.tienePermiso("ia.read") ? morosidad(e) : sinAcceso();
        } else if (tiene(t, "riesgo", "desercion")) {
            intencion = "RIESGO";
            respuesta = Tenant.tienePermiso("ia.manage") ? riesgo(e) : sinAcceso();
        } else if (tiene(t, "prospecto", "admision", "leads")) {
            intencion = "ADMISION";
            respuesta = Tenant.tienePermiso("ia.read") ? admision(e) : sinAcceso();
        } else if (tiene(t, "matriculados", "cuantos alumnos")) {
            intencion = "MATRICULADOS";
            respuesta = Tenant.tienePermiso("alumnos.read") ? matriculados(e) : sinAcceso();
        } else if (tiene(t, "deuda", "pension", "pagar", "pago", "debo", "cuota", "vencid")) {
            intencion = "DEUDA";
            respuesta = familia ? porHijo(e, this::deuda) : sinAcceso();
        } else if (tiene(t, "nota", "calificacion", "promedio", "libreta")) {
            intencion = "NOTAS";
            respuesta = familia ? porHijo(e, this::notas) : sinAcceso();
        } else if (tiene(t, "asistencia", "falta", "tardanza", "inasistencia")) {
            intencion = "ASISTENCIA";
            respuesta = familia ? porHijo(e, this::asistencia) : sinAcceso();
        } else if (tiene(t, "horario", "clases", "hoy")) {
            intencion = "HORARIO";
            respuesta = familia ? porHijo(e, this::horario) : sinAcceso();
        } else if (tiene(t, "comunicado", "aviso", "anuncio")) {
            intencion = "COMUNICADOS";
            respuesta = comunicados(e);
        } else {
            intencion = "AYUDA";
            respuesta = ayuda(familia);
        }
        audit.registrar(e, "CONSULTA", "ia_asistente", null, Map.of("intencion", intencion));   // no se guarda el texto de la pregunta
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("intencion", intencion);
        r.put("respuesta", respuesta);
        r.put("aviso", AVISO);
        return r;
    }

    private String ayuda(boolean familia) {
        return familia
                ? "Puedo ayudarte con: deudas y pagos, notas, asistencia, horario del dia y comunicados. Por ejemplo: \"cuanto debo\", \"como van las notas\" o \"que clases hay hoy\"."
                : "Puedo darte un resumen de: morosidad, alumnos en riesgo, prospectos de admision, alumnos matriculados y comunicados, segun tus permisos. Por ejemplo: \"resumen de morosidad\".";
    }

    private String sinAcceso() {
        return "Esa consulta no esta disponible para tu perfil. " + ayuda(Tenant.tienePermiso("portal.read"));
    }

    @FunctionalInterface
    private interface ConsultaHijo { String de(long e, PortalService.HijoDto h); }

    private String porHijo(long e, ConsultaHijo c) {
        List<PortalService.HijoDto> hijos = portal.hijos(e);
        if (hijos.isEmpty()) return "Tu usuario aun no esta vinculado a ningun alumno. Pide al colegio que te de acceso.";
        List<String> partes = new ArrayList<>();
        for (PortalService.HijoDto h : hijos) partes.add(c.de(e, h));
        return String.join("\n", partes);
    }

    @SuppressWarnings("unchecked")
    private String deuda(long e, PortalService.HijoDto h) {
        Map<String, Object> d = portal.deudas(e, h.alumnoId());
        BigDecimal total = (BigDecimal) d.get("totalPendiente"), vencido = (BigDecimal) d.get("totalVencido");
        List<PortalService.DeudaDto> cuotas = (List<PortalService.DeudaDto>) d.get("cuotas");
        if (cuotas.isEmpty()) return h.alumno() + ": no tiene deudas pendientes.";
        PortalService.DeudaDto prox = cuotas.stream().filter(x -> !x.vencida()).min(Comparator.comparing(PortalService.DeudaDto::fechaVencimiento)).orElse(null);
        return h.alumno() + ": saldo pendiente " + soles(total) + (vencido.signum() > 0 ? ", de los cuales " + soles(vencido) + " estan vencidos" : "")
                + (prox != null ? ". Proxima cuota: " + prox.descripcion() + " (" + soles(prox.saldo()) + ") vence el " + prox.fechaVencimiento() : "")
                + ". Los pagos se realizan en la caja del colegio.";
    }

    private String notas(long e, PortalService.HijoDto h) {
        List<PortalService.NotaDto> ns = portal.notas(e, h.alumnoId());
        if (ns.isEmpty()) return h.alumno() + ": aun no tiene notas registradas.";
        int anio = ns.get(0).anio();
        int orden = ns.stream().filter(n -> n.anio() == anio).mapToInt(PortalService.NotaDto::orden).max().orElse(0);
        List<PortalService.NotaDto> ult = ns.stream().filter(n -> n.anio() == anio && n.orden() == orden).toList();
        double prom = ult.stream().mapToDouble(n -> n.nota().doubleValue()).average().orElse(0);
        StringBuilder sb = new StringBuilder(h.alumno() + " - " + ult.get(0).periodo() + ": promedio " + String.format(Locale.ROOT, "%.1f", prom) + ". ");
        ult.forEach(n -> sb.append(n.curso()).append(" ").append(String.format(Locale.ROOT, "%.1f", n.nota().doubleValue())).append("; "));
        return sb.toString().trim();
    }

    @SuppressWarnings("unchecked")
    private String asistencia(long e, PortalService.HijoDto h) {
        Map<String, Object> a = portal.asistencia(e, h.alumnoId(), null, null);
        Map<String, Integer> r = (Map<String, Integer>) a.get("resumen");
        int total = r.values().stream().mapToInt(Integer::intValue).sum();
        if (total == 0) return h.alumno() + ": no hay registros de asistencia en los ultimos 60 dias.";
        return h.alumno() + " (ultimos 60 dias): " + r.get("ASISTIO") + " asistencias, " + r.get("TARDANZA") + " tardanzas, " + r.get("FALTA") + " faltas y " + r.get("JUSTIFICADO") + " justificadas.";
    }

    private String horario(long e, PortalService.HijoDto h) {
        int dia = LocalDate.now().getDayOfWeek().getValue();
        List<HorarioService.HorarioDto> hs = portal.horario(e, h.alumnoId()).stream().filter(x -> x.diaSemana() == dia).toList();
        if (hs.isEmpty()) return h.alumno() + ": hoy no tiene clases registradas en el horario.";
        StringBuilder sb = new StringBuilder(h.alumno() + " hoy: ");
        hs.forEach(x -> sb.append(x.curso()).append(" ").append(String.valueOf(x.horaInicio()), 0, 5).append("-").append(String.valueOf(x.horaFin()), 0, 5)
                .append(x.aula() != null ? " (aula " + x.aula() + ")" : "").append("; "));
        return sb.toString().trim();
    }

    private String comunicados(long e) {
        List<ComunicacionesService.ComunicadoDto> l = comunicaciones.comunicados(e, "PUBLICADO");
        long nuevos = l.stream().filter(c -> !c.leido()).count();
        if (l.isEmpty()) return "No hay comunicados publicados.";
        StringBuilder sb = new StringBuilder("Tienes " + nuevos + " comunicado(s) sin leer. Ultimos: ");
        l.stream().limit(3).forEach(c -> sb.append("\"").append(c.titulo()).append("\"; "));
        return sb.toString().trim();
    }

    private String morosidad(long e) {
        List<IaService.MorosidadDto> l = ia.morosidad(e, null);
        long altos = l.stream().filter(x -> "ALTO".equals(x.nivel())).count(), medios = l.stream().filter(x -> "MEDIO".equals(x.nivel())).count();
        BigDecimal total = l.stream().map(IaService.MorosidadDto::deudaVencida).reduce(BigDecimal.ZERO, BigDecimal::add);
        return "Morosidad prevista: " + altos + " alumno(s) en nivel ALTO y " + medios + " en MEDIO. Deuda vencida total: " + soles(total) + ". El detalle esta en la pantalla Analitica IA.";
    }

    private String riesgo(long e) {
        List<IaService.RiesgoDto> l = ia.riesgo(e, null, null);
        long altos = l.stream().filter(x -> "ALTO".equals(x.nivel())).count(), medios = l.stream().filter(x -> "MEDIO".equals(x.nivel())).count();
        return "Atencion academica: " + altos + " alumno(s) en nivel ALTO y " + medios + " en MEDIO, sobre " + l.size() + " matriculados. Son alertas para revision humana, no diagnosticos.";
    }

    @SuppressWarnings("unchecked")
    private String admision(long e) {
        Map<String, Object> m = ia.leads(e);
        List<IaService.LeadScoreDto> l = (List<IaService.LeadScoreDto>) m.get("leads");
        long altos = l.stream().filter(x -> "ALTA".equals(x.nivel())).count();
        return "Hay " + l.size() + " prospecto(s) abierto(s), " + altos + " con probabilidad ALTA de matricula." + (m.get("tasaHistorica") != null ? " Tasa historica de conversion: " + m.get("tasaHistorica") + "%." : "");
    }

    private String matriculados(long e) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM matricula m JOIN anio_escolar an ON an.id = m.anio_escolar_id WHERE m.empresa_id = :e AND m.estado = 'MATRICULADO' AND an.estado = 'ACTIVO'")
                .param("e", e).query(Integer.class).single();
        return "Hay " + n + " alumno(s) matriculado(s) en el anio escolar activo.";
    }
}
