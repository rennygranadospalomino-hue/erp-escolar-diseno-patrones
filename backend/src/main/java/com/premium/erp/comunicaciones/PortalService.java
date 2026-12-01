package com.premium.erp.comunicaciones;

import com.premium.erp.academico.HorarioService;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Portal de apoderados y alumnos: solo lectura de los alumnos vinculados al usuario que inicio sesion. */
@Service
public class PortalService {
    private final JdbcClient jdbc;
    private final AuditService audit;
    private final ComunicacionesService comunicaciones;
    private final HorarioService horarios;

    public PortalService(JdbcClient jdbc, AuditService audit, ComunicacionesService comunicaciones, HorarioService horarios) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.comunicaciones = comunicaciones;
        this.horarios = horarios;
    }

    public record HijoDto(Long alumnoId, String codigo, String alumno, Long matriculaId, Integer anio, String nivel, String grado,
                          String seccion, Long seccionId) {}
    public record NotaDto(Integer anio, String periodo, Integer orden, String curso, BigDecimal nota) {}
    public record AsistenciaDto(LocalDate fecha, String estado, String observacion) {}
    public record DeudaDto(Long cuotaId, String descripcion, LocalDate fechaVencimiento, BigDecimal importe, BigDecimal pagado,
                           BigDecimal saldo, String estado, boolean vencida) {}
    public record PagoDto(Long id, String numero, LocalDateTime fecha, String medio, BigDecimal montoTotal) {}

    /** Alumnos del usuario (como apoderado o como alumno) con su matricula mas reciente. */
    public List<HijoDto> hijos(long e) {
        List<Long> ids = comunicaciones.ctx(e, Tenant.user()).alumnoIds();
        if (ids.isEmpty()) return List.of();
        return jdbc.sql("SELECT a.id AS alumno_id, a.codigo, CONCAT_WS(' ', a.apellido_paterno, a.apellido_materno, a.nombres) AS alumno, "
                        + "m.id AS matricula_id, an.anio, n.nombre AS nivel, g.nombre AS grado, s.nombre AS seccion, s.id AS seccion_id "
                        + "FROM alumno a LEFT JOIN matricula m ON m.alumno_id = a.id AND m.estado = 'MATRICULADO' "
                        + "AND m.anio_escolar_id = (SELECT MAX(m2.anio_escolar_id) FROM matricula m2 WHERE m2.alumno_id = a.id AND m2.estado = 'MATRICULADO') "
                        + "LEFT JOIN anio_escolar an ON an.id = m.anio_escolar_id LEFT JOIN seccion s ON s.id = m.seccion_id "
                        + "LEFT JOIN grado g ON g.id = s.grado_id LEFT JOIN nivel n ON n.id = g.nivel_id "
                        + "WHERE a.empresa_id = :e AND a.id IN (:ids) ORDER BY a.apellido_paterno, a.nombres")
                .param("e", e).param("ids", ids).query(HijoDto.class).list();
    }

    /** Verifica que el alumno pertenezca al usuario; si no, responde 404 para no revelar su existencia. */
    private void exigir(long e, long alumnoId) {
        if (!comunicaciones.ctx(e, Tenant.user()).alumnoIds().contains(alumnoId)) throw ApiException.notFound("Alumno no encontrado");
    }

    public List<NotaDto> notas(long e, long alumnoId) {
        exigir(e, alumnoId);
        return jdbc.sql("SELECT an.anio, p.nombre AS periodo, p.orden, c.nombre AS curso, n.nota "
                        + "FROM nota n JOIN matricula m ON m.id = n.matricula_id JOIN anio_escolar an ON an.id = m.anio_escolar_id "
                        + "JOIN periodo p ON p.id = n.periodo_id JOIN curso_seccion cs ON cs.id = n.curso_seccion_id JOIN curso c ON c.id = cs.curso_id "
                        + "WHERE m.alumno_id = :a AND m.empresa_id = :e ORDER BY an.anio DESC, c.nombre, p.orden")
                .param("a", alumnoId).param("e", e).query(NotaDto.class).list();
    }

    public Map<String, Object> asistencia(long e, long alumnoId, LocalDate desde, LocalDate hasta) {
        exigir(e, alumnoId);
        LocalDate h = hasta != null ? hasta : LocalDate.now();
        LocalDate d = desde != null ? desde : h.minusDays(60);
        List<AsistenciaDto> filas = jdbc.sql("SELECT s.fecha, s.estado, s.observacion FROM asistencia s JOIN matricula m ON m.id = s.matricula_id "
                        + "WHERE m.alumno_id = :a AND m.empresa_id = :e AND s.fecha BETWEEN :d AND :h ORDER BY s.fecha DESC")
                .param("a", alumnoId).param("e", e).param("d", d).param("h", h).query(AsistenciaDto.class).list();
        Map<String, Integer> resumen = new LinkedHashMap<>();
        for (String k : List.of("ASISTIO", "TARDANZA", "FALTA", "JUSTIFICADO")) resumen.put(k, 0);
        filas.forEach(f -> resumen.merge(f.estado(), 1, Integer::sum));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("desde", d);
        r.put("hasta", h);
        r.put("resumen", resumen);
        r.put("detalle", filas);
        return r;
    }

    public Map<String, Object> deudas(long e, long alumnoId) {
        exigir(e, alumnoId);
        List<DeudaDto> l = jdbc.sql("SELECT q.id AS cuota_id, q.descripcion, q.fecha_vencimiento, (q.monto - q.descuento) AS importe, q.monto_pagado AS pagado, "
                        + "(q.monto - q.descuento - q.monto_pagado) AS saldo, q.estado, (q.fecha_vencimiento < CURDATE()) AS vencida "
                        + "FROM cuota q WHERE q.empresa_id = :e AND q.alumno_id = :a AND q.estado IN ('PENDIENTE','PARCIAL') "
                        + "AND q.monto - q.descuento - q.monto_pagado > 0 ORDER BY q.fecha_vencimiento, q.id")
                .param("e", e).param("a", alumnoId).query(DeudaDto.class).list();
        BigDecimal total = l.stream().map(DeudaDto::saldo).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal vencido = l.stream().filter(DeudaDto::vencida).map(DeudaDto::saldo).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("totalPendiente", total);
        r.put("totalVencido", vencido);
        r.put("cuotas", l);
        return r;
    }

    public List<PagoDto> pagos(long e, long alumnoId) {
        exigir(e, alumnoId);
        return jdbc.sql("SELECT id, numero, fecha, medio, monto_total FROM pago WHERE empresa_id = :e AND alumno_id = :a AND estado = 'ACTIVO' "
                        + "ORDER BY fecha DESC LIMIT 100").param("e", e).param("a", alumnoId).query(PagoDto.class).list();
    }

    public List<HorarioService.HorarioDto> horario(long e, long alumnoId) {
        exigir(e, alumnoId);
        return hijos(e).stream().filter(x -> x.alumnoId() == alumnoId && x.seccionId() != null).findFirst()
                .map(x -> horarios.listar(e, x.seccionId(), null)).orElse(List.of());
    }

    /** Da acceso al portal: vincula un usuario (con rol APODERADO o ALUMNO) con un apoderado o un alumno de la empresa. */
    @Transactional
    public void vincular(long e, long usuarioId, Long apoderadoId, Long alumnoId) {
        if ((apoderadoId == null) == (alumnoId == null)) throw ApiException.badRequest("Indique apoderadoId o alumnoId (solo uno)");
        boolean esApoderado = apoderadoId != null;
        String rol = esApoderado ? "APODERADO" : "ALUMNO";
        Integer conRol = jdbc.sql("SELECT COUNT(*) FROM usuario u JOIN usuario_rol ur ON ur.usuario_id = u.id JOIN rol r ON r.id = ur.rol_id "
                        + "WHERE u.id = :u AND u.empresa_id = :e AND u.activo = 1 AND r.codigo = :r")
                .param("u", usuarioId).param("e", e).param("r", rol).query(Integer.class).single();
        if (conRol == null || conRol == 0) throw ApiException.badRequest("El usuario no existe en la empresa o no tiene el rol " + rol);
        String tabla = esApoderado ? "apoderado" : "alumno";
        long destino = esApoderado ? apoderadoId : alumnoId;
        List<Map<String, Object>> f = jdbc.sql("SELECT usuario_id FROM " + tabla + " WHERE id = :id AND empresa_id = :e")
                .param("id", destino).param("e", e).query().listOfRows();
        if (f.isEmpty()) throw ApiException.badRequest("El " + tabla + " indicado no existe");
        Object actual = f.get(0).get("usuario_id");
        if (actual != null && ((Number) actual).longValue() != usuarioId) throw ApiException.conflict("El " + tabla + " ya tiene otro usuario vinculado");
        Integer usado = jdbc.sql("SELECT (SELECT COUNT(*) FROM apoderado WHERE usuario_id = :u AND id <> :x) + (SELECT COUNT(*) FROM alumno WHERE usuario_id = :u AND id <> :x)")
                .param("u", usuarioId).param("x", destino).query(Integer.class).single();
        if (usado != null && usado > 0) throw ApiException.conflict("El usuario ya esta vinculado a otra persona");
        jdbc.sql("UPDATE " + tabla + " SET usuario_id = :u WHERE id = :id AND empresa_id = :e").param("u", usuarioId).param("id", destino).param("e", e).update();
        audit.registrar(e, "VINCULAR", tabla, destino, Map.of("usuarioId", usuarioId));
    }
}
