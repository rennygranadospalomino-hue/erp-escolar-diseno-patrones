package com.premium.erp.saas;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.JwtService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consola SaaS del superadministrador: tablero, ficha del colegio, soporte, auditoria y estado del sistema. */
@Service
public class ConsolaSaasService {
    private static final String CLAVE_ALFABETO = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int SOPORTE_MINUTOS = 30;

    private final JdbcClient jdbc;
    private final SaasService saas;
    private final AuditService audit;
    private final JwtService jwt;
    private final PasswordEncoder encoder;
    private final boolean facturacionSimulada;
    private final SecureRandom random = new SecureRandom();

    public ConsolaSaasService(JdbcClient jdbc, SaasService saas, AuditService audit, JwtService jwt, PasswordEncoder encoder,
                              @Value("${erp.facturacion.simulado:false}") boolean facturacionSimulada) {
        this.jdbc = jdbc;
        this.saas = saas;
        this.audit = audit;
        this.jwt = jwt;
        this.encoder = encoder;
        this.facturacionSimulada = facturacionSimulada;
    }

    private static LocalDate hoy() {
        return LocalDate.now(SaasService.ZONA);
    }

    private static int entero(Object o) {
        return o == null ? 0 : ((Number) o).intValue();
    }

    private static LocalDate aFecha(Object o) {
        if (o instanceof java.sql.Timestamp t) return t.toLocalDateTime().toLocalDate();
        if (o instanceof java.time.LocalDateTime d) return d.toLocalDate();
        if (o instanceof java.sql.Date d) return d.toLocalDate();
        if (o instanceof LocalDate d) return d;
        return null;
    }

