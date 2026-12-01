package com.premium.erp.saas;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * SaaS: planes, limites, funciones por plan, suscripciones y facturacion recurrente.
 * Un colegio sin suscripcion vigente (suspendida, cancelada o con la prueba vencida) queda bloqueado salvo /suscripcion.
 */
@Service
public class SaasService {
    public static final ZoneId ZONA = ZoneId.of("America/Lima");
    /** Dias de tolerancia despues del vencimiento de una factura antes de suspender el servicio. */
    public static final int GRACIA_DIAS = 7;
    public static final Set<String> FUNCIONES = Set.of("ACADEMICO", "FINANZAS", "ADMISION", "CONTABILIDAD", "RRHH",
            "COMUNICACIONES", "IA", "MARCA_BLANCA", "SUBDOMINIO");
    private static final Set<String> MEDIOS = Set.of("EFECTIVO", "TRANSFERENCIA", "YAPE", "PLIN", "TARJETA", "DEPOSITO");
    private static final Set<String> RESERVADOS = Set.of("www", "api", "app", "admin", "mail", "soporte", "ayuda",
            "portal", "login", "static", "cdn", "demo", "test", "staging");
    private static final Pattern SUBDOMINIO = Pattern.compile("^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$");
    private static final Pattern COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Map<String, String> MODULO_POR_RUTA = Map.ofEntries(
            Map.entry("academico", "ACADEMICO"), Map.entry("asistencia", "ACADEMICO"), Map.entry("notas", "ACADEMICO"),
            Map.entry("matriculas", "ACADEMICO"),
            Map.entry("finanzas", "FINANZAS"), Map.entry("cobranza", "FINANZAS"), Map.entry("bancos", "FINANZAS"), Map.entry("facturacion", "FINANZAS"),
            Map.entry("crm", "ADMISION"),
            Map.entry("contabilidad", "CONTABILIDAD"), Map.entry("compras", "CONTABILIDAD"),
            Map.entry("rrhh", "RRHH"),
            Map.entry("comunicaciones", "COMUNICACIONES"), Map.entry("portal", "COMUNICACIONES"),
            Map.entry("ia", "IA"));
    private static final Set<String> RUTAS_LIBRES = Set.of("auth", "suscripcion", "public", "ping");
    private static final long TTL_MS = 10_000;

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final int diasPrueba;
    private final Map<Long, Cache> cache = new ConcurrentHashMap<>();

