package com.premium.erp.finanzas;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mora (interes simple por dia de atraso sobre el saldo de cada cuota vencida). La mora se calcula a una fecha de
 * corte y puede "generarse": crea una cuota del concepto MORA por cada cuota vencida (una sola vez por cuota).
 */
@Service
public class MoraService {
    static final String CODIGO_MORA = "MORA";
    private static final BigDecimal CIEN = new BigDecimal("100");

    private final JdbcClient jdbc;
    private final AuditService audit;

    public MoraService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record MoraConfig(BigDecimal tasaDiaria, int diasGracia, boolean activo) {}
    public record MoraItem(Long cuotaId, Long matriculaId, Long alumnoId, String alumno, String descripcion,
                           LocalDate fechaVencimiento, BigDecimal saldo, int diasAtraso, int diasMora, BigDecimal mora,
                           boolean yaGenerada) {}
    public record MoraCalculo(LocalDate corte, List<MoraItem> items, BigDecimal totalMora) {}
    private record FilaCuota(Long cuotaId, Long matriculaId, Long alumnoId, String alumno, String descripcion,
                             LocalDate fechaVencimiento, BigDecimal saldo, boolean yaGenerada) {}

    public MoraConfig config(long e) {
        return jdbc.sql("SELECT tasa_diaria, dias_gracia, activo FROM mora_config WHERE empresa_id = :e")
                .param("e", e).query(MoraConfig.class).optional()
                .orElse(new MoraConfig(BigDecimal.ZERO, 0, false));
    }

    @Transactional
    public void guardarConfig(long e, BigDecimal tasaDiaria, int diasGracia, boolean activo) {
        if (tasaDiaria.signum() < 0 || tasaDiaria.compareTo(new BigDecimal("5")) > 0) {
            throw ApiException.badRequest("La tasa diaria debe estar entre 0 y 5 (porcentaje por dia)");
        }
        if (diasGracia < 0 || diasGracia > 90) throw ApiException.badRequest("Los dias de gracia deben estar entre 0 y 90");
        jdbc.sql("INSERT INTO mora_config (empresa_id, tasa_diaria, dias_gracia, activo) VALUES (:e, :t, :g, :a) AS nuevo "
                        + "ON DUPLICATE KEY UPDATE tasa_diaria = nuevo.tasa_diaria, dias_gracia = nuevo.dias_gracia, activo = nuevo.activo")
                .param("e", e).param("t", tasaDiaria).param("g", diasGracia).param("a", activo).update();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("tasaDiaria", tasaDiaria);
        det.put("diasGracia", diasGracia);
        det.put("activo", activo);
        audit.registrar(e, "CONFIG", "mora_config", e, det);
    }

    /** Mora a la fecha de corte de las cuotas vencidas (todas, o las de un alumno). Solo lectura. */
    public MoraCalculo calcular(long e, Long alumnoId, LocalDate corte) {
        LocalDate fechaCorte = corte == null ? LocalDate.now() : corte;
        MoraConfig cfg = config(e);
        List<MoraItem> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (FilaCuota f : filas(e, alumnoId, fechaCorte)) {
            int atraso = (int) ChronoUnit.DAYS.between(f.fechaVencimiento(), fechaCorte);
            int diasMora = Math.max(0, atraso - cfg.diasGracia());
            BigDecimal mora = cfg.activo()
                    ? f.saldo().multiply(cfg.tasaDiaria()).divide(CIEN).multiply(BigDecimal.valueOf(diasMora)).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            items.add(new MoraItem(f.cuotaId(), f.matriculaId(), f.alumnoId(), f.alumno(), f.descripcion(), f.fechaVencimiento(),
                    f.saldo(), atraso, diasMora, mora, f.yaGenerada()));
            if (!f.yaGenerada()) total = total.add(mora);
        }
        return new MoraCalculo(fechaCorte, items, total);
    }

    /** Crea cuotas de mora (concepto MORA) para las cuotas vencidas que aun no la tienen. Idempotente por cuota. */
    @Transactional
    public Map<String, Object> generar(long e, LocalDate corte) {
        MoraConfig cfg = config(e);
        if (!cfg.activo() || cfg.tasaDiaria().signum() <= 0) {
            throw ApiException.badRequest("Active la mora y defina una tasa diaria mayor a cero antes de generarla");
        }
        LocalDate fechaCorte = corte == null ? LocalDate.now() : corte;
        if (fechaCorte.isAfter(LocalDate.now())) throw ApiException.badRequest("La fecha de corte no puede ser futura");
        MoraCalculo calc = calcular(e, null, fechaCorte);
        jdbc.sql("INSERT IGNORE INTO concepto_pago (empresa_id, codigo, nombre, tipo, monto_defecto) VALUES (:e, :c, 'Mora por atraso', 'OTRO', 0)")
                .param("e", e).param("c", CODIGO_MORA).update();
        long conceptoId = jdbc.sql("SELECT id FROM concepto_pago WHERE empresa_id = :e AND codigo = :c")
                .param("e", e).param("c", CODIGO_MORA).query(Long.class).single();
        int creadas = 0;
        BigDecimal monto = BigDecimal.ZERO;
        for (MoraItem it : calc.items()) {
            if (it.yaGenerada() || it.mora().signum() <= 0) continue;
            creadas += jdbc.sql("INSERT IGNORE INTO cuota (empresa_id, matricula_id, alumno_id, concepto_id, nro, descripcion, "
                            + "fecha_vencimiento, monto) VALUES (:e, :m, :a, :c, :n, :d, :f, :mo)")
                    .param("e", e).param("m", it.matriculaId()).param("a", it.alumnoId()).param("c", conceptoId)
                    .param("n", it.cuotaId().intValue()).param("d", "Mora: " + it.descripcion())
                    .param("f", fechaCorte).param("mo", it.mora()).update();
            monto = monto.add(it.mora());
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("corte", fechaCorte.toString());
        r.put("cuotasMoraCreadas", creadas);
        r.put("montoTotal", monto);
        audit.registrar(e, "GENERAR", "mora", null, r);
        return r;
    }

    private List<FilaCuota> filas(long e, Long alumnoId, LocalDate corte) {
        return jdbc.sql("SELECT c.id AS cuota_id, c.matricula_id, c.alumno_id, "
                        + "CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, c.descripcion, "
                        + "c.fecha_vencimiento, (c.monto - c.descuento - c.monto_pagado) AS saldo, (m.id IS NOT NULL) AS ya_generada "
                        + "FROM cuota c JOIN alumno al ON al.id = c.alumno_id JOIN concepto_pago cp ON cp.id = c.concepto_id "
                        + "LEFT JOIN concepto_pago cm ON cm.empresa_id = c.empresa_id AND cm.codigo = :mora "
                        + "LEFT JOIN cuota m ON m.matricula_id = c.matricula_id AND m.concepto_id = cm.id AND m.nro = c.id "
                        + "WHERE c.empresa_id = :e AND c.estado IN ('PENDIENTE', 'PARCIAL') AND c.fecha_vencimiento < :corte "
                        + "AND cp.codigo <> :mora AND (:a IS NULL OR c.alumno_id = :a) "
                        + "ORDER BY al.apellido_paterno, al.apellido_materno, al.nombres, c.fecha_vencimiento")
                .param("mora", CODIGO_MORA).param("e", e).param("corte", corte).param("a", alumnoId)
                .query(FilaCuota.class).list();
    }
}
