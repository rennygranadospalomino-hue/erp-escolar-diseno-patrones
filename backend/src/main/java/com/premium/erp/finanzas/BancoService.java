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

/** Cuentas bancarias, movimientos y conciliacion (marcar lo que ya aparece en el estado de cuenta del banco). */
@Service
public class BancoService {
    private static final Set<String> TIPOS = Set.of("INGRESO", "EGRESO");

    private final JdbcClient jdbc;
    private final AuditService audit;

    public BancoService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record CuentaDto(Long id, String banco, String numero, String moneda, BigDecimal saldoInicial, boolean activo,
                            BigDecimal saldoLibros, BigDecimal saldoConciliado, int sinConciliar) {}
    public record MovimientoDto(Long id, Long bancoCuentaId, LocalDate fecha, String tipo, BigDecimal monto,
                                String descripcion, String referencia, boolean conciliado, String origen) {}

    public List<CuentaDto> cuentas(long e) {
        return jdbc.sql("SELECT c.id, c.banco, c.numero, c.moneda, c.saldo_inicial, c.activo, "
                        + "c.saldo_inicial + COALESCE(SUM(IF(m.tipo = 'INGRESO', m.monto, -m.monto)), 0) AS saldo_libros, "
                        + "c.saldo_inicial + COALESCE(SUM(IF(m.conciliado = 1, IF(m.tipo = 'INGRESO', m.monto, -m.monto), 0)), 0) AS saldo_conciliado, "
                        + "COALESCE(SUM(m.id IS NOT NULL AND m.conciliado = 0), 0) AS sin_conciliar "
                        + "FROM banco_cuenta c LEFT JOIN banco_movimiento m ON m.banco_cuenta_id = c.id "
                        + "WHERE c.empresa_id = :e GROUP BY c.id, c.banco, c.numero, c.moneda, c.saldo_inicial, c.activo "
                        + "ORDER BY c.banco, c.numero")
                .param("e", e).query(CuentaDto.class).list();
    }

    @Transactional
    public long crearCuenta(long e, String banco, String numero, String moneda, BigDecimal saldoInicial) {
        String mon = moneda == null || moneda.isBlank() ? "PEN" : moneda.trim().toUpperCase();
        if (!mon.matches("[A-Z]{3}")) throw ApiException.badRequest("Moneda invalida (3 letras, p. ej. PEN o USD)");
        Integer dup = jdbc.sql("SELECT COUNT(*) FROM banco_cuenta WHERE empresa_id = :e AND banco = :b AND numero = :n")
                .param("e", e).param("b", banco.trim()).param("n", numero.trim()).query(Integer.class).single();
        if (dup != null && dup > 0) throw ApiException.conflict("Esa cuenta bancaria ya esta registrada");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO banco_cuenta (empresa_id, banco, numero, moneda, saldo_inicial) VALUES (:e, :b, :n, :m, :s)")
                .param("e", e).param("b", banco.trim()).param("n", numero.trim()).param("m", mon)
                .param("s", saldoInicial == null ? BigDecimal.ZERO : saldoInicial).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "banco_cuenta", id, null);
        return id;
    }

    public List<MovimientoDto> movimientos(long e, long cuentaId, LocalDate desde, LocalDate hasta, Boolean conciliado) {
        cuenta(e, cuentaId);
        return jdbc.sql("SELECT id, banco_cuenta_id, fecha, tipo, monto, descripcion, referencia, conciliado, origen "
                        + "FROM banco_movimiento WHERE empresa_id = :e AND banco_cuenta_id = :c "
                        + "AND (:d IS NULL OR fecha >= :d) AND (:h IS NULL OR fecha <= :h) "
                        + "AND (:co IS NULL OR conciliado = :co) ORDER BY fecha DESC, id DESC LIMIT 1000")
                .param("e", e).param("c", cuentaId).param("d", desde).param("h", hasta)
                .param("co", conciliado == null ? null : (conciliado ? 1 : 0)).query(MovimientoDto.class).list();
    }

    @Transactional
    public long registrarMovimiento(long e, long cuentaId, LocalDate fecha, String tipo, BigDecimal monto,
                                    String descripcion, String referencia) {
        if (!TIPOS.contains(tipo)) throw ApiException.badRequest("Tipo invalido: " + TIPOS);
        if (monto.signum() <= 0) throw ApiException.badRequest("El monto debe ser mayor a cero");
        if (fecha.isAfter(LocalDate.now())) throw ApiException.badRequest("La fecha no puede ser futura");
        cuenta(e, cuentaId);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO banco_movimiento (empresa_id, banco_cuenta_id, fecha, tipo, monto, descripcion, referencia, creado_por) "
                        + "VALUES (:e, :c, :f, :t, :m, :d, :r, :u)")
                .param("e", e).param("c", cuentaId).param("f", fecha).param("t", tipo).param("m", monto)
                .param("d", descripcion.trim()).param("r", referencia == null || referencia.isBlank() ? null : referencia.trim())
                .param("u", Tenant.user().id()).update(kh);
        long id = kh.getKey().longValue();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("tipo", tipo);
        det.put("monto", monto);
        audit.registrar(e, "CREAR", "banco_movimiento", id, det);
        return id;
    }

    @Transactional
    public void conciliar(long e, long movimientoId, boolean valor) {
        int n = jdbc.sql("UPDATE banco_movimiento SET conciliado = :v WHERE id = :id AND empresa_id = :e")
                .param("v", valor ? 1 : 0).param("id", movimientoId).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Movimiento no encontrado");
        audit.registrar(e, valor ? "CONCILIAR" : "DESCONCILIAR", "banco_movimiento", movimientoId, null);
    }

    private void cuenta(long e, long id) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM banco_cuenta WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.notFound("Cuenta bancaria no encontrada");
    }
}
