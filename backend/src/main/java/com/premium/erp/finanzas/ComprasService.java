package com.premium.erp.finanzas;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Proveedores y cuentas por pagar (con sus pagos, opcionalmente contra una cuenta bancaria). */
@Service
public class ComprasService {
    private static final Set<String> TIPOS_DOC = Set.of("RUC", "DNI", "CE", "OTRO");
    private static final Set<String> MEDIOS = Set.of("EFECTIVO", "TRANSFERENCIA", "DEPOSITO", "CHEQUE", "YAPE", "PLIN", "TARJETA");

    private final JdbcClient jdbc;
    private final AuditService audit;

    public ComprasService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record ProveedorDto(Long id, String tipoDoc, String nroDoc, String razonSocial, String contacto, String telefono,
                               String email, String direccion, boolean activo) {}
    public record CuentaPagarDto(Long id, Long proveedorId, String proveedor, String documento, String descripcion,
                                 LocalDate fechaEmision, LocalDate fechaVencimiento, BigDecimal monto, BigDecimal montoPagado,
                                 BigDecimal saldo, String estado, boolean vencida) {}
    public record ResumenCxp(BigDecimal totalPendiente, BigDecimal totalVencido, int cuentasAbiertas) {}

    // ---------------- Proveedores ----------------

    private static final String COLS_PROV = "id, tipo_doc, nro_doc, razon_social, contacto, telefono, email, direccion, activo";

    public List<ProveedorDto> proveedores(long e, String q, boolean soloActivos) {
        String like = q == null || q.isBlank() ? null : "%" + q.trim() + "%";
        return jdbc.sql("SELECT " + COLS_PROV + " FROM proveedor WHERE empresa_id = :e "
                        + "AND (:q IS NULL OR CONCAT_WS(' ', razon_social, nro_doc) LIKE :q) AND (:a = 0 OR activo = 1) "
                        + "ORDER BY razon_social LIMIT 500")
                .param("e", e).param("q", like).param("a", soloActivos ? 1 : 0).query(ProveedorDto.class).list();
    }

