package com.premium.erp.matricula.repository;

import com.premium.erp.dominio.Matricula;
import java.util.List;
import com.premium.erp.shared.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcMatriculaRepository implements MatriculaRepository {
    private final JdbcClient jdbc;

    public JdbcMatriculaRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    private static final String SELECT_MATRICULA =
            "SELECT m.id, m.anio_escolar_id, a.anio, m.alumno_id, al.codigo AS alumno_codigo, "
          + "CONCAT_WS(' ', al.apellido_paterno, al.apellido_materno, al.nombres) AS alumno, m.seccion_id, "
          + "n.nombre AS nivel, g.nombre AS grado, s.nombre AS seccion, su.nombre AS sucursal, m.fecha, m.estado, m.observaciones "
          + "FROM matricula m JOIN anio_escolar a ON a.id = m.anio_escolar_id JOIN alumno al ON al.id = m.alumno_id "
          + "JOIN seccion s ON s.id = m.seccion_id JOIN grado g ON g.id = s.grado_id JOIN nivel n ON n.id = g.nivel_id "
          + "JOIN sucursal su ON su.id = s.sucursal_id ";

    @Override
    public List<Matricula> listar(long e, Long anioId, Long seccionId, Long alumnoId, String estado) {
        return jdbc.sql(SELECT_MATRICULA + "WHERE m.empresa_id = :e AND (:a IS NULL OR m.anio_escolar_id = :a) "
                        + "AND (:s IS NULL OR m.seccion_id = :s) AND (:al IS NULL OR m.alumno_id = :al) "
                        + "AND (:es IS NULL OR m.estado = :es) ORDER BY a.anio DESC, n.orden, g.orden, s.nombre, "
                        + "al.apellido_paterno, al.apellido_materno, al.nombres")
                .param("e", e).param("a", anioId).param("s", seccionId).param("al", alumnoId)
                .param("es", estado == null || estado.isBlank() ? null : estado)
                .query(Matricula.class).list();
    }

    @Override
    public Matricula obtener(long e, long id) {
        return jdbc.sql(SELECT_MATRICULA + "WHERE m.id = :id AND m.empresa_id = :e")
                .param("id", id).param("e", e).query(Matricula.class).optional()
                .orElseThrow(() -> ApiException.notFound("Matricula no encontrada"));
    }

    @Override
    public List<VacanteDto> vacantes(long e, long anioId) {
        return jdbc.sql("SELECT s.id AS seccion_id, n.nombre AS nivel, g.nombre AS grado, s.nombre AS seccion, "
                        + "su.nombre AS sucursal, s.capacidad, "
                        + "(SELECT COUNT(*) FROM matricula m WHERE m.seccion_id = s.id AND m.estado = 'MATRICULADO') AS matriculados, "
                        + "s.capacidad - (SELECT COUNT(*) FROM matricula m WHERE m.seccion_id = s.id AND m.estado = 'MATRICULADO') AS disponibles "
                        + "FROM seccion s JOIN grado g ON g.id = s.grado_id JOIN nivel n ON n.id = g.nivel_id "
                        + "JOIN sucursal su ON su.id = s.sucursal_id "
                        + "WHERE s.empresa_id = :e AND s.anio_escolar_id = :a AND s.activo = 1 "
                        + "ORDER BY su.nombre, n.orden, g.orden, s.nombre")
                .param("e", e).param("a", anioId).query(VacanteDto.class).list();
    }

    @Override
    public SeccionLock bloquearSeccion(long e, long seccionId) {
        return jdbc.sql("SELECT id, anio_escolar_id, capacidad, activo FROM seccion WHERE id = :id AND empresa_id = :e FOR UPDATE")
                .param("id", seccionId).param("e", e).query(SeccionLock.class).optional()
                .orElseThrow(() -> ApiException.badRequest("Seccion no encontrada"));
    }

    @Override
    public MatriculaLock bloquearMatricula(long e, long id) {
        return jdbc.sql("SELECT id, anio_escolar_id, seccion_id, estado FROM matricula WHERE id = :id AND empresa_id = :e FOR UPDATE")
                .param("id", id).param("e", e).query(MatriculaLock.class).optional()
                .orElseThrow(() -> ApiException.notFound("Matricula no encontrada"));
    }

    @Override
    public String estadoAnio(long e, long anioId) {
        return jdbc.sql("SELECT estado FROM anio_escolar WHERE id = :id AND empresa_id = :e")
                .param("id", anioId).param("e", e).query(String.class).optional()
                .orElseThrow(() -> ApiException.badRequest("Año escolar no encontrado"));
    }

    @Override
    public String estadoAlumno(long e, long alumnoId) {
        return jdbc.sql("SELECT estado FROM alumno WHERE id = :id AND empresa_id = :e")
                .param("id", alumnoId).param("e", e).query(String.class).optional()
                .orElseThrow(() -> ApiException.badRequest("Alumno no encontrado"));
    }

    @Override
    public String matriculaPrevia(long anioId, long alumnoId) {
        return jdbc.sql("SELECT estado FROM matricula WHERE anio_escolar_id = :a AND alumno_id = :al")
                .param("a", anioId).param("al", alumnoId).query(String.class).optional().orElse(null);
    }

    @Override
    public Integer ocupadas(long seccionId) {
        return jdbc.sql("SELECT COUNT(*) FROM matricula WHERE seccion_id = :s AND estado = 'MATRICULADO'")
                .param("s", seccionId).query(Integer.class).single();
    }

    @Override
    public long insertar(long e, long anioId, long alumnoId, long seccionId, String observaciones) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO matricula (empresa_id, anio_escolar_id, alumno_id, seccion_id, fecha, observaciones) "
                        + "VALUES (:e, :a, :al, :s, CURDATE(), :o)")
                .param("e", e).param("a", anioId).param("al", alumnoId).param("s", seccionId)
                .param("o", observaciones == null || observaciones.isBlank() ? null : observaciones.trim()).update(kh);
        return kh.getKey().longValue();
    }

    @Override
    public void actualizarEstado(long id, String estado) {
        jdbc.sql("UPDATE matricula SET estado = :s, modificado_en = NOW(3) WHERE id = :id")
                .param("s", estado).param("id", id).update();
    }

    @Override
    public void actualizarSeccion(long id, long nuevaSeccionId) {
        jdbc.sql("UPDATE matricula SET seccion_id = :s, modificado_en = NOW(3) WHERE id = :id")
                .param("s", nuevaSeccionId).param("id", id).update();
    }
}