    private static BigDecimal dec(Object o) {
        return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString());
    }

    // ---------------------------------------------------------------- tablero
    public Map<String, Object> tablero() {
        List<SaasService.ColegioRow> cs = saas.colegios();
        Map<String, Object> r = new LinkedHashMap<>(saas.resumen());
        LocalDate h = hoy();

        Map<Long, Map<String, Object>> extra = new HashMap<>();
        for (Map<String, Object> f : jdbc.sql("SELECT s.empresa_id, p.max_alumnos, p.max_sedes, p.max_usuarios, "
                        + "(SELECT MAX(u.ultimo_acceso) FROM usuario u WHERE u.empresa_id = s.empresa_id) AS ultimo_acceso, "
                        + "(SELECT COUNT(*) FROM suscripcion_factura f WHERE f.empresa_id = s.empresa_id AND f.estado = 'PENDIENTE' AND f.vence < :h) AS vencidas "
                        + "FROM suscripcion s JOIN plan p ON p.id = s.plan_id").param("h", h).query().listOfRows()) {
            extra.put(((Number) f.get("empresa_id")).longValue(), f);
        }

        List<Map<String, Object>> alertas = new ArrayList<>();
        List<Map<String, Object>> pruebas = new ArrayList<>();
        List<Map<String, Object>> top = new ArrayList<>();
        for (SaasService.ColegioRow c : cs) {
            Map<String, Object> x = extra.getOrDefault(c.empresaId(), Map.of());
            if (entero(x.get("vencidas")) > 0) {
                alertas.add(alerta("FACTURA_VENCIDA", "critical", c, entero(x.get("vencidas")) + " factura(s) vencida(s) sin pagar, debe S/ " + c.pendiente()));
            }
            if ("SUSPENDIDA".equals(c.estado())) {
                alertas.add(alerta("SUSPENDIDO", "critical", c, "Servicio suspendido" + (c.motivoSuspension() == null ? "" : ": " + c.motivoSuspension())));
            }
            if ("TRIAL".equals(c.estado()) && c.finPrueba() != null) {
                long dias = h.until(c.finPrueba(), java.time.temporal.ChronoUnit.DAYS);
                if (dias < 0) alertas.add(alerta("PRUEBA_VENCIDA", "critical", c, "La prueba vencio hace " + (-dias) + " dia(s)"));
                else if (dias <= 7) {
                    alertas.add(alerta("PRUEBA_POR_VENCER", "warning", c, "La prueba termina en " + dias + " dia(s)"));
                    Map<String, Object> p = new LinkedHashMap<>();
                    p.put("empresaId", c.empresaId()); p.put("colegio", c.razonSocial()); p.put("finPrueba", c.finPrueba()); p.put("dias", dias);
                    pruebas.add(p);
                }
            }
            String cerca = cercaDelLimite(c, x);
            if (cerca != null) alertas.add(alerta("CERCA_DEL_LIMITE", "warning", c, cerca));
            Object ua = x.get("ultimo_acceso");
            LocalDate ultimo = aFecha(ua);
            if (c.activo() && ("ACTIVA".equals(c.estado()) || "TRIAL".equals(c.estado()))
                    && (ultimo == null || ultimo.isBefore(h.minusDays(30)))) {
                alertas.add(alerta("INACTIVO", "info", c, ultimo == null ? "Nadie ha ingresado todavia" : "Sin ingresos hace mas de 30 dias"));
            }
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("empresaId", c.empresaId()); t.put("colegio", c.razonSocial()); t.put("alumnos", c.alumnos());
            t.put("usuarios", c.usuarios()); t.put("sedes", c.sedes()); t.put("maxAlumnos", x.get("max_alumnos"));
            top.add(t);
        }
        top.sort((a, b) -> Integer.compare((int) b.get("alumnos"), (int) a.get("alumnos")));
        alertas.sort((a, b) -> rango((String) a.get("nivel")) - rango((String) b.get("nivel")));
        r.put("alertas", alertas);
        r.put("pruebasPorVencerLista", pruebas);
        r.put("topUso", top.size() > 6 ? top.subList(0, 6) : top);
        r.put("usuariosTotal", cs.stream().mapToInt(SaasService.ColegioRow::usuarios).sum());

        // ultimos 6 meses: altas de colegios e ingresos cobrados
        YearMonth ini = YearMonth.from(h).minusMonths(5);
        Map<String, Integer> altas = new LinkedHashMap<>();
        Map<String, BigDecimal> ingresos = new LinkedHashMap<>();
        for (int i = 0; i < 6; i++) { String k = ini.plusMonths(i).toString(); altas.put(k, 0); ingresos.put(k, BigDecimal.ZERO); }
        for (Map<String, Object> f : jdbc.sql("SELECT DATE_FORMAT(creado_en, '%Y-%m') AS ym, COUNT(*) AS n FROM empresa WHERE creado_en >= :d GROUP BY ym")
                .param("d", ini.atDay(1)).query().listOfRows()) {
            altas.computeIfPresent((String) f.get("ym"), (k, v) -> entero(f.get("n")));
        }
        for (Map<String, Object> f : jdbc.sql("SELECT DATE_FORMAT(pagada_en, '%Y-%m') AS ym, SUM(monto) AS m FROM suscripcion_factura WHERE estado = 'PAGADA' AND pagada_en >= :d GROUP BY ym")
                .param("d", ini.atDay(1)).query().listOfRows()) {
            ingresos.computeIfPresent((String) f.get("ym"), (k, v) -> dec(f.get("m")));
        }
        r.put("altasPorMes", altas);
        r.put("ingresosPorMes", ingresos);

        // alumnos por colegio ya esta en topUso; ultimos colegios creados
        r.put("ultimosColegios", jdbc.sql("SELECT e.id AS empresa_id, e.razon_social, e.ruc, e.creado_en, s.estado, p.nombre AS plan "
                        + "FROM empresa e LEFT JOIN suscripcion s ON s.empresa_id = e.id LEFT JOIN plan p ON p.id = s.plan_id "
                        + "ORDER BY e.id DESC LIMIT 5").query().listOfRows());
        return r;
    }

    private static int rango(String nivel) {
        return "critical".equals(nivel) ? 0 : "warning".equals(nivel) ? 1 : 2;
    }

    private static Map<String, Object> alerta(String tipo, String nivel, SaasService.ColegioRow c, String mensaje) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("tipo", tipo); a.put("nivel", nivel); a.put("empresaId", c.empresaId()); a.put("colegio", c.razonSocial()); a.put("mensaje", mensaje);
        return a;
    }

    private static String cercaDelLimite(SaasService.ColegioRow c, Map<String, Object> x) {
        String[] nombres = {"alumnos", "sedes", "usuarios"};
        int[] usos = {c.alumnos(), c.sedes(), c.usuarios()};
        Object[] maximos = {x.get("max_alumnos"), x.get("max_sedes"), x.get("max_usuarios")};
        for (int i = 0; i < 3; i++) {
            if (maximos[i] == null) continue;
            int max = ((Number) maximos[i]).intValue();
            if (max > 0 && usos[i] * 100 >= max * 90) return "Usa " + usos[i] + " de " + max + " " + nombres[i] + " del plan";
        }
        return null;
    }

    // ---------------------------------------------------------------- ficha del colegio
    public Map<String, Object> ficha(long id) {
        Map<String, Object> e = jdbc.sql("SELECT id, ruc, razon_social, nombre_comercial, direccion, telefono, email, activo, creado_en, subdominio "
                        + "FROM empresa WHERE id = :id").param("id", id).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("Colegio no encontrado"));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("empresa", e);
        r.put("resumen", saas.colegios().stream().filter(c -> c.empresaId() == id).findFirst().orElse(null));
        r.put("suscripcion", saas.miSuscripcion(id, true));
        r.put("facturas", saas.facturas(id, null));
        r.put("administradores", jdbc.sql("SELECT DISTINCT u.id, u.username, u.nombres, u.apellidos, u.email, u.activo, u.ultimo_acceso "
                        + "FROM usuario u JOIN usuario_rol ur ON ur.usuario_id = u.id JOIN rol ro ON ro.id = ur.rol_id "
                        + "WHERE u.empresa_id = :id AND ro.codigo = 'ADMIN_EMPRESA' ORDER BY u.id").param("id", id).query().listOfRows());
        r.put("ultimoAcceso", jdbc.sql("SELECT MAX(ultimo_acceso) AS ua FROM usuario WHERE empresa_id = :id").param("id", id).query().singleRow().get("ua"));
        r.put("actividad", jdbc.sql("SELECT a.fecha, a.accion, a.entidad, u.username AS usuario FROM auditoria a LEFT JOIN usuario u ON u.id = a.usuario_id "
                        + "WHERE a.empresa_id = :id ORDER BY a.id DESC LIMIT 12").param("id", id).query().listOfRows());
        r.put("cantidades", jdbc.sql("SELECT (SELECT COUNT(*) FROM alumno WHERE empresa_id = :id) AS alumnos_total, "
                        + "(SELECT COUNT(*) FROM matricula WHERE empresa_id = :id) AS matriculas, "
                        + "(SELECT COUNT(*) FROM seccion WHERE empresa_id = :id) AS secciones").param("id", id).query().listOfRows().get(0));
        return r;
    }

    // ---------------------------------------------------------------- soporte
    private Map<String, Object> adminPrincipal(long empresaId) {
        return jdbc.sql("SELECT u.id, u.username, u.nombres, u.apellidos FROM usuario u JOIN usuario_rol ur ON ur.usuario_id = u.id "
                        + "JOIN rol ro ON ro.id = ur.rol_id WHERE u.empresa_id = :e AND ro.codigo = 'ADMIN_EMPRESA' AND u.activo = 1 "
                        + "ORDER BY u.id LIMIT 1").param("e", empresaId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.conflict("El colegio no tiene un administrador activo"));
    }

    /** Emite un token corto para actuar como el administrador del colegio (queda en auditoria). */
    public Map<String, Object> iniciarSoporte(long empresaId) {
        Map<String, Object> col = jdbc.sql("SELECT razon_social, activo FROM empresa WHERE id = :e").param("e", empresaId).query().listOfRows()
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("Colegio no encontrado"));
        if (entero(col.get("activo")) != 1) throw ApiException.conflict("El colegio esta inactivo");
        Map<String, Object> adm = adminPrincipal(empresaId);
        long uid = ((Number) adm.get("id")).longValue();
        List<String> roles = jdbc.sql("SELECT DISTINCT r.codigo FROM usuario_rol ur JOIN rol r ON r.id = ur.rol_id WHERE ur.usuario_id = :id AND r.activo = 1")
                .param("id", uid).query(String.class).list();
        List<String> permisos = jdbc.sql("SELECT DISTINCT p.codigo FROM usuario_rol ur JOIN rol r ON r.id = ur.rol_id JOIN rol_permiso rp ON rp.rol_id = r.id "
                        + "JOIN permiso p ON p.id = rp.permiso_id WHERE ur.usuario_id = :id AND r.activo = 1").param("id", uid).query(String.class).list();
        long superId = Tenant.user().id();
        String token = jwt.crearAccessTokenSoporte(uid, empresaId, (String) adm.get("username"), roles, permisos, superId, SOPORTE_MINUTOS);
        audit.registrar(empresaId, "SOPORTE_INICIO", "empresa", empresaId, Map.of("comoUsuario", adm.get("username"), "minutos", SOPORTE_MINUTOS));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("accessToken", token);
        r.put("minutos", SOPORTE_MINUTOS);
        r.put("colegio", col.get("razon_social"));
        r.put("usuario", adm.get("username"));
        return r;
    }

    public void finSoporte(long empresaId) {
        audit.registrar(empresaId, "SOPORTE_FIN", "empresa", empresaId, null);
    }

    /** Genera una contrasena temporal para el administrador principal y cierra sus sesiones. */
    @Transactional
    public Map<String, Object> claveTemporal(long empresaId) {
        Map<String, Object> adm = adminPrincipal(empresaId);
        long uid = ((Number) adm.get("id")).longValue();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i++) sb.append(CLAVE_ALFABETO.charAt(random.nextInt(CLAVE_ALFABETO.length())));
        sb.setCharAt(0, "ABCDEFGHJKMNPQRSTUVWXYZ".charAt(random.nextInt(23)));
        sb.setCharAt(11, "23456789".charAt(random.nextInt(8)));
        String clave = sb.toString();
        jdbc.sql("UPDATE usuario SET password_hash = :h, intentos_fallidos = 0, bloqueado_hasta = NULL, modificado_en = NOW(3) WHERE id = :id")
                .param("h", encoder.encode(clave)).param("id", uid).update();
        jdbc.sql("UPDATE refresh_token SET revocado = 1 WHERE usuario_id = :id").param("id", uid).update();
        audit.registrar(empresaId, "CLAVE_TEMPORAL", "usuario", uid, Map.of("usuario", adm.get("username")));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("usuario", adm.get("username"));
        r.put("claveTemporal", clave);
        return r;
    }

    // ---------------------------------------------------------------- auditoria
    public Map<String, Object> auditoria(Long empresaId, String accion, LocalDate desde, LocalDate hasta, int limite) {
        StringBuilder sql = new StringBuilder("SELECT a.id, a.fecha, a.accion, a.entidad, a.entidad_id, a.ip, a.detalle, e.razon_social AS colegio, u.username AS usuario "
                + "FROM auditoria a LEFT JOIN empresa e ON e.id = a.empresa_id LEFT JOIN usuario u ON u.id = a.usuario_id WHERE 1 = 1");
        Map<String, Object> p = new HashMap<>();
        if (empresaId != null) { sql.append(" AND a.empresa_id = :e"); p.put("e", empresaId); }
        if (accion != null && !accion.isBlank()) { sql.append(" AND a.accion = :a"); p.put("a", accion.trim()); }
        if (desde != null) { sql.append(" AND a.fecha >= :d"); p.put("d", desde); }
        if (hasta != null) { sql.append(" AND a.fecha < :h"); p.put("h", hasta.plusDays(1)); }
        sql.append(" ORDER BY a.id DESC LIMIT ").append(Math.max(1, Math.min(limite, 500)));
        List<Map<String, Object>> filas = jdbc.sql(sql.toString()).params(p).query().listOfRows();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("filas", filas);
        r.put("acciones", jdbc.sql("SELECT DISTINCT accion FROM auditoria ORDER BY accion").query(String.class).list());
        return r;
    }

    // ---------------------------------------------------------------- sistema
    public Map<String, Object> sistema() {
        Map<String, Object> r = new LinkedHashMap<>();
        Map<String, Object> bd = new LinkedHashMap<>();
        long t0 = System.nanoTime();
        try {
            bd.put("version", jdbc.sql("SELECT VERSION()").query(String.class).single());
            bd.put("ok", true);
            bd.put("latenciaMs", (System.nanoTime() - t0) / 1_000_000);
            bd.put("tamanoMb", jdbc.sql("SELECT ROUND(COALESCE(SUM(data_length + index_length), 0) / 1024 / 1024, 1) FROM information_schema.tables WHERE table_schema = DATABASE()")
                    .query(BigDecimal.class).single());
        } catch (Exception ex) {
            bd.put("ok", false);
            bd.put("error", ex.getMessage());
        }
        try {
            bd.put("migracion", jdbc.sql("SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1").query(String.class).optional().orElse(null));
        } catch (Exception ex) { bd.put("migracion", null); }
        r.put("baseDatos", bd);

        Runtime rt = Runtime.getRuntime();
        Map<String, Object> jvm = new LinkedHashMap<>();
        jvm.put("java", Runtime.version().toString());
        jvm.put("encendidoMinutos", ManagementFactory.getRuntimeMXBean().getUptime() / 60_000);
        jvm.put("memoriaUsadaMb", (rt.totalMemory() - rt.freeMemory()) / 1024 / 1024);
        jvm.put("memoriaMaxMb", rt.maxMemory() / 1024 / 1024);
        jvm.put("procesadores", rt.availableProcessors());
        r.put("aplicacion", jvm);

        Map<String, Object> n = new LinkedHashMap<>();
        n.put("colegios", cuenta("SELECT COUNT(*) FROM empresa"));
        n.put("usuariosActivos", cuenta("SELECT COUNT(*) FROM usuario WHERE activo = 1"));
        n.put("alumnos", cuenta("SELECT COUNT(*) FROM alumno"));
        n.put("registrosAuditoria", cuenta("SELECT COUNT(*) FROM auditoria"));
        n.put("sesionesVigentes", cuenta("SELECT COUNT(*) FROM refresh_token WHERE revocado = 0 AND expira_en > NOW(3)"));
        n.put("accesosFallidos24h", cuenta("SELECT COUNT(*) FROM auditoria WHERE accion IN ('LOGIN_FALLIDO','LOGIN_BLOQUEO') AND fecha >= DATE_SUB(NOW(3), INTERVAL 1 DAY)"));
        r.put("cifras", n);

        Map<String, Object> fe = new LinkedHashMap<>();
        try {
            for (Map<String, Object> f : jdbc.sql("SELECT estado, COUNT(*) AS n FROM fe_comprobante GROUP BY estado").query().listOfRows()) {
                fe.put((String) f.get("estado"), entero(f.get("n")));
            }
        } catch (Exception ex) { /* modulo sin datos */ }
        r.put("facturacionElectronica", fe);

        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("facturacionSimulada", facturacionSimulada);
        cfg.put("graciaDias", SaasService.GRACIA_DIAS);
        r.put("configuracion", cfg);
        r.put("hora", java.time.LocalDateTime.now(SaasService.ZONA).toString());
        return r;
    }

    private int cuenta(String sql) {
        try {
            Integer v = jdbc.sql(sql).query(Integer.class).single();
            return v == null ? 0 : v;
        } catch (Exception ex) {
            return -1;
        }
    }
}
