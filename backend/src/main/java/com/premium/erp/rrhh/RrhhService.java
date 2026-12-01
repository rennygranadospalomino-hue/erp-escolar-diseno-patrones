package com.premium.erp.rrhh;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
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

/** Personal: cargos, empleados, contratos, asistencia y ausencias (vacaciones, licencias, permisos). */
@Service
public class RrhhService {
    private static final Set<String> TIPOS_DOC = Set.of("DNI", "CE", "PASAPORTE", "OTRO");
    private static final Set<String> TIPOS_PERSONAL = Set.of("DOCENTE", "ADMINISTRATIVO", "APOYO");
    private static final Set<String> SISTEMAS = Set.of("ONP", "AFP", "NINGUNO");
    private static final Set<String> TIPOS_CONTRATO = Set.of("INDEFINIDO", "PLAZO_FIJO", "PART_TIME", "LOCACION");
    private static final Set<String> ESTADOS_ASISTENCIA = Set.of("ASISTIO", "FALTA", "TARDANZA", "PERMISO", "VACACIONES");
    private static final Set<String> TIPOS_AUSENCIA = Set.of("VACACIONES", "LICENCIA", "PERMISO");
    static final int DIAS_VACACIONES_ANUALES = 30;

    private final JdbcClient jdbc;
    private final AuditService audit;

    public RrhhService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record CargoDto(Long id, String nombre, boolean activo) {}
    public record EmpleadoDto(Long id, String tipoDoc, String nroDoc, String nombres, String apellidoPaterno,
                              String apellidoMaterno, String email, String telefono, Long cargoId, String cargo,
                              String tipoPersonal, LocalDate fechaIngreso, String sistemaPension, BigDecimal tasaPension,
                              boolean asignacionFamiliar, String estado, LocalDate fechaCese, BigDecimal remuneracion) {}
    public record ContratoDto(Long id, Long empleadoId, String tipo, LocalDate fechaInicio, LocalDate fechaFin,
                              BigDecimal remuneracion, String estado) {}
    public record AsistenciaFila(Long empleadoId, String empleado, String estado, LocalTime horaEntrada,
                                 LocalTime horaSalida, String observacion) {}
    public record AsistenciaItem(Long empleadoId, String estado, LocalTime horaEntrada, LocalTime horaSalida, String observacion) {}
    public record AusenciaDto(Long id, Long empleadoId, String empleado, String tipo, LocalDate fechaInicio,
                              LocalDate fechaFin, int dias, String motivo, String estado) {}
    public record SaldoVacaciones(int anio, int derecho, int aprobados, int pendientesDeAprobar, int saldo) {}

    // ---------------- Cargos ----------------

    public List<CargoDto> cargos(long e) {
        return jdbc.sql("SELECT id, nombre, activo FROM cargo WHERE empresa_id = :e ORDER BY nombre").param("e", e)
                .query(CargoDto.class).list();
    }

    @Transactional
    public long crearCargo(long e, String nombre) {
        Integer dup = jdbc.sql("SELECT COUNT(*) FROM cargo WHERE empresa_id = :e AND nombre = :n")
                .param("e", e).param("n", nombre.trim()).query(Integer.class).single();
        if (dup != null && dup > 0) throw ApiException.conflict("Ya existe ese cargo");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO cargo (empresa_id, nombre) VALUES (:e, :n)").param("e", e).param("n", nombre.trim()).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "cargo", id, null);
        return id;
    }

    // ---------------- Empleados ----------------

    private static final String SELECT_EMP =
            "SELECT m.id, m.tipo_doc, m.nro_doc, m.nombres, m.apellido_paterno, m.apellido_materno, m.email, m.telefono, "
          + "m.cargo_id, c.nombre AS cargo, m.tipo_personal, m.fecha_ingreso, m.sistema_pension, m.tasa_pension, "
          + "m.asignacion_familiar, m.estado, m.fecha_cese, k.remuneracion "
          + "FROM empleado m LEFT JOIN cargo c ON c.id = m.cargo_id "
          + "LEFT JOIN contrato k ON k.empleado_id = m.id AND k.estado = 'VIGENTE' ";

