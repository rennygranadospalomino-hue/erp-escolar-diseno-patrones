package com.premium.erp.evaluacion;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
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

@Service
public class EvaluacionService {
    private static final Set<String> ESTADOS_ASISTENCIA = Set.of("ASISTIO", "FALTA", "TARDANZA", "JUSTIFICADO");
    private static final Set<String> ESTADOS_PERIODO = Set.of("ABIERTO", "CERRADO");
    private static final BigDecimal VEINTE = new BigDecimal("20");

    private final JdbcClient jdbc;
    private final AuditService audit;

    public EvaluacionService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ---------- DTOs ----------
    public record PeriodoDto(Long id, Long anioEscolarId, String nombre, int orden, LocalDate fechaInicio,
                             LocalDate fechaFin, String estado) {}
    public record AsignacionDto(Long id, Long seccionId, String nivel, String grado, String seccion, Long cursoId,
                                String curso, Long docenteUsuarioId, String docente) {}
    public record AsistenciaFila(Long matriculaId, String codigo, String alumno, String estado, String observacion) {}
    public record AsistenciaItem(Long matriculaId, String estado, String observacion) {}
    public record ResumenAsistencia(Long matriculaId, String alumno, int asistio, int faltas, int tardanzas, int justificadas) {}
    public record NotaFila(Long matriculaId, String codigo, String alumno, BigDecimal nota) {}
    public record NotaItem(Long matriculaId, BigDecimal nota) {}
    public record LibretaNota(Long periodoId, String periodo, BigDecimal nota) {}
    public record LibretaFila(Long asignacionId, String curso, List<LibretaNota> notas, BigDecimal promedio) {}
    public record LibretaDto(Long matriculaId, String codigo, String alumno, int anio, String nivel, String grado,
                             String seccion, List<LibretaFila> cursos, BigDecimal promedioGeneral) {}

    public record AsignacionInfo(Long id, Long seccionId, Long anioEscolarId) {}
    public record LibretaCab(Long matriculaId, String codigo, String alumno, int anio, String nivel, String grado, String seccion) {}
    public record LibretaRow(Long asignacionId, String curso, Long periodoId, String periodo, BigDecimal nota) {}

    // ---------- Periodos ----------

    public List<PeriodoDto> periodos(long e, Long anioId) {
        return jdbc.sql("SELECT id, anio_escolar_id, nombre, orden, fecha_inicio, fecha_fin, estado FROM periodo "
                        + "WHERE empresa_id = :e AND (:a IS NULL OR anio_escolar_id = :a) ORDER BY anio_escolar_id DESC, orden")
                .param("e", e).param("a", anioId).query(PeriodoDto.class).list();
    }

    @Transactional
    public long crearPeriodo(long e, long anioId, String nombre, int orden, LocalDate ini, LocalDate fin) {
        if (!fin.isAfter(ini)) throw ApiException.badRequest("La fecha de fin debe ser posterior a la de inicio");
        existe("anio_escolar", e, anioId, "Año escolar no encontrado");
        long id = insertar(jdbc.sql("INSERT INTO periodo (empresa_id, anio_escolar_id, nombre, orden, fecha_inicio, fecha_fin) "
                        + "VALUES (:e, :a, :n, :o, :i, :f)")
                .param("e", e).param("a", anioId).param("n", nombre.trim()).param("o", orden).param("i", ini).param("f", fin));
        audit.registrar(e, "CREAR", "periodo", id, null);
        return id;
    }

    @Transactional
    public void estadoPeriodo(long e, long id, String estado) {
        if (!ESTADOS_PERIODO.contains(estado)) throw ApiException.badRequest("Estado invalido: " + ESTADOS_PERIODO);
        int n = jdbc.sql("UPDATE periodo SET estado = :s WHERE id = :id AND empresa_id = :e")
                .param("s", estado).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Periodo no encontrado");
        audit.registrar(e, "ESTADO", "periodo", id, Map.of("estado", estado));
    }

    // ---------- Asignaciones (curso en seccion + docente) ----------

