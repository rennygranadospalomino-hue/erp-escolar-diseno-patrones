package com.premium.erp.finanzas;

import com.premium.erp.dominio.Caja;
import com.premium.erp.dominio.Cuota;
import com.premium.erp.dominio.DetallePago;
import com.premium.erp.dominio.Pago;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.facturacion.FacturacionService;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class CobranzaService {
    private static final Set<String> MEDIOS = Set.of("EFECTIVO", "TARJETA", "YAPE", "PLIN", "TRANSFERENCIA", "DEPOSITO");
    private static final String SERIE = "R001";

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final FacturacionService facturacion;

    public CobranzaService(JdbcClient jdbc, AuditService audit, FacturacionService facturacion) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.facturacion = facturacion;
    }

    public record PagoItem(Long cuotaId, BigDecimal monto) {}
    public record PagoConDetalle(Pago pago, List<DetallePago> detalle) {}
    public record CajaAbierta(Long id, Long sucursalId) {}
    public record PagoLock(Long id, Long cajaId, String estado) {}

    // ---------------- Pagos ----------------

    @Transactional
    public PagoConDetalle cobrar(long e, long alumnoId, String medio, String referencia, List<PagoItem> items) {
        if (!MEDIOS.contains(medio)) throw ApiException.badRequest("Medio de pago invalido: " + MEDIOS);
        if (items == null || items.isEmpty()) throw ApiException.badRequest("Indique al menos una cuota a pagar");
        Set<Long> ids = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (PagoItem it : items) {
            if (it.monto() == null || it.monto().signum() <= 0) throw ApiException.badRequest("Cada monto debe ser mayor a cero");
            if (!ids.add(it.cuotaId())) throw ApiException.badRequest("La cuota " + it.cuotaId() + " esta repetida");
            total = total.add(it.monto().setScale(2, RoundingMode.HALF_UP));
        }
        Integer alumno = jdbc.sql("SELECT COUNT(*) FROM alumno WHERE id = :id AND empresa_id = :e")
                .param("id", alumnoId).param("e", e).query(Integer.class).single();
        if (alumno == null || alumno == 0) throw ApiException.badRequest("Alumno no encontrado");

        List<Cuota> cuotas = jdbc.sql("SELECT id, monto, descuento, monto_pagado, estado FROM cuota "
                        + "WHERE empresa_id = :e AND alumno_id = :a AND id IN (:ids) ORDER BY id FOR UPDATE")
                .param("e", e).param("a", alumnoId).param("ids", ids).query(Cuota.class).list();
        if (cuotas.size() != ids.size()) throw ApiException.badRequest("Alguna cuota no existe o no pertenece al alumno");
        Map<Long, Cuota> porId = new LinkedHashMap<>();
        for (Cuota c : cuotas) porId.put(c.id(), c);
        for (PagoItem it : items) {
            Cuota c = porId.get(it.cuotaId());
            if ("ANULADA".equals(c.estado()) || "PAGADA".equals(c.estado())) {
                throw ApiException.badRequest("La cuota " + c.id() + " no admite pagos (estado " + c.estado() + ")");
            }
            BigDecimal saldo = c.saldoPendiente();
            if (it.monto().setScale(2, RoundingMode.HALF_UP).compareTo(saldo) > 0) {
                throw ApiException.badRequest("El monto supera el saldo de la cuota " + c.id() + " (saldo " + saldo + ")");
            }
        }

        long uid = Tenant.user().id();
        CajaAbierta caja = cajaAbierta(e, uid);
        if ("EFECTIVO".equals(medio) && caja == null) {
            throw ApiException.conflict("Abra su caja antes de cobrar en efectivo");
        }
        String numero = siguienteRecibo(e);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO pago (empresa_id, alumno_id, caja_id, sucursal_id, numero, medio, referencia, monto_total, registrado_por) "
                        + "VALUES (:e, :a, :c, :s, :n, :m, :r, :t, :u)")
                .param("e", e).param("a", alumnoId).param("c", caja == null ? null : caja.id())
                .param("s", caja == null ? null : caja.sucursalId()).param("n", numero).param("m", medio)
                .param("r", referencia == null || referencia.isBlank() ? null : referencia.trim())
                .param("t", total).param("u", uid).update(kh);
        long pagoId = kh.getKey().longValue();
        for (PagoItem it : items) {
            BigDecimal m = it.monto().setScale(2, RoundingMode.HALF_UP);
            jdbc.sql("INSERT INTO pago_detalle (pago_id, cuota_id, monto) VALUES (:p, :c, :m)")
                    .param("p", pagoId).param("c", it.cuotaId()).param("m", m).update();
            // MySQL evalua las asignaciones de izquierda a derecha: el estado usa el monto_pagado ya actualizado
            jdbc.sql("UPDATE cuota SET monto_pagado = monto_pagado + :m, "
                            + "estado = IF(monto_pagado >= monto - descuento, 'PAGADA', 'PARCIAL') WHERE id = :c")
                    .param("m", m).param("c", it.cuotaId()).update();
        }
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("numero", numero);
        det.put("total", total);
        det.put("medio", medio);
        audit.registrar(e, "COBRAR", "pago", pagoId, det);
        // comprobante electronico automatico DESPUES del commit y en segundo plano: el cobro nunca depende de SUNAT
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { facturacion.emitirAutomatico(e, pagoId); }
            });
        }
        return obtener(e, pagoId);
    }

    @Transactional
    public PagoConDetalle anular(long e, long id, String motivo) {
        PagoLock p = jdbc.sql("SELECT id, caja_id, estado FROM pago WHERE id = :id AND empresa_id = :e FOR UPDATE")
                .param("id", id).param("e", e).query(PagoLock.class).optional()
                .orElseThrow(() -> ApiException.notFound("Pago no encontrado"));
        if ("ANULADO".equals(p.estado())) throw ApiException.badRequest("El pago ya esta anulado");
        facturacion.alAnularPago(e, id);
        if (p.cajaId() != null) {
            String estadoCaja = jdbc.sql("SELECT estado FROM caja WHERE id = :c").param("c", p.cajaId()).query(String.class).single();
            if ("CERRADA".equals(estadoCaja)) throw ApiException.conflict("La caja de este pago ya esta cerrada; no se puede anular");
        }
        List<DetallePago> det = jdbc.sql("SELECT d.cuota_id, c.descripcion, d.monto FROM pago_detalle d JOIN cuota c ON c.id = d.cuota_id "
                        + "WHERE d.pago_id = :p ORDER BY d.id").param("p", id).query(DetallePago.class).list();
        for (DetallePago d : det) {
            jdbc.sql("UPDATE cuota SET monto_pagado = monto_pagado - :m, "
                            + "estado = IF(monto_pagado <= 0, 'PENDIENTE', 'PARCIAL') WHERE id = :c")
                    .param("m", d.monto()).param("c", d.cuotaId()).update();
        }
        jdbc.sql("UPDATE pago SET estado = 'ANULADO', motivo_anulacion = :m, anulado_por = :u, anulado_en = NOW(3) WHERE id = :id")
                .param("m", motivo.trim()).param("u", Tenant.user().id()).param("id", id).update();
        audit.registrar(e, "ANULAR", "pago", id, Map.of("motivo", motivo.trim()));
        return obtener(e, id);
    }

    private static final String SELECT_PAGO =
            "SELECT p.id, p.numero, p.fecha, p.alumno_id, CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, "
          + "p.medio, p.referencia, p.monto_total, p.estado, p.caja_id, p.motivo_anulacion "
          + "FROM pago p JOIN alumno al ON al.id = p.alumno_id ";

    public List<Pago> listar(long e, Long alumnoId, LocalDate desde, LocalDate hasta, String estado, int limite) {
        int lim = Math.min(Math.max(limite, 1), 500);
        return jdbc.sql(SELECT_PAGO + "WHERE p.empresa_id = :e AND (:al IS NULL OR p.alumno_id = :al) "
                        + "AND (:d IS NULL OR p.fecha >= :d) AND (:h IS NULL OR p.fecha < DATE_ADD(:h, INTERVAL 1 DAY)) "
                        + "AND (:es IS NULL OR p.estado = :es) ORDER BY p.id DESC LIMIT " + lim)
                .param("e", e).param("al", alumnoId).param("d", desde).param("h", hasta)
                .param("es", estado == null || estado.isBlank() ? null : estado).query(Pago.class).list();
    }

    public PagoConDetalle obtener(long e, long id) {
        Pago p = jdbc.sql(SELECT_PAGO + "WHERE p.id = :id AND p.empresa_id = :e").param("id", id).param("e", e)
                .query(Pago.class).optional().orElseThrow(() -> ApiException.notFound("Pago no encontrado"));
        List<DetallePago> det = jdbc.sql("SELECT d.cuota_id, c.descripcion, d.monto FROM pago_detalle d JOIN cuota c ON c.id = d.cuota_id "
                        + "WHERE d.pago_id = :p ORDER BY d.id").param("p", id).query(DetallePago.class).list();
        return new PagoConDetalle(p, det);
    }

    // ---------------- Caja ----------------

    private static final String SELECT_CAJA =
            "SELECT c.id, c.sucursal_id, su.nombre AS sucursal, c.usuario_id, CONCAT_WS(' ', u.apellidos, u.nombres) AS usuario, "
          + "c.apertura, c.monto_inicial, c.cierre, c.monto_esperado, c.monto_contado, c.diferencia, c.estado, "
          + "(SELECT COALESCE(SUM(p.monto_total), 0) FROM pago p WHERE p.caja_id = c.id AND p.estado = 'ACTIVO' AND p.medio = 'EFECTIVO') AS cobrado_efectivo, "
          + "(SELECT COALESCE(SUM(p.monto_total), 0) FROM pago p WHERE p.caja_id = c.id AND p.estado = 'ACTIVO' AND p.medio <> 'EFECTIVO') AS cobrado_otros "
          + "FROM caja c JOIN sucursal su ON su.id = c.sucursal_id JOIN usuario u ON u.id = c.usuario_id ";

    @Transactional
    public Caja abrirCaja(long e, long sucursalId, BigDecimal montoInicial) {
        if (montoInicial == null || montoInicial.signum() < 0) throw ApiException.badRequest("El monto inicial no puede ser negativo");
        Integer suc = jdbc.sql("SELECT COUNT(*) FROM sucursal WHERE id = :id AND empresa_id = :e AND activo = 1")
                .param("id", sucursalId).param("e", e).query(Integer.class).single();
        if (suc == null || suc == 0) throw ApiException.badRequest("Sucursal no encontrada o inactiva");
        long uid = Tenant.user().id();
        if (cajaAbierta(e, uid) != null) throw ApiException.conflict("Ya tiene una caja abierta");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO caja (empresa_id, sucursal_id, usuario_id, monto_inicial) VALUES (:e, :s, :u, :m)")
                .param("e", e).param("s", sucursalId).param("u", uid).param("m", montoInicial.setScale(2, RoundingMode.HALF_UP)).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "ABRIR", "caja", id, Map.of("montoInicial", montoInicial));
        return caja(e, id);
    }

    public Caja cajaActual(long e) {
        CajaAbierta a = cajaAbierta(e, Tenant.user().id());
        if (a == null) throw ApiException.notFound("No tiene una caja abierta");
        return caja(e, a.id());
    }

    /** Cierra la caja del usuario: esperado = inicial + cobros en efectivo vigentes; guarda la diferencia con lo contado. */
    @Transactional
    public Caja cerrarCaja(long e, BigDecimal montoContado) {
        if (montoContado == null || montoContado.signum() < 0) throw ApiException.badRequest("El monto contado no puede ser negativo");
        CajaAbierta a = cajaAbierta(e, Tenant.user().id());
        if (a == null) throw ApiException.notFound("No tiene una caja abierta");
        BigDecimal contado = montoContado.setScale(2, RoundingMode.HALF_UP);
        jdbc.sql("UPDATE caja SET estado = 'CERRADA', cierre = NOW(3), monto_contado = :c, "
                        + "monto_esperado = monto_inicial + (SELECT COALESCE(SUM(p.monto_total), 0) FROM pago p "
                        + "WHERE p.caja_id = :id AND p.estado = 'ACTIVO' AND p.medio = 'EFECTIVO') "
                        + "WHERE id = :id")
                .param("c", contado).param("id", a.id()).update();
        jdbc.sql("UPDATE caja SET diferencia = monto_contado - monto_esperado WHERE id = :id").param("id", a.id()).update();
        Caja dto = caja(e, a.id());
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("esperado", dto.montoEsperado());
        det.put("contado", dto.montoContado());
        det.put("diferencia", dto.diferencia());
        audit.registrar(e, "CERRAR", "caja", a.id(), det);
        return dto;
    }

    public List<Caja> cajas(long e, String estado, int limite) {
        int lim = Math.min(Math.max(limite, 1), 500);
        return jdbc.sql(SELECT_CAJA + "WHERE c.empresa_id = :e AND (:es IS NULL OR c.estado = :es) ORDER BY c.id DESC LIMIT " + lim)
                .param("e", e).param("es", estado == null || estado.isBlank() ? null : estado).query(Caja.class).list();
    }

    // ---------------- Internos ----------------

    private Caja caja(long e, long id) {
        return jdbc.sql(SELECT_CAJA + "WHERE c.id = :id AND c.empresa_id = :e").param("id", id).param("e", e)
                .query(Caja.class).single();
    }

    private CajaAbierta cajaAbierta(long e, long usuarioId) {
        return jdbc.sql("SELECT id, sucursal_id FROM caja WHERE empresa_id = :e AND usuario_id = :u AND estado = 'ABIERTA'")
                .param("e", e).param("u", usuarioId).query(CajaAbierta.class).optional().orElse(null);
    }

    /** Correlativo de recibos por empresa, con bloqueo de fila para evitar numeros repetidos. */
    private String siguienteRecibo(long e) {
        jdbc.sql("INSERT IGNORE INTO correlativo (empresa_id, tipo, ultimo) VALUES (:e, 'RECIBO', 0)").param("e", e).update();
        Long ultimo = jdbc.sql("SELECT ultimo FROM correlativo WHERE empresa_id = :e AND tipo = 'RECIBO' FOR UPDATE")
                .param("e", e).query(Long.class).single();
        long nuevo = ultimo + 1;
        jdbc.sql("UPDATE correlativo SET ultimo = :n WHERE empresa_id = :e AND tipo = 'RECIBO'").param("n", nuevo).param("e", e).update();
        return SERIE + "-" + String.format("%08d", nuevo);
    }
}