    public SaasService(JdbcClient jdbc, AuditService audit, @Value("${erp.saas.dias-prueba:30}") int diasPrueba) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.diasPrueba = diasPrueba;
    }

    // ---------------- tipos ----------------
    public record PlanRow(Long id, String codigo, String nombre, String descripcion, BigDecimal precioMensual,
                          Integer maxAlumnos, Integer maxSedes, Integer maxUsuarios, int orden, boolean activo) {}
    public record PlanDto(Long id, String codigo, String nombre, String descripcion, BigDecimal precioMensual,
                          Integer maxAlumnos, Integer maxSedes, Integer maxUsuarios, int orden, boolean activo,
                          List<String> funciones) {}
    public record SuscRow(Long id, Long empresaId, Long planId, String planCodigo, String planNombre, String estado,
                          String ciclo, BigDecimal precio, LocalDate inicio, LocalDate finPrueba,
                          LocalDate proximoCobro, String motivoSuspension, Integer maxAlumnos, Integer maxSedes,
                          Integer maxUsuarios) {}
    public record CobroRow(Long id, Long empresaId, Long planId, String ciclo, BigDecimal precio, LocalDate proximoCobro) {}
    public record FacturaDto(Long id, Long empresaId, String empresa, LocalDate periodoDesde, LocalDate periodoHasta,
                             BigDecimal monto, String estado, LocalDate vence, LocalDateTime pagadaEn, String medio,
                             String referencia) {}
    public record FacturaRow(Long id, Long empresaId, Long suscripcionId, BigDecimal monto, String estado) {}
    public record ColegioRow(Long empresaId, String ruc, String razonSocial, boolean activo, String planCodigo,
                             String estado, String ciclo, BigDecimal precio, LocalDate finPrueba,
                             LocalDate proximoCobro, String motivoSuspension, int alumnos, int sedes, int usuarios,
                             BigDecimal pendiente) {}
    public record MarcaDto(String subdominio, String colorPrimario, String nombreApp, String logoUrl) {}

    private record Cache(SuscRow s, Set<String> funciones, long ts) {}

    private static LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    private static ApiException pago(String m) {
        return new ApiException(HttpStatus.PAYMENT_REQUIRED, m);
    }

    // ---------------- contexto y control de acceso ----------------
    public void invalidar(long empresaId) {
        cache.remove(empresaId);
    }

    private Cache contexto(long e) {
        Cache c = cache.get(e);
        if (c != null && System.currentTimeMillis() - c.ts() < TTL_MS) return c;
        SuscRow s = suscripcion(e);
        Set<String> f = s == null ? Set.of() : new HashSet<>(jdbc.sql("SELECT funcion FROM plan_funcion WHERE plan_id = :p")
                .param("p", s.planId()).query(String.class).list());
        c = new Cache(s, f, System.currentTimeMillis());
        cache.put(e, c);
        return c;
    }

    private static final String SUSC_SQL =
            "SELECT s.id, s.empresa_id, s.plan_id, p.codigo AS plan_codigo, p.nombre AS plan_nombre, s.estado, s.ciclo, "
          + "s.precio, s.inicio, s.fin_prueba, s.proximo_cobro, s.motivo_suspension, p.max_alumnos, p.max_sedes, "
          + "p.max_usuarios FROM suscripcion s JOIN plan p ON p.id = s.plan_id ";

    public SuscRow suscripcion(long e) {
        return jdbc.sql(SUSC_SQL + "WHERE s.empresa_id = :e").param("e", e).query(SuscRow.class).optional().orElse(null);
    }

    private static boolean bloqueada(SuscRow s, LocalDate hoy) {
        if (s == null) return true;
        if ("SUSPENDIDA".equals(s.estado()) || "CANCELADA".equals(s.estado())) return true;
        return "TRIAL".equals(s.estado()) && s.finPrueba() != null && s.finPrueba().isBefore(hoy);
    }

    private static String motivoBloqueo(SuscRow s) {
        if (s == null) return "El colegio no tiene una suscripcion. Contacte al soporte.";
        return switch (s.estado()) {
            case "CANCELADA" -> "La suscripcion fue cancelada. Contacte al soporte para reactivarla.";
            case "SUSPENDIDA" -> "El servicio esta suspendido" + (s.motivoSuspension() == null ? "" : " (" + s.motivoSuspension() + ")")
                    + ". Regularice su suscripcion o contacte al soporte.";
            default -> "La prueba gratuita termino. Elija un plan para continuar.";
        };
    }

    /** Llamado por el filtro en cada peticion de un usuario de colegio. ruta = path despues de /api/v1/. */
    public void verificarAcceso(long empresaId, String ruta) {
        String seg = ruta.contains("/") ? ruta.substring(0, ruta.indexOf('/')) : ruta;
        if (RUTAS_LIBRES.contains(seg)) return;
        if (ruta.startsWith("empresas/mi-empresa")) return;
        Cache c = contexto(empresaId);
        if (bloqueada(c.s(), hoy())) throw pago(motivoBloqueo(c.s()));
        String modulo = MODULO_POR_RUTA.get(seg);
        if (modulo != null && !c.funciones().contains(modulo)) {
            throw pago("El plan " + c.s().planNombre() + " no incluye el modulo " + modulo + ". Cambie de plan para usarlo.");
        }
    }

    /** Para tareas programadas: el colegio esta al dia y su plan incluye la funcion. */
    public boolean disponible(long empresaId, String funcion) {
        Cache c = contexto(empresaId);
        return !bloqueada(c.s(), hoy()) && c.funciones().contains(funcion);
    }

    public boolean tieneFuncion(long empresaId, String funcion) {
        return contexto(empresaId).funciones().contains(funcion);
    }

    // ---------------- limites ----------------
    private static final String SQL_USUARIOS_STAFF =
            "SELECT COUNT(DISTINCT u.id) FROM usuario u JOIN usuario_rol ur ON ur.usuario_id = u.id "
          + "JOIN rol r ON r.id = ur.rol_id WHERE u.empresa_id = :e AND u.activo = 1 AND r.codigo NOT IN ('APODERADO','ALUMNO')";

    private int contar(String sql, long e) {
        Integer n = jdbc.sql(sql).param("e", e).query(Integer.class).single();
        return n == null ? 0 : n;
    }

    public int usoAlumnos(long e) { return contar("SELECT COUNT(*) FROM alumno WHERE empresa_id = :e AND estado = 'ACTIVO'", e); }
    public int usoSedes(long e) { return contar("SELECT COUNT(*) FROM sucursal WHERE empresa_id = :e AND activo = 1", e); }
    public int usoUsuarios(long e) { return contar(SQL_USUARIOS_STAFF, e); }

    /** recurso: ALUMNOS, SEDES o USUARIOS. Lanza 402 si el plan ya no admite uno mas. */
    public void exigirCupo(long e, String recurso) {
        SuscRow s = contexto(e).s();
        if (s == null) throw pago(motivoBloqueo(null));
        Integer max;
        int uso;
        String nombre;
        switch (recurso) {
            case "ALUMNOS" -> { max = s.maxAlumnos(); nombre = "alumnos activos"; uso = max == null ? 0 : usoAlumnos(e); }
            case "SEDES" -> { max = s.maxSedes(); nombre = "sedes"; uso = max == null ? 0 : usoSedes(e); }
            case "USUARIOS" -> { max = s.maxUsuarios(); nombre = "usuarios del personal"; uso = max == null ? 0 : usoUsuarios(e); }
            default -> throw new IllegalArgumentException(recurso);
        }
        if (max != null && uso >= max) {
            throw pago("El plan " + s.planNombre() + " permite hasta " + max + " " + nombre + " y ya se alcanzo el limite. Cambie de plan para continuar.");
        }
    }

    /** Las cuentas de familias (APODERADO/ALUMNO) no cuentan para el limite de usuarios. */
    public void exigirCupoUsuario(long e, List<String> roles) {
        if (roles != null && !roles.isEmpty() && roles.stream().allMatch(r -> "APODERADO".equals(r) || "ALUMNO".equals(r))) return;
        exigirCupo(e, "USUARIOS");
    }

    // ---------------- planes ----------------
    public List<PlanDto> planes(boolean soloActivos) {
        List<PlanRow> filas = jdbc.sql("SELECT id, codigo, nombre, descripcion, precio_mensual, max_alumnos, max_sedes, max_usuarios, orden, activo "
                + "FROM plan " + (soloActivos ? "WHERE activo = 1 " : "") + "ORDER BY orden").query(PlanRow.class).list();
        Map<Long, List<String>> f = new LinkedHashMap<>();
        jdbc.sql("SELECT plan_id, funcion FROM plan_funcion ORDER BY funcion").query().listOfRows()
                .forEach(r -> f.computeIfAbsent(((Number) r.get("plan_id")).longValue(), k -> new ArrayList<>()).add((String) r.get("funcion")));
        return filas.stream().map(p -> new PlanDto(p.id(), p.codigo(), p.nombre(), p.descripcion(), p.precioMensual(),
                p.maxAlumnos(), p.maxSedes(), p.maxUsuarios(), p.orden(), p.activo(), f.getOrDefault(p.id(), List.of()))).toList();
    }

    private PlanRow plan(String codigo) {
        return jdbc.sql("SELECT id, codigo, nombre, descripcion, precio_mensual, max_alumnos, max_sedes, max_usuarios, orden, activo "
                        + "FROM plan WHERE codigo = :c AND activo = 1").param("c", codigo.trim().toUpperCase())
                .query(PlanRow.class).optional().orElseThrow(() -> ApiException.notFound("Plan no encontrado: " + codigo));
    }

    @Transactional
    public void editarPlan(long id, String nombre, String descripcion, BigDecimal precioMensual, Integer maxAlumnos,
                           Integer maxSedes, Integer maxUsuarios, List<String> funciones) {
        if (precioMensual == null || precioMensual.signum() < 0) throw ApiException.badRequest("Precio invalido");
        for (Integer l : new Integer[]{maxAlumnos, maxSedes, maxUsuarios}) {
            if (l != null && l < 1) throw ApiException.badRequest("Los limites deben ser mayores que cero (o vacios para ilimitado)");
        }
        for (String f : funciones) {
            if (!FUNCIONES.contains(f)) throw ApiException.badRequest("Funcion desconocida: " + f);
        }
        int n = jdbc.sql("UPDATE plan SET nombre = :n, descripcion = :d, precio_mensual = :p, max_alumnos = :a, max_sedes = :s, max_usuarios = :u WHERE id = :id")
                .param("n", nombre.trim()).param("d", descripcion).param("p", precioMensual).param("a", maxAlumnos)
                .param("s", maxSedes).param("u", maxUsuarios).param("id", id).update();
        if (n == 0) throw ApiException.notFound("Plan no encontrado");
        jdbc.sql("DELETE FROM plan_funcion WHERE plan_id = :id").param("id", id).update();
        for (String f : new HashSet<>(funciones)) {
            jdbc.sql("INSERT INTO plan_funcion (plan_id, funcion) VALUES (:id, :f)").param("id", id).param("f", f).update();
        }
        cache.clear();
        audit.registrar(null, "EDITAR", "plan", id, null);
    }

    // ---------------- suscripcion: alta, cambio y estados ----------------
    /** Alta de un colegio nuevo: prueba gratuita en el plan indicado (PRO por defecto). */
    @Transactional
    public void iniciarPrueba(long empresaId, String planCodigo) {
        PlanRow p = plan(planCodigo == null || planCodigo.isBlank() ? "PRO" : planCodigo);
        LocalDate h = hoy();
        jdbc.sql("INSERT INTO suscripcion (empresa_id, plan_id, estado, ciclo, precio, inicio, fin_prueba) "
                        + "VALUES (:e, :p, 'TRIAL', 'MENSUAL', :pr, :i, :f)")
                .param("e", empresaId).param("p", p.id()).param("pr", p.precioMensual()).param("i", h)
                .param("f", h.plusDays(diasPrueba)).update();
        invalidar(empresaId);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("plan", p.codigo());
        det.put("finPrueba", h.plusDays(diasPrueba).toString());
        audit.registrar(empresaId, "SUSCRIPCION_PRUEBA", "suscripcion", empresaId, det);
    }

    @Transactional
    public Map<String, Object> cambiarPlan(long empresaId, String planCodigo, String ciclo) {
        PlanRow p = plan(planCodigo);
        if (!"MENSUAL".equals(ciclo) && !"ANUAL".equals(ciclo)) throw ApiException.badRequest("Ciclo invalido (MENSUAL o ANUAL)");
        SuscRow s = suscripcion(empresaId);
        if (s == null) throw ApiException.notFound("El colegio no tiene suscripcion");
        List<String> exceso = new ArrayList<>();
        int al = usoAlumnos(empresaId), se = usoSedes(empresaId), us = usoUsuarios(empresaId);
        if (p.maxAlumnos() != null && al > p.maxAlumnos()) exceso.add(al + " alumnos (maximo " + p.maxAlumnos() + ")");
        if (p.maxSedes() != null && se > p.maxSedes()) exceso.add(se + " sedes (maximo " + p.maxSedes() + ")");
        if (p.maxUsuarios() != null && us > p.maxUsuarios()) exceso.add(us + " usuarios (maximo " + p.maxUsuarios() + ")");
        if (!exceso.isEmpty()) throw ApiException.conflict("El colegio supera los limites del plan " + p.nombre() + ": " + String.join(", ", exceso));

        BigDecimal precio = "ANUAL".equals(ciclo) ? p.precioMensual().multiply(BigDecimal.TEN) : p.precioMensual();
        precio = precio.setScale(2, RoundingMode.HALF_UP);
        LocalDate h = hoy();
        boolean cobra = precio.signum() > 0;
        boolean reinicia = !"ACTIVA".equals(s.estado()) || s.proximoCobro() == null;
        LocalDate proximo = !cobra ? null : (reinicia ? h : s.proximoCobro());
        jdbc.sql("UPDATE suscripcion SET plan_id = :p, ciclo = :c, precio = :pr, estado = 'ACTIVA', motivo_suspension = NULL, "
                        + "suspendida_en = NULL, proximo_cobro = :pc, modificado_en = NOW(3) WHERE id = :id")
                .param("p", p.id()).param("c", ciclo).param("pr", precio).param("pc", proximo).param("id", s.id()).update();
        int facturas = (cobra && reinicia) ? facturar(h, empresaId) : 0;
        invalidar(empresaId);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("de", s.planCodigo());
        det.put("a", p.codigo());
        det.put("ciclo", ciclo);
        audit.registrar(empresaId, "SUSCRIPCION_PLAN", "suscripcion", s.id(), det);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("plan", p.codigo());
        r.put("estado", "ACTIVA");
        r.put("precio", precio);
        r.put("facturasGeneradas", facturas);
        return r;
    }

    private SuscRow requerida(long e) {
        SuscRow s = suscripcion(e);
        if (s == null) throw ApiException.notFound("El colegio no tiene suscripcion");
        return s;
    }

    private void marcarSuspendida(SuscRow s, String motivo, String accion) {
        jdbc.sql("UPDATE suscripcion SET estado = 'SUSPENDIDA', motivo_suspension = :m, suspendida_en = NOW(3), modificado_en = NOW(3) WHERE id = :id")
                .param("m", motivo).param("id", s.id()).update();
        invalidar(s.empresaId());
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("motivo", motivo);
        audit.registrar(s.empresaId(), accion, "suscripcion", s.id(), det);
    }

    @Transactional
    public void suspender(long e, String motivo) {
        SuscRow s = requerida(e);
        if (!"ACTIVA".equals(s.estado()) && !"TRIAL".equals(s.estado())) throw ApiException.conflict("Solo se puede suspender una suscripcion activa o en prueba");
        marcarSuspendida(s, "MANUAL: " + motivo.trim(), "SUSCRIPCION_SUSPENDER");
    }

    @Transactional
    public void reactivar(long e) {
        SuscRow s = requerida(e);
        if (!"SUSPENDIDA".equals(s.estado())) throw ApiException.conflict("La suscripcion no esta suspendida");
        if (s.proximoCobro() == null && s.precio().signum() > 0) {
            throw ApiException.conflict("El colegio nunca activo un plan de pago: use 'cambiar plan' para activarlo o 'extender prueba'");
        }
        if (vencidasSinPagar(e, hoy()) > 0) {
            throw ApiException.conflict("El colegio tiene facturas vencidas sin pagar: registre el pago o anule la factura primero");
        }
        jdbc.sql("UPDATE suscripcion SET estado = 'ACTIVA', motivo_suspension = NULL, suspendida_en = NULL, modificado_en = NOW(3) WHERE id = :id")
                .param("id", s.id()).update();
        invalidar(e);
        audit.registrar(e, "SUSCRIPCION_REACTIVAR", "suscripcion", s.id(), null);
    }

    @Transactional
    public void cancelar(long e, String motivo) {
        SuscRow s = requerida(e);
        if ("CANCELADA".equals(s.estado())) throw ApiException.conflict("La suscripcion ya esta cancelada");
        jdbc.sql("UPDATE suscripcion SET estado = 'CANCELADA', motivo_suspension = :m, suspendida_en = NOW(3), modificado_en = NOW(3) WHERE id = :id")
                .param("m", "CANCELADA: " + motivo.trim()).param("id", s.id()).update();
        jdbc.sql("UPDATE refresh_token rt JOIN usuario u ON u.id = rt.usuario_id SET rt.revocado = 1 WHERE u.empresa_id = :id")
                .param("id", e).update();
        invalidar(e);
        audit.registrar(e, "SUSCRIPCION_CANCELAR", "suscripcion", s.id(), null);
    }

    @Transactional
    public LocalDate extenderPrueba(long e, int dias) {
        if (dias < 1 || dias > 90) throw ApiException.badRequest("Los dias deben estar entre 1 y 90");
        SuscRow s = requerida(e);
        boolean prueba = "TRIAL".equals(s.estado())
                || ("SUSPENDIDA".equals(s.estado()) && s.proximoCobro() == null && s.motivoSuspension() != null && s.motivoSuspension().startsWith("PRUEBA"));
        if (!prueba) throw ApiException.conflict("Solo se puede extender la prueba gratuita de un colegio que aun no activo un plan");
        LocalDate base = s.finPrueba() != null && s.finPrueba().isAfter(hoy()) ? s.finPrueba() : hoy();
        LocalDate nuevo = base.plusDays(dias);
        jdbc.sql("UPDATE suscripcion SET estado = 'TRIAL', fin_prueba = :f, motivo_suspension = NULL, suspendida_en = NULL, modificado_en = NOW(3) WHERE id = :id")
                .param("f", nuevo).param("id", s.id()).update();
        invalidar(e);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("finPrueba", nuevo.toString());
        audit.registrar(e, "SUSCRIPCION_EXTENDER_PRUEBA", "suscripcion", s.id(), det);
        return nuevo;
    }

    // ---------------- facturacion recurrente ----------------
    private int vencidasSinPagar(long e, LocalDate hoy) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM suscripcion_factura WHERE empresa_id = :e AND estado = 'PENDIENTE' "
                        + "AND vence < DATE_SUB(:h, INTERVAL " + GRACIA_DIAS + " DAY)").param("e", e).param("h", hoy)
                .query(Integer.class).single();
        return n == null ? 0 : n;
    }

    /** Genera las facturas de los periodos cuyo cobro ya llego (todas las suscripciones, o solo una empresa). */
    int facturar(LocalDate hoy, Long soloEmpresa) {
        String sql = "SELECT id, empresa_id, plan_id, ciclo, precio, proximo_cobro FROM suscripcion "
                + "WHERE estado = 'ACTIVA' AND proximo_cobro IS NOT NULL AND proximo_cobro <= :h"
                + (soloEmpresa == null ? "" : " AND empresa_id = :e");
        JdbcClient.StatementSpec q = jdbc.sql(sql).param("h", hoy);
        if (soloEmpresa != null) q = q.param("e", soloEmpresa);
        int total = 0;
        for (CobroRow r : q.query(CobroRow.class).list()) {
            LocalDate desde = r.proximoCobro();
            for (int i = 0; i < 24 && !desde.isAfter(hoy); i++) {
                LocalDate hasta = ("ANUAL".equals(r.ciclo()) ? desde.plusYears(1) : desde.plusMonths(1)).minusDays(1);
                total += jdbc.sql("INSERT IGNORE INTO suscripcion_factura (empresa_id, suscripcion_id, plan_id, periodo_desde, periodo_hasta, monto, vence) "
                                + "VALUES (:e, :s, :p, :d, :h, :m, :v)")
                        .param("e", r.empresaId()).param("s", r.id()).param("p", r.planId()).param("d", desde)
                        .param("h", hasta).param("m", r.precio()).param("v", desde).update();
                desde = hasta.plusDays(1);
            }
            jdbc.sql("UPDATE suscripcion SET proximo_cobro = :d, modificado_en = NOW(3) WHERE id = :id")
                    .param("d", desde).param("id", r.id()).update();
        }
        return total;
    }

    /** Tarea diaria: genera cobros, suspende pruebas vencidas y colegios con facturas impagas pasada la gracia. */
    @Transactional
    public Map<String, Object> procesar(LocalDate fecha) {
        LocalDate h = fecha == null ? hoy() : fecha;
        int generadas = facturar(h, null);
        int suspendidas = 0;
        List<SuscRow> pruebas = jdbc.sql(SUSC_SQL + "WHERE s.estado = 'TRIAL' AND s.fin_prueba < :h").param("h", h).query(SuscRow.class).list();
        for (SuscRow s : pruebas) {
            marcarSuspendida(s, "PRUEBA: la prueba gratuita termino", "SUSCRIPCION_SUSPENDER_AUTO");
            suspendidas++;
        }
        List<SuscRow> impagos = jdbc.sql(SUSC_SQL + "WHERE s.estado = 'ACTIVA' AND EXISTS (SELECT 1 FROM suscripcion_factura f "
                        + "WHERE f.suscripcion_id = s.id AND f.estado = 'PENDIENTE' AND f.vence < DATE_SUB(:h, INTERVAL " + GRACIA_DIAS + " DAY))")
                .param("h", h).query(SuscRow.class).list();
        for (SuscRow s : impagos) {
            marcarSuspendida(s, "IMPAGO: factura vencida sin pagar", "SUSCRIPCION_SUSPENDER_AUTO");
            suspendidas++;
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("fecha", h.toString());
        r.put("facturasGeneradas", generadas);
        r.put("suspendidas", suspendidas);
        return r;
    }

    private FacturaRow factura(long id) {
        return jdbc.sql("SELECT id, empresa_id, suscripcion_id, monto, estado FROM suscripcion_factura WHERE id = :id")
                .param("id", id).query(FacturaRow.class).optional().orElseThrow(() -> ApiException.notFound("Factura no encontrada"));
    }

    private boolean reactivarSiAlDia(long empresaId) {
        SuscRow s = suscripcion(empresaId);
        if (s == null || !"SUSPENDIDA".equals(s.estado()) || s.motivoSuspension() == null || !s.motivoSuspension().startsWith("IMPAGO")) return false;
        if (vencidasSinPagar(empresaId, hoy()) > 0) return false;
        jdbc.sql("UPDATE suscripcion SET estado = 'ACTIVA', motivo_suspension = NULL, suspendida_en = NULL, modificado_en = NOW(3) WHERE id = :id")
                .param("id", s.id()).update();
        invalidar(empresaId);
        audit.registrar(empresaId, "SUSCRIPCION_REACTIVAR_AUTO", "suscripcion", s.id(), null);
        return true;
    }

    @Transactional
    public Map<String, Object> pagarFactura(long id, String medio, String referencia) {
        if (medio == null || !MEDIOS.contains(medio.trim().toUpperCase())) throw ApiException.badRequest("Medio de pago invalido");
        FacturaRow f = factura(id);
        if (!"PENDIENTE".equals(f.estado())) throw ApiException.conflict("La factura ya esta " + f.estado());
        jdbc.sql("UPDATE suscripcion_factura SET estado = 'PAGADA', pagada_en = NOW(3), medio = :m, referencia = :r WHERE id = :id")
                .param("m", medio.trim().toUpperCase()).param("r", referencia).param("id", id).update();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("monto", f.monto().toPlainString());
        audit.registrar(f.empresaId(), "FACTURA_PAGAR", "suscripcion_factura", id, det);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("estado", "PAGADA");
        r.put("reactivada", reactivarSiAlDia(f.empresaId()));
        return r;
    }

    @Transactional
    public Map<String, Object> anularFactura(long id) {
        FacturaRow f = factura(id);
        if (!"PENDIENTE".equals(f.estado())) throw ApiException.conflict("Solo se puede anular una factura pendiente");
        jdbc.sql("UPDATE suscripcion_factura SET estado = 'ANULADA' WHERE id = :id").param("id", id).update();
        audit.registrar(f.empresaId(), "FACTURA_ANULAR", "suscripcion_factura", id, null);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("estado", "ANULADA");
        r.put("reactivada", reactivarSiAlDia(f.empresaId()));
        return r;
    }

    public List<FacturaDto> facturas(Long empresaId, String estado) {
        StringBuilder sql = new StringBuilder("SELECT f.id, f.empresa_id, e.razon_social AS empresa, f.periodo_desde, f.periodo_hasta, f.monto, "
                + "f.estado, f.vence, f.pagada_en, f.medio, f.referencia FROM suscripcion_factura f JOIN empresa e ON e.id = f.empresa_id WHERE 1 = 1");
        if (empresaId != null) sql.append(" AND f.empresa_id = :e");
        if (estado != null && !estado.isBlank()) sql.append(" AND f.estado = :s");
        sql.append(" ORDER BY f.vence DESC, f.id DESC LIMIT 500");
        JdbcClient.StatementSpec q = jdbc.sql(sql.toString());
        if (empresaId != null) q = q.param("e", empresaId);
        if (estado != null && !estado.isBlank()) q = q.param("s", estado.trim().toUpperCase());
        return q.query(FacturaDto.class).list();
    }

    // ---------------- vistas: colegio y plataforma ----------------
    public Map<String, Object> miSuscripcion(long e, boolean conUso) {
        SuscRow s = suscripcion(e);
        Map<String, Object> r = new LinkedHashMap<>();
        if (s == null) {
            r.put("bloqueada", true);
            r.put("mensaje", motivoBloqueo(null));
            return r;
        }
        Cache c = contexto(e);
        boolean bl = bloqueada(s, hoy());
        r.put("plan", s.planCodigo());
        r.put("planNombre", s.planNombre());
        r.put("estado", s.estado());
        r.put("ciclo", s.ciclo());
        r.put("precio", s.precio());
        r.put("finPrueba", s.finPrueba());
        r.put("proximoCobro", s.proximoCobro());
        r.put("bloqueada", bl);
        r.put("mensaje", bl ? motivoBloqueo(s) : null);
        r.put("funciones", c.funciones().stream().sorted().toList());
        Map<String, Object> lim = new LinkedHashMap<>();
        lim.put("alumnos", s.maxAlumnos());
        lim.put("sedes", s.maxSedes());
        lim.put("usuarios", s.maxUsuarios());
        r.put("limites", lim);
        if (conUso) {
            Map<String, Object> uso = new LinkedHashMap<>();
            uso.put("alumnos", usoAlumnos(e));
            uso.put("sedes", usoSedes(e));
            uso.put("usuarios", usoUsuarios(e));
            r.put("uso", uso);
        }
        return r;
    }

    public List<ColegioRow> colegios() {
        return jdbc.sql("SELECT e.id AS empresa_id, e.ruc, e.razon_social, e.activo, p.codigo AS plan_codigo, s.estado, s.ciclo, s.precio, "
                        + "s.fin_prueba, s.proximo_cobro, s.motivo_suspension, "
                        + "(SELECT COUNT(*) FROM alumno a WHERE a.empresa_id = e.id AND a.estado = 'ACTIVO') AS alumnos, "
                        + "(SELECT COUNT(*) FROM sucursal x WHERE x.empresa_id = e.id AND x.activo = 1) AS sedes, "
                        + "(SELECT COUNT(DISTINCT u.id) FROM usuario u JOIN usuario_rol ur ON ur.usuario_id = u.id JOIN rol r ON r.id = ur.rol_id "
                        + "  WHERE u.empresa_id = e.id AND u.activo = 1 AND r.codigo NOT IN ('APODERADO','ALUMNO')) AS usuarios, "
                        + "(SELECT COALESCE(SUM(f.monto), 0) FROM suscripcion_factura f WHERE f.empresa_id = e.id AND f.estado = 'PENDIENTE') AS pendiente "
                        + "FROM empresa e LEFT JOIN suscripcion s ON s.empresa_id = e.id LEFT JOIN plan p ON p.id = s.plan_id ORDER BY e.razon_social")
                .query(ColegioRow.class).list();
    }

    public Map<String, Object> resumen() {
        List<ColegioRow> cs = colegios();
        Map<String, Integer> porEstado = new LinkedHashMap<>();
        Map<String, Integer> porPlan = new LinkedHashMap<>();
        BigDecimal mrr = BigDecimal.ZERO, pendiente = BigDecimal.ZERO;
        int alumnos = 0, pruebasPorVencer = 0;
        LocalDate h = hoy();
        for (ColegioRow c : cs) {
            String est = c.estado() == null ? "SIN_SUSCRIPCION" : c.estado();
            porEstado.merge(est, 1, Integer::sum);
            if (c.planCodigo() != null) porPlan.merge(c.planCodigo(), 1, Integer::sum);
            if ("ACTIVA".equals(c.estado()) && c.proximoCobro() != null) {
                mrr = mrr.add("ANUAL".equals(c.ciclo()) ? c.precio().divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP) : c.precio());
            }
            pendiente = pendiente.add(c.pendiente());
            alumnos += c.alumnos();
            if ("TRIAL".equals(c.estado()) && c.finPrueba() != null && !c.finPrueba().isBefore(h) && c.finPrueba().isBefore(h.plusDays(8))) pruebasPorVencer++;
        }
        Integer vencidas = jdbc.sql("SELECT COUNT(*) FROM suscripcion_factura WHERE estado = 'PENDIENTE' AND vence < :h").param("h", h)
                .query(Integer.class).single();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("colegios", cs.size());
        r.put("porEstado", porEstado);
        r.put("porPlan", porPlan);
        r.put("ingresoMensualRecurrente", mrr);
        r.put("pendienteDeCobro", pendiente);
        r.put("facturasVencidas", vencidas == null ? 0 : vencidas);
        r.put("pruebasPorVencer", pruebasPorVencer);
        r.put("alumnosActivos", alumnos);
        return r;
    }

    // ---------------- marca blanca y subdominio ----------------
    public MarcaDto marca(long e) {
        return jdbc.sql("SELECT subdominio, color_primario, nombre_app, logo_url FROM empresa WHERE id = :e").param("e", e)
                .query(MarcaDto.class).optional().orElseThrow(() -> ApiException.notFound("Empresa no encontrada"));
    }

    @Transactional
    public void guardarMarca(long e, MarcaDto m, boolean esSuper) {
        String sub = vacio(m.subdominio()) == null ? null : m.subdominio().trim().toLowerCase();
        String color = vacio(m.colorPrimario());
        String nombre = vacio(m.nombreApp());
        String logo = vacio(m.logoUrl());
        if (sub != null && (!SUBDOMINIO.matcher(sub).matches() || RESERVADOS.contains(sub))) {
            throw ApiException.badRequest("Subdominio invalido: use 3 a 40 letras minusculas, numeros o guiones (no reservado)");
        }
        if (color != null && !COLOR.matcher(color).matches()) throw ApiException.badRequest("El color debe tener el formato #RRGGBB");
        if (nombre != null && nombre.length() > 80) throw ApiException.badRequest("Nombre demasiado largo");
        if (logo != null && (logo.length() > 300 || !(logo.startsWith("https://") || logo.startsWith("http://")))) {
            throw ApiException.badRequest("El logo debe ser una direccion http(s) de hasta 300 caracteres");
        }
        if (!esSuper) {
            if (sub != null && !tieneFuncion(e, "SUBDOMINIO")) throw pago("Su plan no incluye subdominio propio");
            if ((color != null || nombre != null || logo != null) && !tieneFuncion(e, "MARCA_BLANCA")) throw pago("Su plan no incluye marca blanca");
        }
        try {
            jdbc.sql("UPDATE empresa SET subdominio = :s, color_primario = :c, nombre_app = :n, logo_url = :l, modificado_en = NOW(3) WHERE id = :e")
                    .param("s", sub).param("c", color).param("n", nombre).param("l", logo).param("e", e).update();
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("Ese subdominio ya esta en uso");
        }
        audit.registrar(e, "EDITAR_MARCA", "empresa", e, null);
    }

    /** Datos publicos para personalizar la pantalla de ingreso de un colegio segun su subdominio. */
    public Map<String, Object> marcaPublica(String subdominio) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("encontrada", false);
        if (subdominio == null || !SUBDOMINIO.matcher(subdominio.toLowerCase()).matches()) return r;
        var fila = jdbc.sql("SELECT id, razon_social, nombre_comercial, nombre_app, logo_url, color_primario FROM empresa "
                        + "WHERE subdominio = :s AND activo = 1").param("s", subdominio.toLowerCase()).query().listOfRows();
        if (fila.isEmpty()) return r;
        Map<String, Object> f = fila.get(0);
        long id = ((Number) f.get("id")).longValue();
        r.put("encontrada", true);
        String base = f.get("nombre_comercial") != null ? (String) f.get("nombre_comercial") : (String) f.get("razon_social");
        r.put("nombre", base);
        if (tieneFuncion(id, "MARCA_BLANCA")) {
            r.put("nombreApp", f.get("nombre_app"));
            r.put("logoUrl", f.get("logo_url"));
            r.put("colorPrimario", f.get("color_primario"));
        }
        return r;
    }

    private static String vacio(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
