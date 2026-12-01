package com.premium.erp.rrhh;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Planilla mensual simplificada: remuneracion + asignacion familiar - descuento por faltas = bruto;
 * menos aporte pensionario = neto; EsSalud a cargo del empleador. No incluye (aun) quinta categoria, gratificaciones,
 * CTS ni horas extra: validar el calculo con el contador antes de usarlo como planilla oficial.
 */
@Service
public class PlanillaService {
    private static final BigDecimal CIEN = new BigDecimal("100");
    private static final BigDecimal TREINTA = new BigDecimal("30");

    private final JdbcClient jdbc;
    private final AuditService audit;

    public PlanillaService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record ConfigDto(BigDecimal rmv, BigDecimal asigFamPct, BigDecimal essaludPct) {}
    public record PlanillaDto(Long id, String periodo, String estado, BigDecimal totalBruto, BigDecimal totalDescuentos,
                              BigDecimal totalNeto, BigDecimal totalEssalud, int empleados) {}
    public record DetalleDto(Long empleadoId, String empleado, String nroDoc, String cargo, BigDecimal remuneracion,
                             BigDecimal asignacionFamiliar, int faltas, BigDecimal descuentoFaltas, BigDecimal bruto,
                             BigDecimal descuentoPension, BigDecimal neto, BigDecimal essalud) {}
    public record PlanillaConDetalle(PlanillaDto planilla, List<DetalleDto> detalle) {}
    public record Boleta(String empresa, String periodo, DetalleDto detalle) {}
    private record Base(Long id, BigDecimal remuneracion, boolean asigFam, BigDecimal tasa, int faltas) {}

    private static final String COLS_PLANILLA = "id, periodo, estado, total_bruto, total_descuentos, total_neto, total_essalud, empleados";

    public ConfigDto config(long e) {
        return jdbc.sql("SELECT rmv, asig_fam_pct, essalud_pct FROM rrhh_config WHERE empresa_id = :e").param("e", e)
                .query(ConfigDto.class).optional().orElse(new ConfigDto(new BigDecimal("1130"), BigDecimal.TEN, new BigDecimal("9")));
    }

    @Transactional
    public void guardarConfig(long e, BigDecimal rmv, BigDecimal asigFamPct, BigDecimal essaludPct) {
        if (rmv.signum() <= 0) throw ApiException.badRequest("La RMV debe ser mayor a cero");
        if (asigFamPct.signum() < 0 || asigFamPct.compareTo(CIEN) > 0 || essaludPct.signum() < 0 || essaludPct.compareTo(CIEN) > 0) {
            throw ApiException.badRequest("Los porcentajes deben estar entre 0 y 100");
        }
        jdbc.sql("INSERT INTO rrhh_config (empresa_id, rmv, asig_fam_pct, essalud_pct) VALUES (:e, :r, :a, :s) AS nuevo "
                        + "ON DUPLICATE KEY UPDATE rmv = nuevo.rmv, asig_fam_pct = nuevo.asig_fam_pct, essalud_pct = nuevo.essalud_pct")
                .param("e", e).param("r", rmv).param("a", asigFamPct).param("s", essaludPct).update();
        audit.registrar(e, "CONFIG", "rrhh_config", e, null);
    }

    public List<PlanillaDto> planillas(long e) {
        return jdbc.sql("SELECT " + COLS_PLANILLA + " FROM planilla WHERE empresa_id = :e ORDER BY periodo DESC").param("e", e)
                .query(PlanillaDto.class).list();
    }

