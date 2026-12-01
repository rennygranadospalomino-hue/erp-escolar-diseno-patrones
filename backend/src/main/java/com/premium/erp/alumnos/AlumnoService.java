package com.premium.erp.alumnos;

import com.premium.erp.dominio.VinculoFamiliar;
import com.premium.erp.dominio.Apoderado;
import com.premium.erp.dominio.Alumno;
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
public class AlumnoService {
    private static final Set<String> ESTADOS = Set.of("ACTIVO", "RETIRADO", "EGRESADO", "INACTIVO");
    private static final Set<String> PARENTESCOS = Set.of("PADRE", "MADRE", "TUTOR", "ABUELO", "TIO", "HERMANO", "OTRO");

    private final JdbcClient jdbc;
    private final AuditService audit;

    private final com.premium.erp.saas.SaasService saas;

    public AlumnoService(JdbcClient jdbc, AuditService audit, com.premium.erp.saas.SaasService saas) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.saas = saas;
    }

    public record AlumnoDetalle(Alumno alumno, List<VinculoFamiliar> apoderados) {}

    /** Datos comunes de persona (alumno / apoderado) para altas y ediciones. */
    public record Persona(String tipoDoc, String nroDoc, String nombres, String apellidoPaterno,
                          String apellidoMaterno, String direccion, String email, String telefono) {}

    private static final String COLS_ALUMNO = "id, codigo, tipo_doc, nro_doc, nombres, apellido_paterno, apellido_materno, "
            + "fecha_nacimiento, sexo, direccion, email, telefono, estado";
    private static final String COLS_APODERADO = "id, tipo_doc, nro_doc, nombres, apellido_paterno, apellido_materno, "
            + "telefono, email, direccion, ocupacion, activo";

    // ---------------- Alumnos ----------------

    public List<Alumno> listar(long e, String q, String estado, int limite) {
        if (estado != null && !estado.isBlank() && !ESTADOS.contains(estado)) throw ApiException.badRequest("Estado invalido");
        int lim = Math.min(Math.max(limite, 1), 500);
        return jdbc.sql("SELECT " + COLS_ALUMNO + " FROM alumno WHERE empresa_id = :e "
                        + "AND (:q IS NULL OR CONCAT_WS(' ', apellido_paterno, apellido_materno, nombres, nro_doc, codigo) LIKE :q) "
                        + "AND (:es IS NULL OR estado = :es) ORDER BY apellido_paterno, apellido_materno, nombres LIMIT " + lim)
                .param("e", e).param("q", like(q)).param("es", vacioANull(estado))
                .query(Alumno.class).list();
    }

    public AlumnoDetalle obtener(long e, long id) {
        Alumno a = alumno(e, id);
        List<VinculoFamiliar> v = jdbc.sql("SELECT ap.id AS apoderado_id, ap.tipo_doc, ap.nro_doc, ap.nombres, ap.apellido_paterno, "
                        + "ap.apellido_materno, ap.telefono, ap.email, aa.parentesco, aa.es_principal, aa.es_responsable_pago "
                        + "FROM alumno_apoderado aa JOIN apoderado ap ON ap.id = aa.apoderado_id "
                        + "WHERE aa.alumno_id = :id AND ap.empresa_id = :e ORDER BY aa.es_principal DESC, ap.apellido_paterno")
                .param("id", id).param("e", e).query(VinculoFamiliar.class).list();
        return new AlumnoDetalle(a, v);
    }

    @Transactional
    public long crear(long e, Persona p, LocalDate fechaNacimiento, String sexo) {
        saas.exigirCupo(e, "ALUMNOS");
        validarDoc(p.tipoDoc(), p.nroDoc());
        validarNacimiento(fechaNacimiento);
        long id = insertar(jdbc.sql("INSERT INTO alumno (empresa_id, tipo_doc, nro_doc, nombres, apellido_paterno, "
                        + "apellido_materno, fecha_nacimiento, sexo, direccion, email, telefono) "
                        + "VALUES (:e, :td, :nd, :n, :ap, :am, :fn, :s, :d, :em, :t)")
                .param("e", e).param("td", p.tipoDoc()).param("nd", p.nroDoc().trim()).param("n", p.nombres().trim())
                .param("ap", p.apellidoPaterno().trim()).param("am", vacioANull(p.apellidoMaterno()))
                .param("fn", fechaNacimiento).param("s", sexo).param("d", p.direccion())
                .param("em", vacioANull(p.email())).param("t", p.telefono()));
        jdbc.sql("UPDATE alumno SET codigo = CONCAT('AL', LPAD(id, 6, '0')) WHERE id = :id").param("id", id).update();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("doc", p.tipoDoc() + " " + p.nroDoc().trim());
        audit.registrar(e, "CREAR", "alumno", id, det);
        return id;
    }

    @Transactional
    public void actualizar(long e, long id, Persona p, LocalDate fechaNacimiento, String sexo) {
        validarDoc(p.tipoDoc(), p.nroDoc());
        validarNacimiento(fechaNacimiento);
        int n = jdbc.sql("UPDATE alumno SET tipo_doc = :td, nro_doc = :nd, nombres = :n, apellido_paterno = :ap, "
                        + "apellido_materno = :am, fecha_nacimiento = :fn, sexo = :s, direccion = :d, email = :em, "
                        + "telefono = :t, modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("td", p.tipoDoc()).param("nd", p.nroDoc().trim()).param("n", p.nombres().trim())
                .param("ap", p.apellidoPaterno().trim()).param("am", vacioANull(p.apellidoMaterno()))
                .param("fn", fechaNacimiento).param("s", sexo).param("d", p.direccion())
                .param("em", vacioANull(p.email())).param("t", p.telefono()).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Alumno no encontrado");
        audit.registrar(e, "EDITAR", "alumno", id, null);
    }

    @Transactional
    public void cambiarEstado(long e, long id, String estado) {
        if (!ESTADOS.contains(estado)) throw ApiException.badRequest("Estado invalido: " + ESTADOS);
        int n = jdbc.sql("UPDATE alumno SET estado = :s, modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("s", estado).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Alumno no encontrado");
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("estado", estado);
        audit.registrar(e, "ESTADO", "alumno", id, det);
    }

    // ---------------- Apoderados ----------------

    public List<Apoderado> apoderados(long e, String q, int limite) {
        int lim = Math.min(Math.max(limite, 1), 500);
        return jdbc.sql("SELECT " + COLS_APODERADO + " FROM apoderado WHERE empresa_id = :e "
                        + "AND (:q IS NULL OR CONCAT_WS(' ', apellido_paterno, apellido_materno, nombres, nro_doc) LIKE :q) "
                        + "ORDER BY apellido_paterno, apellido_materno, nombres LIMIT " + lim)
                .param("e", e).param("q", like(q)).query(Apoderado.class).list();
    }

    public Apoderado apoderado(long e, long id) {
        return jdbc.sql("SELECT " + COLS_APODERADO + " FROM apoderado WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(Apoderado.class).optional()
                .orElseThrow(() -> ApiException.notFound("Apoderado no encontrado"));
    }

    @Transactional
    public long crearApoderado(long e, Persona p, String ocupacion) {
        validarDoc(p.tipoDoc(), p.nroDoc());
        long id = insertar(jdbc.sql("INSERT INTO apoderado (empresa_id, tipo_doc, nro_doc, nombres, apellido_paterno, "
                        + "apellido_materno, telefono, email, direccion, ocupacion) VALUES (:e, :td, :nd, :n, :ap, :am, :t, :em, :d, :o)")
                .param("e", e).param("td", p.tipoDoc()).param("nd", p.nroDoc().trim()).param("n", p.nombres().trim())
                .param("ap", p.apellidoPaterno().trim()).param("am", vacioANull(p.apellidoMaterno()))
                .param("t", p.telefono()).param("em", vacioANull(p.email())).param("d", p.direccion()).param("o", ocupacion));
        audit.registrar(e, "CREAR", "apoderado", id, null);
        return id;
    }

    @Transactional
    public void actualizarApoderado(long e, long id, Persona p, String ocupacion) {
        validarDoc(p.tipoDoc(), p.nroDoc());
        int n = jdbc.sql("UPDATE apoderado SET tipo_doc = :td, nro_doc = :nd, nombres = :n, apellido_paterno = :ap, "
                        + "apellido_materno = :am, telefono = :t, email = :em, direccion = :d, ocupacion = :o, "
                        + "modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("td", p.tipoDoc()).param("nd", p.nroDoc().trim()).param("n", p.nombres().trim())
                .param("ap", p.apellidoPaterno().trim()).param("am", vacioANull(p.apellidoMaterno()))
                .param("t", p.telefono()).param("em", vacioANull(p.email())).param("d", p.direccion())
                .param("o", ocupacion).param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Apoderado no encontrado");
        audit.registrar(e, "EDITAR", "apoderado", id, null);
    }

    // ---------------- Vinculos ----------------

    @Transactional
    public void vincular(long e, long alumnoId, long apoderadoId, String parentesco, boolean esPrincipal,
                         boolean esResponsablePago) {
        if (!PARENTESCOS.contains(parentesco)) throw ApiException.badRequest("Parentesco invalido: " + PARENTESCOS);
        alumno(e, alumnoId);
        apoderado(e, apoderadoId);
        jdbc.sql("DELETE FROM alumno_apoderado WHERE alumno_id = :a AND apoderado_id = :p")
                .param("a", alumnoId).param("p", apoderadoId).update();
        if (esPrincipal) {
            jdbc.sql("UPDATE alumno_apoderado SET es_principal = 0 WHERE alumno_id = :a").param("a", alumnoId).update();
        }
        jdbc.sql("INSERT INTO alumno_apoderado (alumno_id, apoderado_id, parentesco, es_principal, es_responsable_pago) "
                        + "VALUES (:a, :p, :pa, :ep, :rp)")
                .param("a", alumnoId).param("p", apoderadoId).param("pa", parentesco)
                .param("ep", esPrincipal).param("rp", esResponsablePago).update();
        audit.registrar(e, "VINCULAR", "alumno", alumnoId, Map.of("apoderadoId", apoderadoId, "parentesco", parentesco));
    }

    @Transactional
    public void desvincular(long e, long alumnoId, long apoderadoId) {
        alumno(e, alumnoId);
        int n = jdbc.sql("DELETE FROM alumno_apoderado WHERE alumno_id = :a AND apoderado_id = :p")
                .param("a", alumnoId).param("p", apoderadoId).update();
        if (n == 0) throw ApiException.notFound("El vinculo no existe");
        audit.registrar(e, "DESVINCULAR", "alumno", alumnoId, Map.of("apoderadoId", apoderadoId));
    }

    // ---------------- Internos ----------------

    private Alumno alumno(long e, long id) {
        return jdbc.sql("SELECT " + COLS_ALUMNO + " FROM alumno WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(Alumno.class).optional()
                .orElseThrow(() -> ApiException.notFound("Alumno no encontrado"));
    }

    private static void validarDoc(String tipo, String nro) {
        if (!CatalogoDocumentoAlumno.INSTANCIA.admite(tipo)) throw ApiException.badRequest("Tipo de documento invalido: " + CatalogoDocumentoAlumno.INSTANCIA.tipos());
        String n = nro == null ? "" : nro.trim();
        if ("DNI".equals(tipo) && !n.matches("\\d{8}")) throw ApiException.badRequest("El DNI debe tener 8 digitos");
        if (n.isEmpty()) throw ApiException.badRequest("Indique el numero de documento");
    }

    private static void validarNacimiento(LocalDate f) {
        if (f.isAfter(LocalDate.now())) throw ApiException.badRequest("La fecha de nacimiento no puede ser futura");
    }

    private static String like(String q) {
        return q == null || q.isBlank() ? null : "%" + q.trim() + "%";
    }

    private static String vacioANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static long insertar(JdbcClient.StatementSpec spec) {
        KeyHolder kh = new GeneratedKeyHolder();
        spec.update(kh);
        return kh.getKey().longValue();
    }
}