    private static final String SELECT_ASIGNACION =
            "SELECT cs.id, cs.seccion_id, n.nombre AS nivel, g.nombre AS grado, s.nombre AS seccion, cs.curso_id, "
          + "c.nombre AS curso, cs.docente_usuario_id, CONCAT_WS(' ', u.apellidos, u.nombres) AS docente "
          + "FROM curso_seccion cs JOIN seccion s ON s.id = cs.seccion_id JOIN grado g ON g.id = s.grado_id "
          + "JOIN nivel n ON n.id = g.nivel_id JOIN curso c ON c.id = cs.curso_id "
          + "LEFT JOIN usuario u ON u.id = cs.docente_usuario_id ";

    public List<AsignacionDto> asignaciones(long e, Long seccionId) {
        return jdbc.sql(SELECT_ASIGNACION + "WHERE cs.empresa_id = :e AND (:s IS NULL OR cs.seccion_id = :s) "
                        + "ORDER BY n.orden, g.orden, s.nombre, c.nombre")
                .param("e", e).param("s", seccionId).query(AsignacionDto.class).list();
    }

    public List<AsignacionDto> misAsignaciones(long e, long usuarioId) {
        return jdbc.sql(SELECT_ASIGNACION + "WHERE cs.empresa_id = :e AND cs.docente_usuario_id = :u "
                        + "ORDER BY n.orden, g.orden, s.nombre, c.nombre")
                .param("e", e).param("u", usuarioId).query(AsignacionDto.class).list();
    }

    @Transactional
    public long crearAsignacion(long e, long seccionId, long cursoId, Long docenteId) {
        existe("seccion", e, seccionId, "Seccion no encontrada");
        existe("curso", e, cursoId, "Curso no encontrado");
        validarDocente(e, docenteId);
        long id = insertar(jdbc.sql("INSERT INTO curso_seccion (empresa_id, seccion_id, curso_id, docente_usuario_id) "
                        + "VALUES (:e, :s, :c, :d)")
                .param("e", e).param("s", seccionId).param("c", cursoId).param("d", docenteId));
        audit.registrar(e, "CREAR", "curso_seccion", id, null);
        return id;
    }

    @Transactional
    public void cambiarDocente(long e, long id, Long docenteId) {
        validarDocente(e, docenteId);
        int n = jdbc.sql("UPDATE curso_seccion SET docente_usuario_id = :d WHERE id = :id AND empresa_id = :e")
                .param("d", docenteId).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Asignacion no encontrada");
        audit.registrar(e, "EDITAR", "curso_seccion", id, null);
    }

    @Transactional
    public void eliminarAsignacion(long e, long id) {
        int n = jdbc.sql("DELETE FROM curso_seccion WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Asignacion no encontrada");
        audit.registrar(e, "ELIMINAR", "curso_seccion", id, null);
    }

    // ---------- Asistencia ----------

    public List<AsistenciaFila> asistencia(long e, long seccionId, LocalDate fecha) {
        existe("seccion", e, seccionId, "Seccion no encontrada");
        return jdbc.sql("SELECT m.id AS matricula_id, al.codigo, "
                        + "CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, a.estado, a.observacion "
                        + "FROM matricula m JOIN alumno al ON al.id = m.alumno_id "
                        + "LEFT JOIN asistencia a ON a.matricula_id = m.id AND a.fecha = :f "
                        + "WHERE m.seccion_id = :s AND m.empresa_id = :e AND m.estado = 'MATRICULADO' "
                        + "ORDER BY al.apellido_paterno, al.apellido_materno, al.nombres")
                .param("f", fecha).param("s", seccionId).param("e", e).query(AsistenciaFila.class).list();
    }

