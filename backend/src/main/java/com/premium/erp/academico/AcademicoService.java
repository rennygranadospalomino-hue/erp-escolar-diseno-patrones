package com.premium.erp.academico;

import com.premium.erp.dominio.Curso;
import com.premium.erp.dominio.Seccion;
import com.premium.erp.dominio.Grado;
import com.premium.erp.dominio.NivelEducativo;
import com.premium.erp.dominio.AnioEscolar;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.shared.ApiException;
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
public class AcademicoService {
    private static final Set<String> ESTADOS_ANIO = Set.of("PLANIFICADO", "ACTIVO", "CERRADO");
    private static final Set<String> TURNOS = Set.of("MANANA", "TARDE", "NOCHE");
    private static final Set<String> TABLAS_ACTIVO = Set.of("nivel", "grado", "seccion", "curso");

    private final JdbcClient jdbc;
    private final AuditService audit;

    public AcademicoService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ---------------- Años escolares ----------------

    public List<AnioEscolar> anios(long e) {
        return jdbc.sql("SELECT id, anio, nombre, fecha_inicio, fecha_fin, estado FROM anio_escolar "
                        + "WHERE empresa_id = :e ORDER BY anio DESC")
                .param("e", e).query(AnioEscolar.class).list();
    }

    @Transactional
    public long crearAnio(long e, int anio, String nombre, LocalDate ini, LocalDate fin) {
        validarFechas(ini, fin);
        long id = insertar(jdbc.sql("INSERT INTO anio_escolar (empresa_id, anio, nombre, fecha_inicio, fecha_fin) "
                        + "VALUES (:e, :a, :n, :i, :f)")
                .param("e", e).param("a", anio).param("n", nombre.trim()).param("i", ini).param("f", fin));
        audit.registrar(e, "CREAR", "anio_escolar", id, null);
        return id;
    }

    @Transactional
    public void actualizarAnio(long e, long id, String nombre, LocalDate ini, LocalDate fin) {
        validarFechas(ini, fin);
        int n = jdbc.sql("UPDATE anio_escolar SET nombre = :n, fecha_inicio = :i, fecha_fin = :f, modificado_en = NOW(3) "
                        + "WHERE id = :id AND empresa_id = :e")
                .param("n", nombre.trim()).param("i", ini).param("f", fin).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Año escolar no encontrado");
        audit.registrar(e, "EDITAR", "anio_escolar", id, null);
    }

    /** Activar un año cierra el que estuviera activo (solo uno activo por empresa). */
    @Transactional
    public void cambiarEstadoAnio(long e, long id, String estado) {
        if (!ESTADOS_ANIO.contains(estado)) throw ApiException.badRequest("Estado invalido: " + ESTADOS_ANIO);
        if ("ACTIVO".equals(estado)) {
            jdbc.sql("UPDATE anio_escolar SET estado = 'CERRADO', modificado_en = NOW(3) "
                            + "WHERE empresa_id = :e AND estado = 'ACTIVO' AND id <> :id")
                    .param("e", e).param("id", id).update();
        }
        int n = jdbc.sql("UPDATE anio_escolar SET estado = :s, modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("s", estado).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Año escolar no encontrado");
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("estado", estado);
        audit.registrar(e, "ESTADO", "anio_escolar", id, det);
    }

    // ---------------- Niveles ----------------

    public List<NivelEducativo> niveles(long e) {
        return jdbc.sql("SELECT id, codigo, nombre, orden, activo FROM nivel WHERE empresa_id = :e ORDER BY orden, nombre")
                .param("e", e).query(NivelEducativo.class).list();
    }

    @Transactional
    public long crearNivel(long e, String codigo, String nombre, int orden) {
        long id = insertar(jdbc.sql("INSERT INTO nivel (empresa_id, codigo, nombre, orden) VALUES (:e, :c, :n, :o)")
                .param("e", e).param("c", codigo.trim().toUpperCase()).param("n", nombre.trim()).param("o", orden));
        audit.registrar(e, "CREAR", "nivel", id, null);
        return id;
    }