    public PlanillaConDetalle planilla(long e, long id) {
        PlanillaDto p = jdbc.sql("SELECT " + COLS_PLANILLA + " FROM planilla WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(PlanillaDto.class).optional()
                .orElseThrow(() -> ApiException.notFound("Planilla no encontrada"));
        return new PlanillaConDetalle(p, detalle(id));
    }

    public Boleta boleta(long e, long planillaId, long empleadoId) {
        PlanillaConDetalle pl = planilla(e, planillaId);
        DetalleDto d = pl.detalle().stream().filter(x -> x.empleadoId().longValue() == empleadoId).findFirst()
                .orElseThrow(() -> ApiException.notFound("El empleado no figura en esta planilla"));
        String empresa = jdbc.sql("SELECT razon_social FROM empresa WHERE id = :e").param("e", e).query(String.class).single();
        return new Boleta(empresa, pl.planilla().periodo(), d);
    }

    /** Genera (o recalcula, si sigue en borrador) la planilla del periodo AAAA-MM. */
    @Transactional
    public PlanillaConDetalle generar(long e, String periodo) {
        YearMonth ym;
        try {
            ym = YearMonth.parse(periodo);
        } catch (DateTimeParseException ex) {
            throw ApiException.badRequest("El periodo debe tener el formato AAAA-MM");
        }
        if (ym.isAfter(YearMonth.now())) throw ApiException.badRequest("No se puede generar la planilla de un mes futuro");
        LocalDate ini = ym.atDay(1), fin = ym.atEndOfMonth();

        PlanillaDto existente = jdbc.sql("SELECT " + COLS_PLANILLA + " FROM planilla WHERE empresa_id = :e AND periodo = :p FOR UPDATE")
                .param("e", e).param("p", ym.toString()).query(PlanillaDto.class).optional().orElse(null);
        long planillaId;
        if (existente == null) {
            KeyHolder kh = new GeneratedKeyHolder();
            jdbc.sql("INSERT INTO planilla (empresa_id, periodo) VALUES (:e, :p)").param("e", e).param("p", ym.toString()).update(kh);
            planillaId = kh.getKey().longValue();
        } else {
            if ("CERRADA".equals(existente.estado())) throw ApiException.conflict("La planilla de " + periodo + " ya esta cerrada");
            planillaId = existente.id();
            jdbc.sql("DELETE FROM planilla_detalle WHERE planilla_id = :p").param("p", planillaId).update();
        }

        ConfigDto cfg = config(e);
        List<Base> base = jdbc.sql("SELECT m.id, k.remuneracion, m.asignacion_familiar AS asig_fam, m.tasa_pension AS tasa, "
                        + "(SELECT COUNT(*) FROM asistencia_empleado a WHERE a.empleado_id = m.id AND a.estado = 'FALTA' AND a.fecha BETWEEN :ini AND :fin) AS faltas "
                        + "FROM empleado m JOIN contrato k ON k.id = (SELECT k2.id FROM contrato k2 WHERE k2.empleado_id = m.id "
                        + "AND k2.fecha_inicio <= :fin AND (k2.fecha_fin IS NULL OR k2.fecha_fin >= :ini) ORDER BY k2.fecha_inicio DESC, k2.id DESC LIMIT 1) "
                        + "WHERE m.empresa_id = :e AND m.fecha_ingreso <= :fin AND (m.fecha_cese IS NULL OR m.fecha_cese >= :ini) ORDER BY m.id")
                .param("ini", ini).param("fin", fin).param("e", e).query(Base.class).list();

        BigDecimal tBruto = BigDecimal.ZERO, tDesc = BigDecimal.ZERO, tNeto = BigDecimal.ZERO, tEss = BigDecimal.ZERO;
        for (Base b : base) {
            BigDecimal rem = b.remuneracion();
            BigDecimal asig = b.asigFam() ? cfg.rmv().multiply(cfg.asigFamPct()).divide(CIEN, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            BigDecimal descFaltas = rem.divide(TREINTA, 10, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(b.faltas()))
                    .setScale(2, RoundingMode.HALF_UP).min(rem);
            BigDecimal bruto = rem.add(asig).subtract(descFaltas);
            BigDecimal pension = bruto.multiply(b.tasa()).divide(CIEN, 2, RoundingMode.HALF_UP);
            BigDecimal neto = bruto.subtract(pension);
            BigDecimal essalud = bruto.multiply(cfg.essaludPct()).divide(CIEN, 2, RoundingMode.HALF_UP);
            jdbc.sql("INSERT INTO planilla_detalle (planilla_id, empleado_id, remuneracion, asignacion_familiar, faltas, descuento_faltas, "
                            + "bruto, descuento_pension, neto, essalud) VALUES (:p, :m, :r, :a, :f, :df, :b, :dp, :n, :es)")
                    .param("p", planillaId).param("m", b.id()).param("r", rem).param("a", asig).param("f", b.faltas()).param("df", descFaltas)
                    .param("b", bruto).param("dp", pension).param("n", neto).param("es", essalud).update();
            tBruto = tBruto.add(bruto);
            tDesc = tDesc.add(descFaltas).add(pension);
            tNeto = tNeto.add(neto);
            tEss = tEss.add(essalud);
        }
        jdbc.sql("UPDATE planilla SET total_bruto = :b, total_descuentos = :d, total_neto = :n, total_essalud = :es, empleados = :c WHERE id = :id")
                .param("b", tBruto).param("d", tDesc).param("n", tNeto).param("es", tEss).param("c", base.size()).param("id", planillaId).update();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("periodo", ym.toString());
        det.put("empleados", base.size());
        audit.registrar(e, "GENERAR", "planilla", planillaId, det);
        return planilla(e, planillaId);
    }

    @Transactional
    public void cerrar(long e, long id) {
        PlanillaDto p = planilla(e, id).planilla();
        if (!"BORRADOR".equals(p.estado())) throw ApiException.conflict("La planilla ya esta cerrada");
        if (p.empleados() == 0) throw ApiException.badRequest("La planilla no tiene empleados");
        jdbc.sql("UPDATE planilla SET estado = 'CERRADA' WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).update();
        audit.registrar(e, "CERRAR", "planilla", id, null);
    }

    @Transactional
    public void eliminar(long e, long id) {
        PlanillaDto p = planilla(e, id).planilla();
        if (!"BORRADOR".equals(p.estado())) throw ApiException.conflict("Solo se puede eliminar una planilla en borrador");
        jdbc.sql("DELETE FROM planilla WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).update();
        audit.registrar(e, "ELIMINAR", "planilla", id, null);
    }

    private List<DetalleDto> detalle(long planillaId) {
        return jdbc.sql("SELECT d.empleado_id, CONCAT_WS(' ', m.apellido_paterno, m.apellido_materno, m.nombres) AS empleado, m.nro_doc, "
                        + "c.nombre AS cargo, d.remuneracion, d.asignacion_familiar, d.faltas, d.descuento_faltas, d.bruto, "
                        + "d.descuento_pension, d.neto, d.essalud FROM planilla_detalle d JOIN empleado m ON m.id = d.empleado_id "
                        + "LEFT JOIN cargo c ON c.id = m.cargo_id WHERE d.planilla_id = :p ORDER BY m.apellido_paterno, m.apellido_materno, m.nombres")
                .param("p", planillaId).query(DetalleDto.class).list();
    }
}