    public List<EmpleadoDto> empleados(long e, String q, String estado) {
        String like = q == null || q.isBlank() ? null : "%" + q.trim() + "%";
        return jdbc.sql(SELECT_EMP + "WHERE m.empresa_id = :e AND (:q IS NULL OR CONCAT_WS(' ', m.apellido_paterno, m.apellido_materno, m.nombres, m.nro_doc) LIKE :q) "
                        + "AND (:s IS NULL OR m.estado = :s) ORDER BY m.apellido_paterno, m.apellido_materno, m.nombres LIMIT 500")
                .param("e", e).param("q", like).param("s", estado == null || estado.isBlank() ? null : estado)
                .query(EmpleadoDto.class).list();
    }

    public EmpleadoDto empleado(long e, long id) {
        return jdbc.sql(SELECT_EMP + "WHERE m.id = :id AND m.empresa_id = :e").param("id", id).param("e", e)
                .query(EmpleadoDto.class).optional().orElseThrow(() -> ApiException.notFound("Empleado no encontrado"));
    }

    @Transactional
    public long crearEmpleado(long e, String tipoDoc, String nroDoc, String nombres, String apPaterno, String apMaterno,
                              String email, String telefono, Long cargoId, String tipoPersonal, LocalDate ingreso,
                              String sistemaPension, BigDecimal tasaPension, boolean asigFamiliar) {
        String tipo = tipoDoc == null || tipoDoc.isBlank() ? "DNI" : tipoDoc.trim().toUpperCase();
        if (!TIPOS_DOC.contains(tipo)) throw ApiException.badRequest("Tipo de documento invalido: " + TIPOS_DOC);
        if ("DNI".equals(tipo) && !nroDoc.trim().matches("\\d{8}")) throw ApiException.badRequest("El DNI debe tener 8 digitos");
        if (!TIPOS_PERSONAL.contains(tipoPersonal)) throw ApiException.badRequest("Tipo de personal invalido: " + TIPOS_PERSONAL);
        String sistema = sistemaPension == null || sistemaPension.isBlank() ? "ONP" : sistemaPension;
        if (!SISTEMAS.contains(sistema)) throw ApiException.badRequest("Sistema de pension invalido: " + SISTEMAS);
        BigDecimal tasa = "NINGUNO".equals(sistema) ? BigDecimal.ZERO
                : tasaPension != null ? tasaPension : ("ONP".equals(sistema) ? new BigDecimal("13") : new BigDecimal("12"));
        if (tasa.signum() < 0 || tasa.compareTo(new BigDecimal("30")) > 0) throw ApiException.badRequest("La tasa de pension debe estar entre 0 y 30");
        if (ingreso.isAfter(LocalDate.now())) throw ApiException.badRequest("La fecha de ingreso no puede ser futura");
        if (cargoId != null) existe("cargo", e, cargoId, "Cargo no encontrado");
        Integer dup = jdbc.sql("SELECT COUNT(*) FROM empleado WHERE empresa_id = :e AND tipo_doc = :t AND nro_doc = :n")
                .param("e", e).param("t", tipo).param("n", nroDoc.trim()).query(Integer.class).single();
        if (dup != null && dup > 0) throw ApiException.conflict("Ya existe un empleado con ese documento");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO empleado (empresa_id, tipo_doc, nro_doc, nombres, apellido_paterno, apellido_materno, email, telefono, "
                        + "cargo_id, tipo_personal, fecha_ingreso, sistema_pension, tasa_pension, asignacion_familiar) "
                        + "VALUES (:e, :t, :n, :no, :ap, :am, :em, :te, :c, :tp, :fi, :sp, :tp2, :af)")
                .param("e", e).param("t", tipo).param("n", nroDoc.trim()).param("no", nombres.trim()).param("ap", apPaterno.trim())
                .param("am", vacio(apMaterno)).param("em", vacio(email)).param("te", vacio(telefono)).param("c", cargoId)
                .param("tp", tipoPersonal).param("fi", ingreso).param("sp", sistema).param("tp2", tasa).param("af", asigFamiliar)
                .update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "empleado", id, null);
        return id;
    }

    @Transactional
    public void cesar(long e, long id, LocalDate fecha) {
        EmpleadoDto emp = empleado(e, id);
        if (!"ACTIVO".equals(emp.estado())) throw ApiException.conflict("El empleado ya esta cesado");
        if (fecha.isBefore(emp.fechaIngreso())) throw ApiException.badRequest("La fecha de cese no puede ser anterior al ingreso");
        jdbc.sql("UPDATE empleado SET estado = 'CESADO', fecha_cese = :f WHERE id = :id AND empresa_id = :e")
                .param("f", fecha).param("id", id).param("e", e).update();
        jdbc.sql("UPDATE contrato SET estado = 'FINALIZADO', fecha_fin = :f WHERE empleado_id = :id AND empresa_id = :e AND estado = 'VIGENTE'")
                .param("f", fecha).param("id", id).param("e", e).update();
        audit.registrar(e, "CESE", "empleado", id, Map.of("fecha", fecha.toString()));
    }

    // ---------------- Contratos ----------------

    public List<ContratoDto> contratos(long e, long empleadoId) {
        empleado(e, empleadoId);
        return jdbc.sql("SELECT id, empleado_id, tipo, fecha_inicio, fecha_fin, remuneracion, estado FROM contrato "
                        + "WHERE empresa_id = :e AND empleado_id = :m ORDER BY fecha_inicio DESC, id DESC")
                .param("e", e).param("m", empleadoId).query(ContratoDto.class).list();
    }

    /** Crea un contrato vigente; el vigente anterior se finaliza el dia previo al inicio del nuevo. */
    @Transactional
    public long crearContrato(long e, long empleadoId, String tipo, LocalDate inicio, LocalDate fin, BigDecimal remuneracion) {
        if (!TIPOS_CONTRATO.contains(tipo)) throw ApiException.badRequest("Tipo de contrato invalido: " + TIPOS_CONTRATO);
        if (remuneracion == null || remuneracion.signum() <= 0) throw ApiException.badRequest("La remuneracion debe ser mayor a cero");
        if (fin != null && !fin.isAfter(inicio)) throw ApiException.badRequest("El fin del contrato debe ser posterior al inicio");
        EmpleadoDto emp = empleado(e, empleadoId);
        if (!"ACTIVO".equals(emp.estado())) throw ApiException.conflict("El empleado esta cesado");
        List<ContratoDto> vig = jdbc.sql("SELECT id, empleado_id, tipo, fecha_inicio, fecha_fin, remuneracion, estado FROM contrato "
                        + "WHERE empleado_id = :m AND empresa_id = :e AND estado = 'VIGENTE' FOR UPDATE")
                .param("m", empleadoId).param("e", e).query(ContratoDto.class).list();
        for (ContratoDto c : vig) {
            if (!inicio.isAfter(c.fechaInicio())) throw ApiException.badRequest("El nuevo contrato debe iniciar despues del vigente (" + c.fechaInicio() + ")");
            jdbc.sql("UPDATE contrato SET estado = 'FINALIZADO', fecha_fin = DATE_SUB(:i, INTERVAL 1 DAY) WHERE id = :id")
                    .param("i", inicio).param("id", c.id()).update();
        }
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO contrato (empresa_id, empleado_id, tipo, fecha_inicio, fecha_fin, remuneracion) VALUES (:e, :m, :t, :i, :f, :r)")
                .param("e", e).param("m", empleadoId).param("t", tipo).param("i", inicio).param("f", fin).param("r", remuneracion).update(kh);
        long id = kh.getKey().longValue();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("empleadoId", empleadoId);
        det.put("tipo", tipo);
        audit.registrar(e, "CREAR", "contrato", id, det);
        return id;
    }

    // ---------------- Asistencia del personal ----------------

    public List<AsistenciaFila> asistencia(long e, LocalDate fecha) {
        return jdbc.sql("SELECT m.id AS empleado_id, CONCAT_WS(' ', m.apellido_paterno, m.apellido_materno, m.nombres) AS empleado, "
                        + "a.estado, a.hora_entrada, a.hora_salida, a.observacion FROM empleado m "
                        + "LEFT JOIN asistencia_empleado a ON a.empleado_id = m.id AND a.fecha = :f "
                        + "WHERE m.empresa_id = :e AND m.estado = 'ACTIVO' AND m.fecha_ingreso <= :f ORDER BY m.apellido_paterno, m.apellido_materno, m.nombres")
                .param("f", fecha).param("e", e).query(AsistenciaFila.class).list();
    }

    @Transactional
    public int guardarAsistencia(long e, LocalDate fecha, List<AsistenciaItem> items) {
        if (fecha.isAfter(LocalDate.now())) throw ApiException.badRequest("No se puede registrar asistencia de una fecha futura");
        Set<Long> validos = new HashSet<>(jdbc.sql("SELECT id FROM empleado WHERE empresa_id = :e AND estado = 'ACTIVO'")
                .param("e", e).query(Long.class).list());
        for (AsistenciaItem it : items) {
            if (!ESTADOS_ASISTENCIA.contains(it.estado())) throw ApiException.badRequest("Estado de asistencia invalido: " + ESTADOS_ASISTENCIA);
            if (!validos.contains(it.empleadoId())) throw ApiException.badRequest("El empleado " + it.empleadoId() + " no existe o esta cesado");
            if (it.horaEntrada() != null && it.horaSalida() != null && !it.horaSalida().isAfter(it.horaEntrada())) {
                throw ApiException.badRequest("La hora de salida debe ser posterior a la de entrada");
            }
        }
        long uid = Tenant.user().id();
        for (AsistenciaItem it : items) {
            jdbc.sql("INSERT INTO asistencia_empleado (empresa_id, empleado_id, fecha, estado, hora_entrada, hora_salida, observacion, registrado_por) "
                            + "VALUES (:e, :m, :f, :s, :he, :hs, :o, :u) AS nuevo ON DUPLICATE KEY UPDATE estado = nuevo.estado, "
                            + "hora_entrada = nuevo.hora_entrada, hora_salida = nuevo.hora_salida, observacion = nuevo.observacion, registrado_por = nuevo.registrado_por")
                    .param("e", e).param("m", it.empleadoId()).param("f", fecha).param("s", it.estado()).param("he", it.horaEntrada())
                    .param("hs", it.horaSalida()).param("o", vacio(it.observacion())).param("u", uid).update();
        }
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("fecha", fecha.toString());
        det.put("registros", items.size());
        audit.registrar(e, "ASISTENCIA", "empleado", null, det);
        return items.size();
    }

    // ---------------- Ausencias ----------------

    public List<AusenciaDto> ausencias(long e, String estado, Long empleadoId) {
        return jdbc.sql("SELECT a.id, a.empleado_id, CONCAT_WS(' ', m.apellido_paterno, m.apellido_materno, m.nombres) AS empleado, "
                        + "a.tipo, a.fecha_inicio, a.fecha_fin, a.dias, a.motivo, a.estado FROM ausencia a JOIN empleado m ON m.id = a.empleado_id "
                        + "WHERE a.empresa_id = :e AND (:s IS NULL OR a.estado = :s) AND (:m IS NULL OR a.empleado_id = :m) "
                        + "ORDER BY a.fecha_inicio DESC, a.id DESC LIMIT 500")
                .param("e", e).param("s", estado == null || estado.isBlank() ? null : estado).param("m", empleadoId)
                .query(AusenciaDto.class).list();
    }

    @Transactional
    public long solicitarAusencia(long e, long empleadoId, String tipo, LocalDate inicio, LocalDate fin, String motivo) {
        if (!TIPOS_AUSENCIA.contains(tipo)) throw ApiException.badRequest("Tipo invalido: " + TIPOS_AUSENCIA);
        if (fin.isBefore(inicio)) throw ApiException.badRequest("La fecha de fin no puede ser anterior a la de inicio");
        EmpleadoDto emp = empleado(e, empleadoId);
        if (!"ACTIVO".equals(emp.estado())) throw ApiException.conflict("El empleado esta cesado");
        Integer choque = jdbc.sql("SELECT COUNT(*) FROM ausencia WHERE empleado_id = :m AND estado IN ('SOLICITADA', 'APROBADA') "
                        + "AND fecha_inicio <= :f AND fecha_fin >= :i")
                .param("m", empleadoId).param("f", fin).param("i", inicio).query(Integer.class).single();
        if (choque != null && choque > 0) throw ApiException.conflict("Ya hay una ausencia solicitada o aprobada en esas fechas");
        int dias = (int) ChronoUnit.DAYS.between(inicio, fin) + 1;
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO ausencia (empresa_id, empleado_id, tipo, fecha_inicio, fecha_fin, dias, motivo) VALUES (:e, :m, :t, :i, :f, :d, :mo)")
                .param("e", e).param("m", empleadoId).param("t", tipo).param("i", inicio).param("f", fin).param("d", dias)
                .param("mo", vacio(motivo)).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "SOLICITAR", "ausencia", id, null);
        return id;
    }

    @Transactional
    public void resolverAusencia(long e, long id, boolean aprobar) {
        AusenciaDto a = jdbc.sql("SELECT a.id, a.empleado_id, '' AS empleado, a.tipo, a.fecha_inicio, a.fecha_fin, a.dias, a.motivo, a.estado "
                        + "FROM ausencia a WHERE a.id = :id AND a.empresa_id = :e FOR UPDATE")
                .param("id", id).param("e", e).query(AusenciaDto.class).optional()
                .orElseThrow(() -> ApiException.notFound("Ausencia no encontrada"));
        if (!"SOLICITADA".equals(a.estado())) throw ApiException.conflict("La solicitud ya fue resuelta");
        if (aprobar && "VACACIONES".equals(a.tipo())) {
            SaldoVacaciones s = saldoVacaciones(e, a.empleadoId(), a.fechaInicio().getYear());
            if (a.dias() > s.saldo()) throw ApiException.badRequest("Saldo de vacaciones insuficiente (" + s.saldo() + " dias)");
        }
        jdbc.sql("UPDATE ausencia SET estado = :s, resuelto_por = :u, resuelto_en = NOW(3) WHERE id = :id")
                .param("s", aprobar ? "APROBADA" : "RECHAZADA").param("u", Tenant.user().id()).param("id", id).update();
        audit.registrar(e, aprobar ? "APROBAR" : "RECHAZAR", "ausencia", id, null);
    }

    /** Derecho anual simplificado de 30 dias (a revisar segun el regimen laboral de cada trabajador). */
    public SaldoVacaciones saldoVacaciones(long e, long empleadoId, int anio) {
        empleado(e, empleadoId);
        Map<String, Object> r = jdbc.sql("SELECT COALESCE(SUM(IF(estado = 'APROBADA', dias, 0)), 0) AS aprobados, "
                        + "COALESCE(SUM(IF(estado = 'SOLICITADA', dias, 0)), 0) AS pendientes FROM ausencia "
                        + "WHERE empresa_id = :e AND empleado_id = :m AND tipo = 'VACACIONES' AND YEAR(fecha_inicio) = :a")
                .param("e", e).param("m", empleadoId).param("a", anio).query().singleRow();
        int aprobados = ((Number) r.get("aprobados")).intValue(), pendientes = ((Number) r.get("pendientes")).intValue();
        return new SaldoVacaciones(anio, DIAS_VACACIONES_ANUALES, aprobados, pendientes, DIAS_VACACIONES_ANUALES - aprobados);
    }

    // ---------------- Internos ----------------

    private void existe(String tabla, long e, long id, String mensaje) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM " + tabla + " WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e)
                .query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.badRequest(mensaje);
    }

    private static String vacio(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