    @Transactional
    public void actualizarNivel(long e, long id, String nombre, int orden) {
        int n = jdbc.sql("UPDATE nivel SET nombre = :n, orden = :o WHERE id = :id AND empresa_id = :e")
                .param("n", nombre.trim()).param("o", orden).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Nivel no encontrado");
        audit.registrar(e, "EDITAR", "nivel", id, null);
    }

    // ---------------- Grados ----------------

    public List<Grado> grados(long e, Long nivelId) {
        return jdbc.sql("SELECT g.id, g.nivel_id, n.nombre AS nivel, g.nombre, g.orden, g.activo FROM grado g "
                        + "JOIN nivel n ON n.id = g.nivel_id WHERE g.empresa_id = :e AND (:n IS NULL OR g.nivel_id = :n) "
                        + "ORDER BY n.orden, g.orden")
                .param("e", e).param("n", nivelId).query(Grado.class).list();
    }

    @Transactional
    public long crearGrado(long e, long nivelId, String nombre, int orden) {
        existe("nivel", e, nivelId, "Nivel no encontrado");
        long id = insertar(jdbc.sql("INSERT INTO grado (empresa_id, nivel_id, nombre, orden) VALUES (:e, :n, :nom, :o)")
                .param("e", e).param("n", nivelId).param("nom", nombre.trim()).param("o", orden));
        audit.registrar(e, "CREAR", "grado", id, null);
        return id;
    }

    @Transactional
    public void actualizarGrado(long e, long id, String nombre, int orden) {
        int n = jdbc.sql("UPDATE grado SET nombre = :n, orden = :o WHERE id = :id AND empresa_id = :e")
                .param("n", nombre.trim()).param("o", orden).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Grado no encontrado");
        audit.registrar(e, "EDITAR", "grado", id, null);
    }

    // ---------------- Secciones ----------------

    public List<Seccion> secciones(long e, Long anioId, Long sucursalId, Long gradoId) {
        return jdbc.sql("SELECT s.id, s.anio_escolar_id, a.anio, s.sucursal_id, su.nombre AS sucursal, s.grado_id, "
                        + "g.nombre AS grado, n.nombre AS nivel, s.nombre, s.capacidad, s.turno, s.activo "
                        + "FROM seccion s JOIN anio_escolar a ON a.id = s.anio_escolar_id "
                        + "JOIN sucursal su ON su.id = s.sucursal_id JOIN grado g ON g.id = s.grado_id "
                        + "JOIN nivel n ON n.id = g.nivel_id "
                        + "WHERE s.empresa_id = :e AND (:a IS NULL OR s.anio_escolar_id = :a) "
                        + "AND (:su IS NULL OR s.sucursal_id = :su) AND (:g IS NULL OR s.grado_id = :g) "
                        + "ORDER BY a.anio DESC, su.nombre, n.orden, g.orden, s.nombre")
                .param("e", e).param("a", anioId).param("su", sucursalId).param("g", gradoId)
                .query(Seccion.class).list();
    }

    @Transactional
    public long crearSeccion(long e, long anioId, long sucursalId, long gradoId, String nombre, int capacidad, String turno) {
        validarTurno(turno);
        existe("anio_escolar", e, anioId, "Año escolar no encontrado");
        existe("sucursal", e, sucursalId, "Sucursal no encontrada");
        existe("grado", e, gradoId, "Grado no encontrado");
        long id = insertar(jdbc.sql("INSERT INTO seccion (empresa_id, anio_escolar_id, sucursal_id, grado_id, nombre, capacidad, turno) "
                        + "VALUES (:e, :a, :s, :g, :n, :c, :t)")
                .param("e", e).param("a", anioId).param("s", sucursalId).param("g", gradoId)
                .param("n", nombre.trim().toUpperCase()).param("c", capacidad).param("t", turno));
        audit.registrar(e, "CREAR", "seccion", id, null);
        return id;
    }