    @Transactional
    public int guardarAsistencia(long e, long seccionId, LocalDate fecha, List<AsistenciaItem> items) {
        existe("seccion", e, seccionId, "Seccion no encontrada");
        if (fecha.isAfter(LocalDate.now())) throw ApiException.badRequest("No se puede registrar asistencia de una fecha futura");
        exigirDocenteDeSeccion(e, seccionId);
        Set<Long> validas = new HashSet<>(jdbc.sql("SELECT id FROM matricula WHERE seccion_id = :s AND empresa_id = :e AND estado = 'MATRICULADO'")
                .param("s", seccionId).param("e", e).query(Long.class).list());
        AuthUser u = Tenant.user();
        for (AsistenciaItem it : items) {
            if (!ESTADOS_ASISTENCIA.contains(it.estado())) throw ApiException.badRequest("Estado de asistencia invalido: " + ESTADOS_ASISTENCIA);
            if (!validas.contains(it.matriculaId())) throw ApiException.badRequest("La matricula " + it.matriculaId() + " no pertenece a la seccion");
        }
        for (AsistenciaItem it : items) {
            jdbc.sql("INSERT INTO asistencia (empresa_id, matricula_id, fecha, estado, observacion, registrado_por) "
                            + "VALUES (:e, :m, :f, :s, :o, :u) AS nuevo ON DUPLICATE KEY UPDATE estado = nuevo.estado, "
                            + "observacion = nuevo.observacion, registrado_por = nuevo.registrado_por, registrado_en = CURRENT_TIMESTAMP(3)")
                    .param("e", e).param("m", it.matriculaId()).param("f", fecha).param("s", it.estado())
                    .param("o", it.observacion() == null || it.observacion().isBlank() ? null : it.observacion().trim())
                    .param("u", u.id()).update();
        }
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("seccionId", seccionId);
        det.put("fecha", fecha.toString());
        det.put("registros", items.size());
        audit.registrar(e, "ASISTENCIA", "seccion", seccionId, det);
        return items.size();
    }

    public List<ResumenAsistencia> resumenAsistencia(long e, long seccionId, LocalDate desde, LocalDate hasta) {
        existe("seccion", e, seccionId, "Seccion no encontrada");
        if (hasta.isBefore(desde)) throw ApiException.badRequest("El rango de fechas es invalido");
        return jdbc.sql("SELECT m.id AS matricula_id, CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, "
                        + "COALESCE(SUM(a.estado = 'ASISTIO'), 0) AS asistio, COALESCE(SUM(a.estado = 'FALTA'), 0) AS faltas, "
                        + "COALESCE(SUM(a.estado = 'TARDANZA'), 0) AS tardanzas, COALESCE(SUM(a.estado = 'JUSTIFICADO'), 0) AS justificadas "
                        + "FROM matricula m JOIN alumno al ON al.id = m.alumno_id "
                        + "LEFT JOIN asistencia a ON a.matricula_id = m.id AND a.fecha BETWEEN :d AND :h "
                        + "WHERE m.seccion_id = :s AND m.empresa_id = :e AND m.estado = 'MATRICULADO' "
                        + "GROUP BY m.id, al.apellido_paterno, al.apellido_materno, al.nombres "
                        + "ORDER BY al.apellido_paterno, al.apellido_materno, al.nombres")
                .param("d", desde).param("h", hasta).param("s", seccionId).param("e", e)
                .query(ResumenAsistencia.class).list();
    }

    // ---------- Notas ----------

    public List<NotaFila> notas(long e, long asignacionId, long periodoId) {
        asignacion(e, asignacionId);
        existe("periodo", e, periodoId, "Periodo no encontrado");
        return jdbc.sql("SELECT m.id AS matricula_id, al.codigo, "
                        + "CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, n.nota "
                        + "FROM curso_seccion cs JOIN matricula m ON m.seccion_id = cs.seccion_id AND m.estado = 'MATRICULADO' "
                        + "JOIN alumno al ON al.id = m.alumno_id "
                        + "LEFT JOIN nota n ON n.matricula_id = m.id AND n.curso_seccion_id = cs.id AND n.periodo_id = :p "
                        + "WHERE cs.id = :a AND cs.empresa_id = :e "
                        + "ORDER BY al.apellido_paterno, al.apellido_materno, al.nombres")
                .param("p", periodoId).param("a", asignacionId).param("e", e).query(NotaFila.class).list();
    }

