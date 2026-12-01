package com.premium.erp.academico;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.shared.ApiException;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Horarios de clase: franja (dia + hora) de un curso en una seccion, sin choques de seccion ni de docente. */
@Service
public class HorarioService {
    private final JdbcClient jdbc;
    private final AuditService audit;

    public HorarioService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record HorarioDto(Long id, Long asignacionId, Long seccionId, String nivel, String grado, String seccion,
                             String curso, Long docenteUsuarioId, String docente, int diaSemana,
                             LocalTime horaInicio, LocalTime horaFin, String aula) {}

    private static final String SELECT =
            "SELECT h.id, cs.id AS asignacion_id, cs.seccion_id, n.nombre AS nivel, g.nombre AS grado, s.nombre AS seccion, "
          + "c.nombre AS curso, cs.docente_usuario_id, CONCAT_WS(' ', u.apellidos, u.nombres) AS docente, "
          + "h.dia_semana, h.hora_inicio, h.hora_fin, h.aula "
          + "FROM horario h JOIN curso_seccion cs ON cs.id = h.curso_seccion_id "
          + "JOIN seccion s ON s.id = cs.seccion_id JOIN grado g ON g.id = s.grado_id JOIN nivel n ON n.id = g.nivel_id "
          + "JOIN curso c ON c.id = cs.curso_id LEFT JOIN usuario u ON u.id = cs.docente_usuario_id ";

    /** Horario de una seccion o de un docente (al menos uno de los filtros). */
    public List<HorarioDto> listar(long e, Long seccionId, Long docenteId) {
        return jdbc.sql(SELECT + "WHERE h.empresa_id = :e AND (:s IS NULL OR cs.seccion_id = :s) "
                        + "AND (:d IS NULL OR cs.docente_usuario_id = :d) ORDER BY h.dia_semana, h.hora_inicio, c.nombre")
                .param("e", e).param("s", seccionId).param("d", docenteId).query(HorarioDto.class).list();
    }

    @Transactional
    public long crear(long e, long asignacionId, int dia, LocalTime inicio, LocalTime fin, String aula) {
        if (dia < 1 || dia > 7) throw ApiException.badRequest("El dia debe estar entre 1 (lunes) y 7 (domingo)");
        if (!fin.isAfter(inicio)) throw ApiException.badRequest("La hora de fin debe ser posterior a la de inicio");
        List<Map<String, Object>> filas = jdbc.sql("SELECT seccion_id, docente_usuario_id FROM curso_seccion WHERE id = :id AND empresa_id = :e")
                .param("id", asignacionId).param("e", e).query().listOfRows();
        if (filas.isEmpty()) throw ApiException.badRequest("Asignacion no encontrada");
        Map<String, Object> cs = filas.get(0);
        Long seccionId = ((Number) cs.get("seccion_id")).longValue();
        Long docenteId = cs.get("docente_usuario_id") == null ? null : ((Number) cs.get("docente_usuario_id")).longValue();

        Integer choqueSeccion = jdbc.sql("SELECT COUNT(*) FROM horario h JOIN curso_seccion x ON x.id = h.curso_seccion_id "
                        + "WHERE h.empresa_id = :e AND x.seccion_id = :s AND h.dia_semana = :d "
                        + "AND h.hora_inicio < :fin AND h.hora_fin > :ini")
                .param("e", e).param("s", seccionId).param("d", dia).param("ini", inicio).param("fin", fin)
                .query(Integer.class).single();
        if (choqueSeccion != null && choqueSeccion > 0) throw ApiException.conflict("La seccion ya tiene una clase en esa franja");
        if (docenteId != null) {
            Integer choqueDocente = jdbc.sql("SELECT COUNT(*) FROM horario h JOIN curso_seccion x ON x.id = h.curso_seccion_id "
                            + "WHERE h.empresa_id = :e AND x.docente_usuario_id = :u AND h.dia_semana = :d "
                            + "AND h.hora_inicio < :fin AND h.hora_fin > :ini")
                    .param("e", e).param("u", docenteId).param("d", dia).param("ini", inicio).param("fin", fin)
                    .query(Integer.class).single();
            if (choqueDocente != null && choqueDocente > 0) throw ApiException.conflict("El docente ya tiene una clase en esa franja");
        }
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO horario (empresa_id, curso_seccion_id, dia_semana, hora_inicio, hora_fin, aula) "
                        + "VALUES (:e, :a, :d, :i, :f, :au)")
                .param("e", e).param("a", asignacionId).param("d", dia).param("i", inicio).param("f", fin)
                .param("au", aula == null || aula.isBlank() ? null : aula.trim()).update(kh);
        long id = kh.getKey().longValue();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("asignacionId", asignacionId);
        det.put("dia", dia);
        audit.registrar(e, "CREAR", "horario", id, det);
        return id;
    }

    @Transactional
    public void eliminar(long e, long id) {
        int n = jdbc.sql("DELETE FROM horario WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Horario no encontrado");
        audit.registrar(e, "ELIMINAR", "horario", id, null);
    }
}