    @Transactional
    public void actualizarSeccion(long e, long id, int capacidad, String turno) {
        validarTurno(turno);
        int n = jdbc.sql("UPDATE seccion SET capacidad = :c, turno = :t WHERE id = :id AND empresa_id = :e")
                .param("c", capacidad).param("t", turno).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Sección no encontrada");
        audit.registrar(e, "EDITAR", "seccion", id, null);
    }

    // ---------------- Cursos ----------------

    public List<Curso> cursos(long e) {
        return jdbc.sql("SELECT id, codigo, nombre, activo FROM curso WHERE empresa_id = :e ORDER BY nombre")
                .param("e", e).query(Curso.class).list();
    }

    @Transactional
    public long crearCurso(long e, String codigo, String nombre) {
        long id = insertar(jdbc.sql("INSERT INTO curso (empresa_id, codigo, nombre) VALUES (:e, :c, :n)")
                .param("e", e).param("c", codigo.trim().toUpperCase()).param("n", nombre.trim()));
        audit.registrar(e, "CREAR", "curso", id, null);
        return id;
    }

    @Transactional
    public void actualizarCurso(long e, long id, String nombre) {
        int n = jdbc.sql("UPDATE curso SET nombre = :n WHERE id = :id AND empresa_id = :e")
                .param("n", nombre.trim()).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Curso no encontrado");
        audit.registrar(e, "EDITAR", "curso", id, null);
    }

    // ---------------- Comunes ----------------

    @Transactional
    public void cambiarActivo(String tabla, long e, long id, boolean activo) {
        if (!TABLAS_ACTIVO.contains(tabla)) throw ApiException.badRequest("Recurso invalido");
        int n = jdbc.sql("UPDATE " + tabla + " SET activo = :a WHERE id = :id AND empresa_id = :e")
                .param("a", activo).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Registro no encontrado");
        audit.registrar(e, activo ? "ACTIVAR" : "DESACTIVAR", tabla, id, null);
    }

    /** Crea Inicial (3-5 años), Primaria (1.° a 6.°) y Secundaria (1.° a 5.°) si la empresa aun no tiene niveles. */
    @Transactional
    public Map<String, Integer> plantillaPeru(long e) {
        Integer existentes = jdbc.sql("SELECT COUNT(*) FROM nivel WHERE empresa_id = :e").param("e", e)
                .query(Integer.class).single();
        if (existentes != null && existentes > 0) throw ApiException.conflict("La empresa ya tiene niveles definidos");
        String[][] niveles = {{"INICIAL", "Inicial"}, {"PRIMARIA", "Primaria"}, {"SECUNDARIA", "Secundaria"}};
        String[][] grados = {{"3 años", "4 años", "5 años"},
                {"1.° grado", "2.° grado", "3.° grado", "4.° grado", "5.° grado", "6.° grado"},
                {"1.° año", "2.° año", "3.° año", "4.° año", "5.° año"}};
        int totalGrados = 0;
        for (int i = 0; i < niveles.length; i++) {
            long nivelId = crearNivel(e, niveles[i][0], niveles[i][1], i + 1);
            for (int j = 0; j < grados[i].length; j++) {
                crearGrado(e, nivelId, grados[i][j], j + 1);
                totalGrados++;
            }
        }
        Map<String, Integer> r = new LinkedHashMap<>();
        r.put("niveles", niveles.length);
        r.put("grados", totalGrados);
        return r;
    }

    private void existe(String tabla, long e, long id, String mensaje) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM " + tabla + " WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.badRequest(mensaje);
    }

    private static void validarFechas(LocalDate ini, LocalDate fin) {
        if (!fin.isAfter(ini)) throw ApiException.badRequest("La fecha de fin debe ser posterior a la de inicio");
    }

    private static void validarTurno(String turno) {
        if (!TURNOS.contains(turno)) throw ApiException.badRequest("Turno invalido: " + TURNOS);
    }

    private static long insertar(JdbcClient.StatementSpec spec) {
        KeyHolder kh = new GeneratedKeyHolder();
        spec.update(kh);
        return kh.getKey().longValue();
    }
}
