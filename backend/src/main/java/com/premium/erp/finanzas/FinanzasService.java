package com.premium.erp.finanzas;

import com.premium.erp.dominio.Cuota;
import com.premium.erp.dominio.ConceptoCobro;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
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

@Service
public class FinanzasService {
    private static final Set<String> TIPOS = Set.of("MATRICULA", "PENSION", "OTRO");

    private final JdbcClient jdbc;
    private final AuditService audit;

    public FinanzasService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record AlumnoResumen(Long id, String codigo, String nombre) {}
    public record EstadoCuenta(AlumnoResumen alumno, List<Cuota> cuotas, BigDecimal totalPagado,
                               BigDecimal totalPendiente, BigDecimal totalVencido) {}
    public record MorosoDto(Long alumnoId, String codigo, String alumno, int cuotasVencidas, BigDecimal deudaVencida,
                            int diasMaxAtraso, String apoderado, String telefono) {}
    public record CuotaMontos(Long id, BigDecimal monto, BigDecimal montoPagado, String estado) {}

    // ---------------- Conceptos ----------------

    public List<ConceptoCobro> conceptos(long e) {
        return jdbc.sql("SELECT id, codigo, nombre, tipo, monto_defecto, activo FROM concepto_pago WHERE empresa_id = :e ORDER BY tipo, nombre")
                .param("e", e).query(ConceptoCobro.class).list();
    }