    @Transactional
    public int guardarNotas(long e, long asignacionId, long periodoId, List<NotaItem> items) {
        AsignacionInfo a = asignacion(e, asignacionId);
        exigirDocenteDeAsignacion(e, asignacionId);
        PeriodoDto p = jdbc.sql("SELECT id, anio_escolar_id, nombre, orden, fecha_inicio, fecha_fin, estado FROM periodo "
                        + "WHERE id = :id AND empresa_id = :e")
                .param("id", periodoId).param("e", e).query(PeriodoDto.class).optional()
                .orElseThrow(() -> ApiException.badRequest("Periodo no encontrado"));
        if (!"ABIERTO".equals(p.estado())) throw ApiException.badRequest("El periodo esta cerrado");
        if (p.anioEscolarId().longValue() != a.anioEscolarId().longValue()) {
            throw ApiException.badRequest("El periodo no corresponde al año escolar de la seccion");
        }
        Set<Long> validas = new HashSet<>(jdbc.sql("SELECT id FROM matricula WHERE seccion_id = :s AND empresa_id = :e AND estado = 'MATRICULADO'")
                .param("s", a.seccionId()).param("e", e).query(Long.class).list());
        for (NotaItem it : items) {
            if (!validas.contains(it.matriculaId())) throw ApiException.badRequest("La matricula " + it.matriculaId() + " no pertenece a la seccion");
            if (it.nota().compareTo(BigDecimal.ZERO) < 0 || it.nota().compareTo(VEINTE) > 0) {
                throw ApiException.badRequest("La nota debe estar entre 0 y 20");
            }
        }
        long uid = Tenant.user().id();
        for (NotaItem it : items) {
            jdbc.sql("INSERT INTO nota (empresa_id, matricula_id, curso_seccion_id, periodo_id, nota, registrado_por) "
                            + "VALUES (:e, :m, :a, :p, :n, :u) AS nuevo ON DUPLICATE KEY UPDATE nota = nuevo.nota, "
                            + "registrado_por = nuevo.registrado_por, modificado_en = CURRENT_TIMESTAMP(3)")
                    .param("e", e).param("m", it.matriculaId()).param("a", asignacionId).param("p", periodoId)
                    .param("n", it.nota().setScale(2, RoundingMode.HALF_UP)).param("u", uid).update();
        }
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("asignacionId", asignacionId);
        det.put("periodoId", periodoId);
        det.put("registros", items.size());
        audit.registrar(e, "NOTAS", "curso_seccion", asignacionId, det);
        return items.size();
    }

    public LibretaDto libreta(long e, long matriculaId) {
        LibretaCab c = jdbc.sql("SELECT m.id AS matricula_id, al.codigo, CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, "
                        + "a.anio, n.nombre AS nivel, g.nombre AS grado, s.nombre AS seccion "
                        + "FROM matricula m JOIN alumno al ON al.id = m.alumno_id JOIN anio_escolar a ON a.id = m.anio_escolar_id "
                        + "JOIN seccion s ON s.id = m.seccion_id JOIN grado g ON g.id = s.grado_id JOIN nivel n ON n.id = g.nivel_id "
                        + "WHERE m.id = :m AND m.empresa_id = :e")
                .param("m", matriculaId).param("e", e).query(LibretaCab.class).optional()
                .orElseThrow(() -> ApiException.notFound("Matricula no encontrada"));
        List<LibretaRow> filas = jdbc.sql("SELECT cs.id AS asignacion_id, c.nombre AS curso, p.id AS periodo_id, p.nombre AS periodo, n.nota "
                        + "FROM matricula m JOIN curso_seccion cs ON cs.seccion_id = m.seccion_id JOIN curso c ON c.id = cs.curso_id "
                        + "JOIN periodo p ON p.anio_escolar_id = m.anio_escolar_id "
                        + "LEFT JOIN nota n ON n.matricula_id = m.id AND n.curso_seccion_id = cs.id AND n.periodo_id = p.id "
                        + "WHERE m.id = :m AND m.empresa_id = :e ORDER BY c.nombre, p.orden")
                .param("m", matriculaId).param("e", e).query(LibretaRow.class).list();

        Map<Long, List<LibretaRow>> porCurso = new LinkedHashMap<>();
        for (LibretaRow r : filas) porCurso.computeIfAbsent(r.asignacionId(), k -> new ArrayList<>()).add(r);

        List<LibretaFila> cursos = new ArrayList<>();
        List<BigDecimal> promedios = new ArrayList<>();
        for (List<LibretaRow> rows : porCurso.values()) {
            List<LibretaNota> notas = new ArrayList<>();
            List<BigDecimal> validas = new ArrayList<>();
            for (LibretaRow r : rows) {
                notas.add(new LibretaNota(r.periodoId(), r.periodo(), r.nota()));
                if (r.nota() != null) validas.add(r.nota());
            }
            BigDecimal prom = promedio(validas);
            if (prom != null) promedios.add(prom);
            cursos.add(new LibretaFila(rows.get(0).asignacionId(), rows.get(0).curso(), notas, prom));
        }
        return new LibretaDto(c.matriculaId(), c.codigo(), c.alumno(), c.anio(), c.nivel(), c.grado(), c.seccion(),
                cursos, promedio(promedios));
    }

