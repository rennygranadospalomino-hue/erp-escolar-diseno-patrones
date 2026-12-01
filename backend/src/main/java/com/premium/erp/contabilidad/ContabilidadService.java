package com.premium.erp.contabilidad;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contabilidad basica de partida doble. Los asientos automaticos usan cuentas simplificadas del PCGE
 * (a revisar con el contador): cobros contra 7041, cuentas por pagar contra 6399 y 4212, caja 1011 y bancos 1041.
 */
@Service
public class ContabilidadService {
    private static final Set<String> TIPOS = Set.of("ACTIVO", "PASIVO", "PATRIMONIO", "INGRESO", "GASTO");
    static final String CAJA = "1011", BANCOS = "1041", POR_PAGAR = "4212", INGRESO_SERVICIOS = "7041", GASTO_SERVICIOS = "6399";

    private static final String[][] PLANTILLA = {
        {"1011", "Caja", "ACTIVO"}, {"1041", "Cuentas corrientes operativas", "ACTIVO"},
        {"1212", "Facturas y boletas por cobrar", "ACTIVO"}, {"3331", "Edificaciones", "ACTIVO"}, {"3351", "Muebles y enseres", "ACTIVO"},
        {"4011", "IGV por pagar", "PASIVO"}, {"4151", "Remuneraciones por pagar", "PASIVO"}, {"4212", "Facturas por pagar emitidas", "PASIVO"},
        {"5011", "Capital social", "PATRIMONIO"}, {"5911", "Resultados acumulados", "PATRIMONIO"},
        {"6211", "Remuneraciones", "GASTO"}, {"6271", "Seguridad y prevision social", "GASTO"}, {"6399", "Otros servicios de terceros", "GASTO"},
        {"6591", "Otros gastos de gestion", "GASTO"},
        {"7041", "Servicios educativos", "INGRESO"}, {"7591", "Otros ingresos de gestion", "INGRESO"}
    };

    private final JdbcClient jdbc;
    private final AuditService audit;

    public ContabilidadService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record CuentaDto(Long id, String codigo, String nombre, String tipo, boolean aceptaMovimiento, boolean activo) {}
    public record AsientoResumen(Long id, Long numero, LocalDate fecha, String glosa, String origen, String estado, BigDecimal total) {}
    public record LineaDto(Long cuentaId, String codigo, String cuenta, BigDecimal debe, BigDecimal haber, String glosa) {}
    public record AsientoDetalle(AsientoResumen asiento, List<LineaDto> lineas) {}
    public record LineaNueva(Long cuentaId, BigDecimal debe, BigDecimal haber, String glosa) {}
    public record BalanceFila(String codigo, String nombre, String tipo, BigDecimal debe, BigDecimal haber,
                              BigDecimal saldoDeudor, BigDecimal saldoAcreedor) {}
    public record Balance(List<BalanceFila> filas, BigDecimal totalDebe, BigDecimal totalHaber) {}
    public record MayorFila(LocalDate fecha, Long numero, String glosa, BigDecimal debe, BigDecimal haber, BigDecimal saldo) {}
    public record Resultados(BigDecimal ingresos, BigDecimal gastos, BigDecimal utilidad) {}
    record Fila(LocalDate fecha, Long numero, String glosa, BigDecimal debe, BigDecimal haber) {}
    private record FuenteAsiento(Long id, LocalDate fecha, String texto, BigDecimal monto, String medio) {}

    // ---------------- Plan de cuentas ----------------

    public List<CuentaDto> cuentas(long e) {
        return jdbc.sql("SELECT id, codigo, nombre, tipo, acepta_movimiento, activo FROM plan_cuenta WHERE empresa_id = :e ORDER BY codigo")
                .param("e", e).query(CuentaDto.class).list();
    }