    @Transactional
    public long crearConcepto(long e, String codigo, String nombre, String tipo, BigDecimal monto) {
        validarTipo(tipo);
        validarMonto(monto);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO concepto_pago (empresa_id, codigo, nombre, tipo, monto_defecto) VALUES (:e, :c, :n, :t, :m)")
                .param("e", e).param("c", codigo.trim().toUpperCase()).param("n", nombre.trim()).param("t", tipo)
                .param("m", monto).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "concepto_pago", id, null);
        return id;
    }

    @Transactional
    public void actualizarConcepto(long e, long id, String nombre, String tipo, BigDecimal monto, boolean activo) {
        validarTipo(tipo);
        validarMonto(monto);
        int n = jdbc.sql("UPDATE concepto_pago SET nombre = :n, tipo = :t, monto_defecto = :m, activo = :a WHERE id = :id AND empresa_id = :e")
                .param("n", nombre.trim()).param("t", tipo).param("m", monto).param("a", activo).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Concepto no encontrado");
        audit.registrar(e, "EDITAR", "concepto_pago", id, null);
    }

    // ---------------- Cuotas ----------------

    /**
     * Genera cuotas para las matriculas vigentes del año (o de una seccion). Una por mes desde el primer
     * vencimiento. Es idempotente: las que ya existen (matricula + concepto + numero) se omiten.
     */
    @Transactional
    public Map<String, Integer> generarCuotas(long e, long anioId, long conceptoId, Long seccionId, int cantidad,
                                              LocalDate primerVencimiento, BigDecimal montoParam) {
        if (cantidad < 1 || cantidad > 12) throw ApiException.badRequest("La cantidad de cuotas debe estar entre 1 y 12");
        ConceptoCobro c = jdbc.sql("SELECT id, codigo, nombre, tipo, monto_defecto, activo FROM concepto_pago WHERE id = :id AND empresa_id = :e")
                .param("id", conceptoId).param("e", e).query(ConceptoCobro.class).optional()
                .orElseThrow(() -> ApiException.badRequest("Concepto no encontrado"));
        if (!c.activo()) throw ApiException.badRequest("El concepto esta inactivo");
        BigDecimal monto = montoParam != null ? montoParam : c.montoDefecto();
        validarMonto(monto);
        if (monto.signum() == 0) throw ApiException.badRequest("Indique un monto mayor a cero (el concepto no tiene monto por defecto)");
        Integer existeAnio = jdbc.sql("SELECT COUNT(*) FROM anio_escolar WHERE id = :a AND empresa_id = :e")
                .param("a", anioId).param("e", e).query(Integer.class).single();
        if (existeAnio == null || existeAnio == 0) throw ApiException.badRequest("Año escolar no encontrado");

        Integer matriculas = jdbc.sql("SELECT COUNT(*) FROM matricula WHERE empresa_id = :e AND anio_escolar_id = :a "
                        + "AND estado = 'MATRICULADO' AND (:s IS NULL OR seccion_id = :s)")
                .param("e", e).param("a", anioId).param("s", seccionId).query(Integer.class).single();
        int creadas = 0;
        for (int i = 0; i < cantidad; i++) {
            int nro = i + 1;
            String desc = cantidad > 1 ? c.nombre() + " " + nro + "/" + cantidad : c.nombre();
            creadas += jdbc.sql("INSERT IGNORE INTO cuota (empresa_id, matricula_id, alumno_id, concepto_id, nro, descripcion, "
                            + "fecha_vencimiento, monto) "
                            + "SELECT :e, m.id, m.alumno_id, :c, :nro, :d, DATE_ADD(:fv, INTERVAL " + i + " MONTH), :m "
                            + "FROM matricula m WHERE m.empresa_id = :e AND m.anio_escolar_id = :a AND m.estado = 'MATRICULADO' "
                            + "AND (:s IS NULL OR m.seccion_id = :s)")
                    .param("e", e).param("c", conceptoId).param("nro", nro).param("d", desc)
                    .param("fv", primerVencimiento).param("m", monto).param("a", anioId).param("s", seccionId).update();
        }
        int esperadas = (matriculas == null ? 0 : matriculas) * cantidad;
        Map<String, Integer> r = new LinkedHashMap<>();
        r.put("matriculas", matriculas == null ? 0 : matriculas);
        r.put("creadas", creadas);
        r.put("omitidas", esperadas - creadas);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("conceptoId", conceptoId);
        det.put("anioId", anioId);
        det.put("creadas", creadas);
        audit.registrar(e, "GENERAR", "cuota", null, det);
        return r;
    }

    private static final String SELECT_CUOTA =
            "SELECT c.id, c.matricula_id, c.alumno_id, CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, "
          + "al.codigo AS alumno_codigo, cp.nombre AS concepto, c.nro, c.descripcion, c.fecha_vencimiento, c.monto, c.descuento, "
          + "c.monto_pagado, (c.monto - c.descuento - c.monto_pagado) AS saldo, c.estado, "
          + "(c.estado IN ('PENDIENTE','PARCIAL') AND c.fecha_vencimiento < CURDATE()) AS vencida "
          + "FROM cuota c JOIN alumno al ON al.id = c.alumno_id JOIN concepto_pago cp ON cp.id = c.concepto_id "
          + "JOIN matricula m ON m.id = c.matricula_id ";

    public List<Cuota> cuotas(long e, Long alumnoId, Long matriculaId, Long anioId, String estado, boolean soloVencidas) {
        return jdbc.sql(SELECT_CUOTA + "WHERE c.empresa_id = :e AND (:al IS NULL OR c.alumno_id = :al) "
                        + "AND (:m IS NULL OR c.matricula_id = :m) AND (:a IS NULL OR m.anio_escolar_id = :a) "
                        + "AND (:es IS NULL OR c.estado = :es) "
                        + "AND (:v = 0 OR (c.estado IN ('PENDIENTE','PARCIAL') AND c.fecha_vencimiento < CURDATE())) "
                        + "ORDER BY al.apellido_paterno, al.apellido_materno, al.nombres, c.fecha_vencimiento, c.id LIMIT 1000")
                .param("e", e).param("al", alumnoId).param("m", matriculaId).param("a", anioId)
                .param("es", estado == null || estado.isBlank() ? null : estado).param("v", soloVencidas ? 1 : 0)
                .query(Cuota.class).list();
    }

    public EstadoCuenta estadoCuenta(long e, long alumnoId) {
        AlumnoResumen a = jdbc.sql("SELECT id, codigo, CONCAT_WS(' ', apellido_paterno, apellido_materno, nombres) AS nombre "
                        + "FROM alumno WHERE id = :id AND empresa_id = :e")
                .param("id", alumnoId).param("e", e).query(AlumnoResumen.class).optional()
                .orElseThrow(() -> ApiException.notFound("Alumno no encontrado"));
        List<Cuota> cuotas = cuotas(e, alumnoId, null, null, null, false);
        BigDecimal pagado = BigDecimal.ZERO, pendiente = BigDecimal.ZERO, vencido = BigDecimal.ZERO;
        for (Cuota c : cuotas) {
            if ("ANULADA".equals(c.estado())) continue;
            pagado = pagado.add(c.montoPagado());
            if ("PENDIENTE".equals(c.estado()) || "PARCIAL".equals(c.estado())) {
                pendiente = pendiente.add(c.saldo());
                if (c.vencida()) vencido = vencido.add(c.saldo());
            }
        }
        return new EstadoCuenta(a, cuotas, pagado, pendiente, vencido);
    }

    public List<MorosoDto> morosidad(long e) {
        return jdbc.sql("SELECT c.alumno_id, al.codigo, CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, "
                        + "COUNT(*) AS cuotas_vencidas, SUM(c.monto - c.descuento - c.monto_pagado) AS deuda_vencida, "
                        + "MAX(DATEDIFF(CURDATE(), c.fecha_vencimiento)) AS dias_max_atraso, "
                        + "(SELECT CONCAT_WS(' ', ap.nombres, ap.apellido_paterno) FROM alumno_apoderado aa JOIN apoderado ap ON ap.id = aa.apoderado_id "
                        + "  WHERE aa.alumno_id = c.alumno_id ORDER BY aa.es_principal DESC, aa.apoderado_id LIMIT 1) AS apoderado, "
                        + "(SELECT ap.telefono FROM alumno_apoderado aa JOIN apoderado ap ON ap.id = aa.apoderado_id "
                        + "  WHERE aa.alumno_id = c.alumno_id ORDER BY aa.es_principal DESC, aa.apoderado_id LIMIT 1) AS telefono "
                        + "FROM cuota c JOIN alumno al ON al.id = c.alumno_id "
                        + "WHERE c.empresa_id = :e AND c.estado IN ('PENDIENTE','PARCIAL') AND c.fecha_vencimiento < CURDATE() "
                        + "GROUP BY c.alumno_id, al.codigo, al.apellido_paterno, al.apellido_materno, al.nombres "
                        + "ORDER BY deuda_vencida DESC")
                .param("e", e).query(MorosoDto.class).list();
    }

    /** Descuento o beca sobre una cuota. Con descuento total la cuota queda PAGADA sin cobro. */
    @Transactional
    public void aplicarDescuento(long e, long id, BigDecimal descuento, String motivo) {
        validarMonto(descuento);
        CuotaMontos c = jdbc.sql("SELECT id, monto, monto_pagado, estado FROM cuota WHERE id = :id AND empresa_id = :e FOR UPDATE")
                .param("id", id).param("e", e).query(CuotaMontos.class).optional()
                .orElseThrow(() -> ApiException.notFound("Cuota no encontrada"));
        if ("ANULADA".equals(c.estado())) throw ApiException.badRequest("La cuota esta anulada");
        if (descuento.compareTo(c.monto()) > 0) throw ApiException.badRequest("El descuento no puede superar el monto de la cuota");
        if (c.monto().subtract(descuento).compareTo(c.montoPagado()) < 0) {
            throw ApiException.badRequest("El descuento deja la cuota por debajo de lo ya pagado (" + c.montoPagado() + ")");
        }
        jdbc.sql("UPDATE cuota SET descuento = :d, motivo_descuento = :mo, "
                        + "estado = IF(monto_pagado >= monto - :d, 'PAGADA', IF(monto_pagado > 0, 'PARCIAL', 'PENDIENTE')) WHERE id = :id")
                .param("d", descuento).param("mo", motivo == null || motivo.isBlank() ? null : motivo.trim()).param("id", id).update();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("descuento", descuento);
        det.put("motivo", motivo);
        audit.registrar(e, "DESCUENTO", "cuota", id, det);
    }

    @Transactional
    public void anularCuota(long e, long id) {
        CuotaMontos c = jdbc.sql("SELECT id, monto, monto_pagado, estado FROM cuota WHERE id = :id AND empresa_id = :e FOR UPDATE")
                .param("id", id).param("e", e).query(CuotaMontos.class).optional()
                .orElseThrow(() -> ApiException.notFound("Cuota no encontrada"));
        if ("ANULADA".equals(c.estado())) throw ApiException.badRequest("La cuota ya esta anulada");
        if (c.montoPagado().signum() > 0) throw ApiException.conflict("La cuota tiene pagos aplicados; anule primero esos pagos");
        jdbc.sql("UPDATE cuota SET estado = 'ANULADA' WHERE id = :id").param("id", id).update();
        audit.registrar(e, "ANULAR", "cuota", id, null);
    }

    /** Deuda vencida del alumno (para validar la matricula). */
    public BigDecimal deudaVencida(long e, long alumnoId) {
        BigDecimal d = jdbc.sql("SELECT COALESCE(SUM(monto - descuento - monto_pagado), 0) FROM cuota "
                        + "WHERE empresa_id = :e AND alumno_id = :a AND estado IN ('PENDIENTE','PARCIAL') AND fecha_vencimiento < CURDATE()")
                .param("e", e).param("a", alumnoId).query(BigDecimal.class).single();
        return d.setScale(2, RoundingMode.HALF_UP);
    }

    private static void validarTipo(String tipo) {
        if (!TIPOS.contains(tipo)) throw ApiException.badRequest("Tipo invalido: " + TIPOS);
    }

    private static void validarMonto(BigDecimal m) {
        if (m == null || m.signum() < 0) throw ApiException.badRequest("El monto no puede ser negativo");
        if (m.compareTo(new BigDecimal("99999999")) > 0) throw ApiException.badRequest("Monto demasiado grande");
    }
}