    // ---------- Internos ----------

    private AsignacionInfo asignacion(long e, long id) {
        return jdbc.sql("SELECT cs.id, cs.seccion_id, s.anio_escolar_id FROM curso_seccion cs JOIN seccion s ON s.id = cs.seccion_id "
                        + "WHERE cs.id = :id AND cs.empresa_id = :e")
                .param("id", id).param("e", e).query(AsignacionInfo.class).optional()
                .orElseThrow(() -> ApiException.notFound("Asignacion no encontrada"));
    }

    /** Un usuario que solo es DOCENTE solo puede registrar notas de los cursos que tiene asignados. */
    private void exigirDocenteDeAsignacion(long e, long asignacionId) {
        AuthUser u = Tenant.user();
        if (!esSoloDocente(u)) return;
        Integer n = jdbc.sql("SELECT COUNT(*) FROM curso_seccion WHERE id = :id AND empresa_id = :e AND docente_usuario_id = :u")
                .param("id", asignacionId).param("e", e).param("u", u.id()).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.forbidden("Solo el docente asignado puede registrar notas de este curso");
    }

    /** Un docente solo registra asistencia de secciones donde dicta algun curso. */
    private void exigirDocenteDeSeccion(long e, long seccionId) {
        AuthUser u = Tenant.user();
        if (!esSoloDocente(u)) return;
        Integer n = jdbc.sql("SELECT COUNT(*) FROM curso_seccion WHERE seccion_id = :s AND empresa_id = :e AND docente_usuario_id = :u")
                .param("s", seccionId).param("e", e).param("u", u.id()).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.forbidden("Solo un docente de la seccion puede registrar su asistencia");
    }

    private static boolean esSoloDocente(AuthUser u) {
        Set<String> r = u.roles();
        return !u.esSuperadmin() && r.contains("DOCENTE") && !r.contains("ADMIN_EMPRESA")
                && !r.contains("DIRECTOR") && !r.contains("SECRETARIA");
    }

    private void validarDocente(long e, Long docenteId) {
        if (docenteId == null) return;
        Integer n = jdbc.sql("SELECT COUNT(*) FROM usuario u JOIN usuario_rol ur ON ur.usuario_id = u.id JOIN rol r ON r.id = ur.rol_id "
                        + "WHERE u.id = :id AND u.empresa_id = :e AND u.activo = 1 AND r.codigo = 'DOCENTE'")
                .param("id", docenteId).param("e", e).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.badRequest("El usuario indicado no es un docente activo de la empresa");
    }

    private void existe(String tabla, long e, long id, String mensaje) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM " + tabla + " WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.badRequest(mensaje);
    }

    private static BigDecimal promedio(List<BigDecimal> valores) {
        if (valores.isEmpty()) return null;
        BigDecimal suma = BigDecimal.ZERO;
        for (BigDecimal v : valores) suma = suma.add(v);
        return suma.divide(BigDecimal.valueOf(valores.size()), 2, RoundingMode.HALF_UP);
    }

    private static long insertar(JdbcClient.StatementSpec spec) {
        KeyHolder kh = new GeneratedKeyHolder();
        spec.update(kh);
        return kh.getKey().longValue();
    }
}