    @Transactional
    public long crearProveedor(long e, String tipoDoc, String nroDoc, String razon, String contacto, String telefono,
                               String email, String direccion) {
        String tipo = tipoDoc == null || tipoDoc.isBlank() ? "RUC" : tipoDoc.trim().toUpperCase();
        validarDoc(tipo, nroDoc);
        Integer dup = jdbc.sql("SELECT COUNT(*) FROM proveedor WHERE empresa_id = :e AND tipo_doc = :t AND nro_doc = :n")
                .param("e", e).param("t", tipo).param("n", nroDoc.trim()).query(Integer.class).single();
        if (dup != null && dup > 0) throw ApiException.conflict("Ya existe un proveedor con ese documento");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO proveedor (empresa_id, tipo_doc, nro_doc, razon_social, contacto, telefono, email, direccion) "
                        + "VALUES (:e, :t, :n, :r, :c, :tel, :em, :d)")
                .param("e", e).param("t", tipo).param("n", nroDoc.trim()).param("r", razon.trim())
                .param("c", vacio(contacto)).param("tel", vacio(telefono)).param("em", vacio(email)).param("d", vacio(direccion))
                .update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "proveedor", id, null);
        return id;
    }

    @Transactional
    public void actualizarProveedor(long e, long id, String razon, String contacto, String telefono, String email,
                                    String direccion, boolean activo) {
        int n = jdbc.sql("UPDATE proveedor SET razon_social = :r, contacto = :c, telefono = :t, email = :em, direccion = :d, activo = :a "
                        + "WHERE id = :id AND empresa_id = :e")
                .param("r", razon.trim()).param("c", vacio(contacto)).param("t", vacio(telefono)).param("em", vacio(email))
                .param("d", vacio(direccion)).param("a", activo).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Proveedor no encontrado");
        audit.registrar(e, "EDITAR", "proveedor", id, null);
    }

    // ---------------- Cuentas por pagar ----------------

    private static final String SELECT_CP =
            "SELECT cp.id, cp.proveedor_id, p.razon_social AS proveedor, cp.documento, cp.descripcion, cp.fecha_emision, "
          + "cp.fecha_vencimiento, cp.monto, cp.monto_pagado, (cp.monto - cp.monto_pagado) AS saldo, cp.estado, "
          + "(cp.estado IN ('PENDIENTE', 'PARCIAL') AND cp.fecha_vencimiento < CURDATE()) AS vencida "
          + "FROM cuenta_pagar cp JOIN proveedor p ON p.id = cp.proveedor_id ";

    public List<CuentaPagarDto> cuentas(long e, String estado, Long proveedorId, boolean soloVencidas) {
        if (estado != null && !estado.isBlank() && !Set.of("PENDIENTE", "PARCIAL", "PAGADA", "ANULADA").contains(estado)) {
            throw ApiException.badRequest("Estado invalido");
        }
        return jdbc.sql(SELECT_CP + "WHERE cp.empresa_id = :e AND (:es IS NULL OR cp.estado = :es) "
                        + "AND (:p IS NULL OR cp.proveedor_id = :p) "
                        + "AND (:v = 0 OR (cp.estado IN ('PENDIENTE', 'PARCIAL') AND cp.fecha_vencimiento < CURDATE())) "
                        + "ORDER BY cp.fecha_vencimiento, cp.id LIMIT 500")
                .param("e", e).param("es", estado == null || estado.isBlank() ? null : estado).param("p", proveedorId)
                .param("v", soloVencidas ? 1 : 0).query(CuentaPagarDto.class).list();
    }

    public ResumenCxp resumen(long e) {
        return jdbc.sql("SELECT COALESCE(SUM(monto - monto_pagado), 0) AS total_pendiente, "
                        + "COALESCE(SUM(IF(fecha_vencimiento < CURDATE(), monto - monto_pagado, 0)), 0) AS total_vencido, "
                        + "COUNT(*) AS cuentas_abiertas FROM cuenta_pagar WHERE empresa_id = :e AND estado IN ('PENDIENTE', 'PARCIAL')")
                .param("e", e).query(ResumenCxp.class).single();
    }

    @Transactional
    public long crearCuenta(long e, long proveedorId, String documento, String descripcion, LocalDate emision,
                            LocalDate vencimiento, BigDecimal monto) {
        if (monto.signum() <= 0) throw ApiException.badRequest("El monto debe ser mayor a cero");
        if (vencimiento.isBefore(emision)) throw ApiException.badRequest("El vencimiento no puede ser anterior a la emision");
        Integer prov = jdbc.sql("SELECT COUNT(*) FROM proveedor WHERE id = :id AND empresa_id = :e AND activo = 1")
                .param("id", proveedorId).param("e", e).query(Integer.class).single();
        if (prov == null || prov == 0) throw ApiException.badRequest("Proveedor no encontrado o inactivo");
        Integer dup = jdbc.sql("SELECT COUNT(*) FROM cuenta_pagar WHERE empresa_id = :e AND proveedor_id = :p AND documento = :d")
                .param("e", e).param("p", proveedorId).param("d", documento.trim()).query(Integer.class).single();
        if (dup != null && dup > 0) throw ApiException.conflict("Ese documento ya esta registrado para el proveedor");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO cuenta_pagar (empresa_id, proveedor_id, documento, descripcion, fecha_emision, fecha_vencimiento, monto) "
                        + "VALUES (:e, :p, :d, :de, :fe, :fv, :m)")
                .param("e", e).param("p", proveedorId).param("d", documento.trim()).param("de", descripcion.trim())
                .param("fe", emision).param("fv", vencimiento).param("m", monto).update(kh);
        long id = kh.getKey().longValue();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("documento", documento.trim());
        det.put("monto", monto);
        audit.registrar(e, "CREAR", "cuenta_pagar", id, det);
        return id;
    }

    @Transactional
    public void anular(long e, long id) {
        CuentaPagarDto c = cuentaBloqueada(e, id);
        if (c.montoPagado().signum() > 0) throw ApiException.conflict("La cuenta tiene pagos registrados y no se puede anular");
        if ("ANULADA".equals(c.estado())) throw ApiException.conflict("La cuenta ya esta anulada");
        jdbc.sql("UPDATE cuenta_pagar SET estado = 'ANULADA' WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).update();
        audit.registrar(e, "ANULAR", "cuenta_pagar", id, null);
    }

    /** Registra un pago (parcial o total). Con banco, genera el egreso en esa cuenta bancaria. */
    @Transactional
    public Map<String, Object> pagar(long e, long id, BigDecimal monto, String medio, String referencia, Long bancoCuentaId) {
        if (!MEDIOS.contains(medio)) throw ApiException.badRequest("Medio de pago invalido: " + MEDIOS);
        if (monto.signum() <= 0) throw ApiException.badRequest("El monto debe ser mayor a cero");
        CuentaPagarDto c = cuentaBloqueada(e, id);
        if ("ANULADA".equals(c.estado())) throw ApiException.conflict("La cuenta esta anulada");
        if ("PAGADA".equals(c.estado())) throw ApiException.conflict("La cuenta ya esta pagada");
        if (monto.compareTo(c.saldo()) > 0) throw ApiException.badRequest("El monto supera el saldo pendiente (" + c.saldo() + ")");
        if (bancoCuentaId != null) {
            Integer b = jdbc.sql("SELECT COUNT(*) FROM banco_cuenta WHERE id = :id AND empresa_id = :e AND activo = 1")
                    .param("id", bancoCuentaId).param("e", e).query(Integer.class).single();
            if (b == null || b == 0) throw ApiException.badRequest("Cuenta bancaria no encontrada o inactiva");
        }
        long uid = Tenant.user().id();
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO pago_proveedor (empresa_id, cuenta_pagar_id, monto, medio, referencia, banco_cuenta_id, registrado_por) "
                        + "VALUES (:e, :c, :m, :me, :r, :b, :u)")
                .param("e", e).param("c", id).param("m", monto).param("me", medio).param("r", vacio(referencia))
                .param("b", bancoCuentaId).param("u", uid).update(kh);
        long pagoId = kh.getKey().longValue();
        BigDecimal pagado = c.montoPagado().add(monto);
        String estado = pagado.compareTo(c.monto()) >= 0 ? "PAGADA" : "PARCIAL";
        jdbc.sql("UPDATE cuenta_pagar SET monto_pagado = :p, estado = :s WHERE id = :id AND empresa_id = :e")
                .param("p", pagado).param("s", estado).param("id", id).param("e", e).update();
        if (bancoCuentaId != null) {
            jdbc.sql("INSERT INTO banco_movimiento (empresa_id, banco_cuenta_id, fecha, tipo, monto, descripcion, referencia, origen, origen_id, creado_por) "
                            + "VALUES (:e, :b, CURDATE(), 'EGRESO', :m, :d, :r, 'PAGO_PROVEEDOR', :o, :u)")
                    .param("e", e).param("b", bancoCuentaId).param("m", monto)
                    .param("d", "Pago a " + c.proveedor() + " - " + c.documento()).param("r", vacio(referencia))
                    .param("o", pagoId).param("u", uid).update();
        }
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("monto", monto);
        det.put("medio", medio);
        det.put("estado", estado);
        audit.registrar(e, "PAGO", "cuenta_pagar", id, det);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("pagoId", pagoId);
        r.put("estado", estado);
        r.put("saldo", c.monto().subtract(pagado));
        return r;
    }

    private CuentaPagarDto cuentaBloqueada(long e, long id) {
        jdbc.sql("SELECT id FROM cuenta_pagar WHERE id = :id AND empresa_id = :e FOR UPDATE")
                .param("id", id).param("e", e).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Cuenta por pagar no encontrada"));
        return jdbc.sql(SELECT_CP + "WHERE cp.id = :id AND cp.empresa_id = :e")
                .param("id", id).param("e", e).query(CuentaPagarDto.class).single();
    }

    private static void validarDoc(String tipo, String nro) {
        if (!TIPOS_DOC.contains(tipo)) throw ApiException.badRequest("Tipo de documento invalido: " + TIPOS_DOC);
        String n = nro == null ? "" : nro.trim();
        if ("RUC".equals(tipo) && !n.matches("\\d{11}")) throw ApiException.badRequest("El RUC debe tener 11 digitos");
        if (n.isEmpty()) throw ApiException.badRequest("Indique el numero de documento");
    }

    private static String vacio(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