    @Transactional
    public long crearCuenta(long e, String codigo, String nombre, String tipo, boolean acepta) {
        if (!TIPOS.contains(tipo)) throw ApiException.badRequest("Tipo invalido: " + TIPOS);
        if (!codigo.trim().matches("[0-9A-Za-z.\\-]{1,20}")) throw ApiException.badRequest("Codigo invalido");
        Integer dup = jdbc.sql("SELECT COUNT(*) FROM plan_cuenta WHERE empresa_id = :e AND codigo = :c")
                .param("e", e).param("c", codigo.trim()).query(Integer.class).single();
        if (dup != null && dup > 0) throw ApiException.conflict("Ya existe una cuenta con ese codigo");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO plan_cuenta (empresa_id, codigo, nombre, tipo, acepta_movimiento) VALUES (:e, :c, :n, :t, :a)")
                .param("e", e).param("c", codigo.trim()).param("n", nombre.trim()).param("t", tipo).param("a", acepta).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "plan_cuenta", id, null);
        return id;
    }

    /** Carga las cuentas basicas (idempotente: las existentes se respetan). */
    @Transactional
    public int cargarPlantilla(long e) {
        int creadas = 0;
        for (String[] c : PLANTILLA) {
            creadas += jdbc.sql("INSERT IGNORE INTO plan_cuenta (empresa_id, codigo, nombre, tipo) VALUES (:e, :c, :n, :t)")
                    .param("e", e).param("c", c[0]).param("n", c[1]).param("t", c[2]).update();
        }
        audit.registrar(e, "PLANTILLA", "plan_cuenta", null, Map.of("creadas", creadas));
        return creadas;
    }

    // ---------------- Asientos ----------------

    public List<AsientoResumen> asientos(long e, LocalDate desde, LocalDate hasta, String origen) {
        return jdbc.sql("SELECT a.id, a.numero, a.fecha, a.glosa, a.origen, a.estado, "
                        + "(SELECT COALESCE(SUM(d.debe), 0) FROM asiento_detalle d WHERE d.asiento_id = a.id) AS total "
                        + "FROM asiento a WHERE a.empresa_id = :e AND (:d IS NULL OR a.fecha >= :d) AND (:h IS NULL OR a.fecha <= :h) "
                        + "AND (:o IS NULL OR a.origen = :o) ORDER BY a.fecha DESC, a.numero DESC LIMIT 1000")
                .param("e", e).param("d", desde).param("h", hasta)
                .param("o", origen == null || origen.isBlank() ? null : origen).query(AsientoResumen.class).list();
    }

    public AsientoDetalle asiento(long e, long id) {
        AsientoResumen a = jdbc.sql("SELECT a.id, a.numero, a.fecha, a.glosa, a.origen, a.estado, "
                        + "(SELECT COALESCE(SUM(d.debe), 0) FROM asiento_detalle d WHERE d.asiento_id = a.id) AS total "
                        + "FROM asiento a WHERE a.id = :id AND a.empresa_id = :e")
                .param("id", id).param("e", e).query(AsientoResumen.class).optional()
                .orElseThrow(() -> ApiException.notFound("Asiento no encontrado"));
        List<LineaDto> lineas = jdbc.sql("SELECT d.cuenta_id, c.codigo, c.nombre AS cuenta, d.debe, d.haber, d.glosa "
                        + "FROM asiento_detalle d JOIN plan_cuenta c ON c.id = d.cuenta_id WHERE d.asiento_id = :id ORDER BY d.id")
                .param("id", id).query(LineaDto.class).list();
        return new AsientoDetalle(a, lineas);
    }

    @Transactional
    public long crearAsiento(long e, LocalDate fecha, String glosa, List<LineaNueva> lineas) {
        return insertarAsiento(e, fecha, glosa, "MANUAL", null, validarLineas(e, lineas));
    }

    @Transactional
    public void anular(long e, long id) {
        int n = jdbc.sql("UPDATE asiento SET estado = 'ANULADO' WHERE id = :id AND empresa_id = :e AND estado = 'ACTIVO'")
                .param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.conflict("El asiento no existe o ya esta anulado");
        audit.registrar(e, "ANULAR", "asiento", id, null);
    }

    /** Crea los asientos de cobros, cuentas por pagar y pagos a proveedores del rango que aun no tienen asiento. */
    @Transactional
    public Map<String, Integer> generar(long e, LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde)) throw ApiException.badRequest("El rango de fechas es invalido");
        Map<String, Long> cta = new HashMap<>();
        for (String c : List.of(CAJA, BANCOS, POR_PAGAR, INGRESO_SERVICIOS, GASTO_SERVICIOS)) {
            Long id = jdbc.sql("SELECT id FROM plan_cuenta WHERE empresa_id = :e AND codigo = :c AND activo = 1 AND acepta_movimiento = 1")
                    .param("e", e).param("c", c).query(Long.class).optional()
                    .orElseThrow(() -> ApiException.badRequest("Falta la cuenta " + c + ". Cargue el plan de cuentas basico primero"));
            cta.put(c, id);
        }
        int cobros = 0, compras = 0, pagos = 0;

        for (FuenteAsiento f : jdbc.sql("SELECT p.id, DATE(p.fecha) AS fecha, CONCAT('Cobro recibo ', p.numero) AS texto, p.monto_total AS monto, p.medio "
                        + "FROM pago p WHERE p.empresa_id = :e AND p.estado = 'ACTIVO' AND DATE(p.fecha) BETWEEN :d AND :h "
                        + "AND NOT EXISTS (SELECT 1 FROM asiento a WHERE a.empresa_id = p.empresa_id AND a.origen = 'PAGO' AND a.origen_id = p.id) ORDER BY p.id")
                .param("e", e).param("d", desde).param("h", hasta).query(FuenteAsiento.class).list()) {
            Long liquidez = "EFECTIVO".equals(f.medio()) ? cta.get(CAJA) : cta.get(BANCOS);
            insertarAsiento(e, f.fecha(), f.texto(), "PAGO", f.id(), List.of(
                    new LineaNueva(liquidez, f.monto(), BigDecimal.ZERO, null),
                    new LineaNueva(cta.get(INGRESO_SERVICIOS), BigDecimal.ZERO, f.monto(), null)));
            cobros++;
        }
        for (FuenteAsiento f : jdbc.sql("SELECT cp.id, cp.fecha_emision AS fecha, CONCAT('Compra ', cp.documento, ' - ', pr.razon_social) AS texto, cp.monto, NULL AS medio "
                        + "FROM cuenta_pagar cp JOIN proveedor pr ON pr.id = cp.proveedor_id "
                        + "WHERE cp.empresa_id = :e AND cp.estado <> 'ANULADA' AND cp.fecha_emision BETWEEN :d AND :h "
                        + "AND NOT EXISTS (SELECT 1 FROM asiento a WHERE a.empresa_id = cp.empresa_id AND a.origen = 'CXP' AND a.origen_id = cp.id) ORDER BY cp.id")
                .param("e", e).param("d", desde).param("h", hasta).query(FuenteAsiento.class).list()) {
            insertarAsiento(e, f.fecha(), f.texto(), "CXP", f.id(), List.of(
                    new LineaNueva(cta.get(GASTO_SERVICIOS), f.monto(), BigDecimal.ZERO, null),
                    new LineaNueva(cta.get(POR_PAGAR), BigDecimal.ZERO, f.monto(), null)));
            compras++;
        }
        for (FuenteAsiento f : jdbc.sql("SELECT pp.id, DATE(pp.fecha) AS fecha, CONCAT('Pago ', cp.documento, ' - ', pr.razon_social) AS texto, pp.monto, pp.medio "
                        + "FROM pago_proveedor pp JOIN cuenta_pagar cp ON cp.id = pp.cuenta_pagar_id JOIN proveedor pr ON pr.id = cp.proveedor_id "
                        + "WHERE pp.empresa_id = :e AND DATE(pp.fecha) BETWEEN :d AND :h "
                        + "AND NOT EXISTS (SELECT 1 FROM asiento a WHERE a.empresa_id = pp.empresa_id AND a.origen = 'PAGO_PROV' AND a.origen_id = pp.id) ORDER BY pp.id")
                .param("e", e).param("d", desde).param("h", hasta).query(FuenteAsiento.class).list()) {
            Long liquidez = "EFECTIVO".equals(f.medio()) ? cta.get(CAJA) : cta.get(BANCOS);
            insertarAsiento(e, f.fecha(), f.texto(), "PAGO_PROV", f.id(), List.of(
                    new LineaNueva(cta.get(POR_PAGAR), f.monto(), BigDecimal.ZERO, null),
                    new LineaNueva(liquidez, BigDecimal.ZERO, f.monto(), null)));
            pagos++;
        }
        Map<String, Integer> r = new LinkedHashMap<>();
        r.put("cobros", cobros);
        r.put("compras", compras);
        r.put("pagosProveedores", pagos);
        audit.registrar(e, "GENERAR", "asiento", null, new LinkedHashMap<String, Object>(r));
        return r;
    }

    // ---------------- Libros y reportes ----------------

    public Balance balance(long e, LocalDate desde, LocalDate hasta) {
        List<BalanceFila> filas = jdbc.sql("SELECT c.codigo, c.nombre, c.tipo, SUM(d.debe) AS debe, SUM(d.haber) AS haber, "
                        + "GREATEST(SUM(d.debe) - SUM(d.haber), 0) AS saldo_deudor, GREATEST(SUM(d.haber) - SUM(d.debe), 0) AS saldo_acreedor "
                        + "FROM asiento_detalle d JOIN asiento a ON a.id = d.asiento_id AND a.estado = 'ACTIVO' "
                        + "JOIN plan_cuenta c ON c.id = d.cuenta_id WHERE a.empresa_id = :e AND (:d IS NULL OR a.fecha >= :d) "
                        + "AND (:h IS NULL OR a.fecha <= :h) GROUP BY c.id, c.codigo, c.nombre, c.tipo ORDER BY c.codigo")
                .param("e", e).param("d", desde).param("h", hasta).query(BalanceFila.class).list();
        BigDecimal td = BigDecimal.ZERO, th = BigDecimal.ZERO;
        for (BalanceFila f : filas) { td = td.add(f.debe()); th = th.add(f.haber()); }
        return new Balance(filas, td, th);
    }

    public List<MayorFila> mayor(long e, long cuentaId, LocalDate desde, LocalDate hasta) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM plan_cuenta WHERE id = :id AND empresa_id = :e")
                .param("id", cuentaId).param("e", e).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.notFound("Cuenta no encontrada");
        List<Fila> filas = jdbc.sql("SELECT a.fecha, a.numero, COALESCE(d.glosa, a.glosa) AS glosa, d.debe, d.haber "
                        + "FROM asiento_detalle d JOIN asiento a ON a.id = d.asiento_id AND a.estado = 'ACTIVO' "
                        + "WHERE a.empresa_id = :e AND d.cuenta_id = :c AND (:d IS NULL OR a.fecha >= :d) AND (:h IS NULL OR a.fecha <= :h) "
                        + "ORDER BY a.fecha, a.numero, d.id")
                .param("e", e).param("c", cuentaId).param("d", desde).param("h", hasta).query(Fila.class).list();
        List<MayorFila> out = new ArrayList<>();
        BigDecimal saldo = BigDecimal.ZERO;
        for (Fila f : filas) {
            saldo = saldo.add(f.debe()).subtract(f.haber());
            out.add(new MayorFila(f.fecha(), f.numero(), f.glosa(), f.debe(), f.haber(), saldo));
        }
        return out;
    }

    public Resultados resultados(long e, LocalDate desde, LocalDate hasta) {
        BigDecimal ingresos = jdbc.sql("SELECT COALESCE(SUM(d.haber - d.debe), 0) FROM asiento_detalle d JOIN asiento a ON a.id = d.asiento_id AND a.estado = 'ACTIVO' "
                        + "JOIN plan_cuenta c ON c.id = d.cuenta_id WHERE a.empresa_id = :e AND c.tipo = 'INGRESO' "
                        + "AND (:d IS NULL OR a.fecha >= :d) AND (:h IS NULL OR a.fecha <= :h)")
                .param("e", e).param("d", desde).param("h", hasta).query(BigDecimal.class).single();
        BigDecimal gastos = jdbc.sql("SELECT COALESCE(SUM(d.debe - d.haber), 0) FROM asiento_detalle d JOIN asiento a ON a.id = d.asiento_id AND a.estado = 'ACTIVO' "
                        + "JOIN plan_cuenta c ON c.id = d.cuenta_id WHERE a.empresa_id = :e AND c.tipo = 'GASTO' "
                        + "AND (:d IS NULL OR a.fecha >= :d) AND (:h IS NULL OR a.fecha <= :h)")
                .param("e", e).param("d", desde).param("h", hasta).query(BigDecimal.class).single();
        return new Resultados(ingresos, gastos, ingresos.subtract(gastos));
    }

    // ---------------- Internos ----------------

    private List<LineaNueva> validarLineas(long e, List<LineaNueva> lineas) {
        if (lineas == null || lineas.size() < 2) throw ApiException.badRequest("El asiento necesita al menos dos lineas");
        BigDecimal debe = BigDecimal.ZERO, haber = BigDecimal.ZERO;
        for (LineaNueva l : lineas) {
            BigDecimal d = l.debe() == null ? BigDecimal.ZERO : l.debe(), h = l.haber() == null ? BigDecimal.ZERO : l.haber();
            if (d.signum() < 0 || h.signum() < 0) throw ApiException.badRequest("Los importes no pueden ser negativos");
            if ((d.signum() > 0) == (h.signum() > 0)) throw ApiException.badRequest("Cada linea lleva importe en el debe o en el haber, no en ambos ni en ninguno");
            Integer ok = jdbc.sql("SELECT COUNT(*) FROM plan_cuenta WHERE id = :id AND empresa_id = :e AND activo = 1 AND acepta_movimiento = 1")
                    .param("id", l.cuentaId()).param("e", e).query(Integer.class).single();
            if (ok == null || ok == 0) throw ApiException.badRequest("La cuenta " + l.cuentaId() + " no existe, esta inactiva o no acepta movimientos");
            debe = debe.add(d);
            haber = haber.add(h);
        }
        if (debe.compareTo(haber) != 0) throw ApiException.badRequest("El asiento no cuadra: debe " + debe + " y haber " + haber);
        return lineas;
    }

    private long insertarAsiento(long e, LocalDate fecha, String glosa, String origen, Long origenId, List<LineaNueva> lineas) {
        jdbc.sql("INSERT IGNORE INTO correlativo (empresa_id, tipo, ultimo) VALUES (:e, 'ASIENTO', 0)").param("e", e).update();
        Long ultimo = jdbc.sql("SELECT ultimo FROM correlativo WHERE empresa_id = :e AND tipo = 'ASIENTO' FOR UPDATE")
                .param("e", e).query(Long.class).single();
        long numero = ultimo + 1;
        jdbc.sql("UPDATE correlativo SET ultimo = :n WHERE empresa_id = :e AND tipo = 'ASIENTO'").param("n", numero).param("e", e).update();
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO asiento (empresa_id, numero, fecha, glosa, origen, origen_id, creado_por) VALUES (:e, :n, :f, :g, :o, :oi, :u)")
                .param("e", e).param("n", numero).param("f", fecha).param("g", glosa.trim()).param("o", origen).param("oi", origenId)
                .param("u", Tenant.userOrNull() == null ? null : Tenant.userOrNull().id()).update(kh);
        long id = kh.getKey().longValue();
        for (LineaNueva l : lineas) {
            jdbc.sql("INSERT INTO asiento_detalle (asiento_id, cuenta_id, debe, haber, glosa) VALUES (:a, :c, :d, :h, :g)")
                    .param("a", id).param("c", l.cuentaId()).param("d", l.debe() == null ? BigDecimal.ZERO : l.debe())
                    .param("h", l.haber() == null ? BigDecimal.ZERO : l.haber())
                    .param("g", l.glosa() == null || l.glosa().isBlank() ? null : l.glosa().trim()).update();
        }
        if ("MANUAL".equals(origen)) audit.registrar(e, "CREAR", "asiento", id, Map.of("numero", numero));
        return id;
    }
}
