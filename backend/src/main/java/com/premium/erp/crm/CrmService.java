package com.premium.erp.crm;

import com.premium.erp.alumnos.AlumnoService;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.matricula.MatriculaService;
import com.premium.erp.shared.ApiException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CRM y admision: prospectos (leads), embudo, seguimiento, tareas y conversion a alumno/matricula. */
@Service
public class CrmService {
    public static final List<String> ETAPAS = List.of("NUEVO", "CONTACTADO", "VISITA", "ENTREVISTA", "VACANTE");
    private static final Set<String> CANALES = Set.of("WEB", "REFERIDO", "FACEBOOK", "INSTAGRAM", "WHATSAPP", "LLAMADA", "VISITA_DIRECTA", "OTRO");
    private static final Set<String> TIPOS = Set.of("LLAMADA", "WHATSAPP", "CORREO", "VISITA", "ENTREVISTA", "NOTA");

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final AlumnoService alumnos;
    private final MatriculaService matriculas;

    public CrmService(JdbcClient jdbc, AuditService audit, AlumnoService alumnos, MatriculaService matriculas) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.alumnos = alumnos;
        this.matriculas = matriculas;
    }

    public record LeadDto(Long id, String codigo, String apoderadoNombres, String apoderadoApellidos, String telefono,
                          String email, String alumnoNombres, String alumnoApellidos, Long gradoId, String grado,
                          String nivel, String canal, String etapa, String estado, String motivoPerdida, Long asesorId,
                          String asesor, String observaciones, Long alumnoId, LocalDateTime creadoEn,
                          LocalDateTime ultimaInteraccion, int tareasPendientes) {}
    public record InteraccionDto(Long id, String tipo, String detalle, LocalDateTime fecha, String usuario) {}
    public record TareaDto(Long id, String titulo, LocalDate vence, boolean hecha, Long asignadoId, String asignado,
                           LocalDateTime completadaEn, boolean vencida) {}
    public record TareaPendienteDto(Long id, Long leadId, String lead, String titulo, LocalDate vence, boolean vencida,
                                    String asignado) {}
    public record LeadDetalle(LeadDto lead, List<InteraccionDto> interacciones, List<TareaDto> tareas) {}
    public record AsesorDto(Long id, String nombre) {}
    public record LeadDatos(String apoderadoNombres, String apoderadoApellidos, String telefono, String email,
                            String alumnoNombres, String alumnoApellidos, Long gradoId, String canal, Long asesorId,
                            String observaciones) {}
    public record Conversion(String alumnoTipoDoc, String alumnoNroDoc, String alumnoApellidoPaterno,
                             String alumnoApellidoMaterno, LocalDate fechaNacimiento, String sexo,
                             String apoderadoTipoDoc, String apoderadoNroDoc, String apoderadoApellidoPaterno,
                             String apoderadoApellidoMaterno, String parentesco, Long anioEscolarId, Long seccionId) {}
    public record ConversionResultado(Long alumnoId, Long apoderadoId, Long matriculaId) {}
    public record EmbudoEtapa(String etapa, int total) {}
    public record CanalResumen(String canal, int total, int ganados, int perdidos) {}
    public record AsesorResumen(Long asesorId, String asesor, int total, int ganados) {}
    public record Resumen(List<EmbudoEtapa> embudo, int abiertos, int ganados, int perdidos, double conversion,
                          List<CanalResumen> canales, List<AsesorResumen> asesores) {}
    private record LeadBase(Long id, String estado, String etapa, String apoderadoNombres, String apoderadoApellidos,
                            String telefono, String email, String alumnoNombres, String alumnoApellidos) {}

    private static final String SELECT_LEAD =
            "SELECT l.id, l.codigo, l.apoderado_nombres, l.apoderado_apellidos, l.telefono, l.email, l.alumno_nombres, "
          + "l.alumno_apellidos, l.grado_id, g.nombre AS grado, n.nombre AS nivel, l.canal, l.etapa, l.estado, "
          + "l.motivo_perdida, l.asesor_usuario_id AS asesor_id, CONCAT_WS(' ', u.nombres, u.apellidos) AS asesor, "
          + "l.observaciones, l.alumno_id, l.creado_en, "
          + "(SELECT MAX(i.fecha) FROM lead_interaccion i WHERE i.lead_id = l.id) AS ultima_interaccion, "
          + "(SELECT COUNT(*) FROM lead_tarea t WHERE t.lead_id = l.id AND t.hecha = 0) AS tareas_pendientes "
          + "FROM crm_lead l LEFT JOIN grado g ON g.id = l.grado_id LEFT JOIN nivel n ON n.id = g.nivel_id "
          + "LEFT JOIN usuario u ON u.id = l.asesor_usuario_id ";

    // ---------------- Leads ----------------

    public List<LeadDto> listar(long e, String q, String etapa, String estado, String canal, Long asesorId) {
        return jdbc.sql(SELECT_LEAD + "WHERE l.empresa_id = :e "
                        + "AND (:q IS NULL OR CONCAT_WS(' ', l.codigo, l.apoderado_nombres, l.apoderado_apellidos, l.alumno_nombres, "
                        + "l.alumno_apellidos, l.telefono, l.email) LIKE :q) "
                        + "AND (:et IS NULL OR l.etapa = :et) AND (:es IS NULL OR l.estado = :es) "
                        + "AND (:ca IS NULL OR l.canal = :ca) AND (:as IS NULL OR l.asesor_usuario_id = :as) "
                        + "ORDER BY l.creado_en DESC, l.id DESC LIMIT 500")
                .param("e", e).param("q", like(q)).param("et", vacioANull(etapa)).param("es", vacioANull(estado))
                .param("ca", vacioANull(canal)).param("as", asesorId)
                .query(LeadDto.class).list();
    }

    public LeadDetalle obtener(long e, long id) {
        LeadDto l = lead(e, id);
        List<InteraccionDto> ints = jdbc.sql("SELECT i.id, i.tipo, i.detalle, i.fecha, CONCAT_WS(' ', u.nombres, u.apellidos) AS usuario "
                        + "FROM lead_interaccion i LEFT JOIN usuario u ON u.id = i.usuario_id "
                        + "WHERE i.lead_id = :id AND i.empresa_id = :e ORDER BY i.fecha DESC, i.id DESC")
                .param("id", id).param("e", e).query(InteraccionDto.class).list();
        List<TareaDto> tareas = jdbc.sql("SELECT t.id, t.titulo, t.vence, t.hecha, t.asignado_usuario_id AS asignado_id, "
                        + "CONCAT_WS(' ', u.nombres, u.apellidos) AS asignado, t.completada_en, "
                        + "(t.hecha = 0 AND t.vence IS NOT NULL AND t.vence < CURDATE()) AS vencida "
                        + "FROM lead_tarea t LEFT JOIN usuario u ON u.id = t.asignado_usuario_id "
                        + "WHERE t.lead_id = :id AND t.empresa_id = :e ORDER BY t.hecha, t.vence IS NULL, t.vence, t.id")
                .param("id", id).param("e", e).query(TareaDto.class).list();
        return new LeadDetalle(l, ints, tareas);
    }

    @Transactional
    public long crear(long e, LeadDatos d) {
        validar(e, d);
        Long asesor = d.asesorId() != null ? d.asesorId() : Tenant.user().id();
        long id = insertar(jdbc.sql("INSERT INTO crm_lead (empresa_id, apoderado_nombres, apoderado_apellidos, telefono, email, "
                        + "alumno_nombres, alumno_apellidos, grado_id, canal, asesor_usuario_id, observaciones) "
                        + "VALUES (:e, :an, :aa, :t, :em, :nn, :na, :g, :c, :as, :o)")
                .param("e", e).param("an", d.apoderadoNombres().trim()).param("aa", vacioANull(d.apoderadoApellidos()))
                .param("t", vacioANull(d.telefono())).param("em", vacioANull(d.email()))
                .param("nn", d.alumnoNombres().trim()).param("na", vacioANull(d.alumnoApellidos()))
                .param("g", d.gradoId()).param("c", canalOrOtro(d.canal())).param("as", asesor)
                .param("o", vacioANull(d.observaciones())));
        jdbc.sql("UPDATE crm_lead SET codigo = CONCAT('LD', LPAD(id, 6, '0')) WHERE id = :id").param("id", id).update();
        audit.registrar(e, "CREAR", "lead", id, Map.of("canal", canalOrOtro(d.canal())));
        return id;
    }

    @Transactional
    public void actualizar(long e, long id, LeadDatos d) {
        lead(e, id);
        validar(e, d);
        jdbc.sql("UPDATE crm_lead SET apoderado_nombres = :an, apoderado_apellidos = :aa, telefono = :t, email = :em, "
                        + "alumno_nombres = :nn, alumno_apellidos = :na, grado_id = :g, canal = :c, asesor_usuario_id = :as, "
                        + "observaciones = :o, modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("an", d.apoderadoNombres().trim()).param("aa", vacioANull(d.apoderadoApellidos()))
                .param("t", vacioANull(d.telefono())).param("em", vacioANull(d.email()))
                .param("nn", d.alumnoNombres().trim()).param("na", vacioANull(d.alumnoApellidos()))
                .param("g", d.gradoId()).param("c", canalOrOtro(d.canal())).param("as", d.asesorId())
                .param("o", vacioANull(d.observaciones())).param("id", id).param("e", e).update();
        audit.registrar(e, "ACTUALIZAR", "lead", id, null);
    }

    @Transactional
    public void moverEtapa(long e, long id, String etapa) {
        if (!ETAPAS.contains(etapa)) throw ApiException.badRequest("Etapa invalida: " + ETAPAS);
        LeadBase l = base(e, id);
        if (!"ABIERTO".equals(l.estado())) throw ApiException.conflict("El prospecto ya esta cerrado (" + l.estado() + ")");
        if (etapa.equals(l.etapa())) return;
        jdbc.sql("UPDATE crm_lead SET etapa = :et, modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("et", etapa).param("id", id).param("e", e).update();
        registrar(e, id, "NOTA", "Etapa: " + l.etapa() + " -> " + etapa);
        audit.registrar(e, "ETAPA", "lead", id, Map.of("de", l.etapa(), "a", etapa));
    }

    @Transactional
    public void perder(long e, long id, String motivo) {
        if (motivo == null || motivo.isBlank()) throw ApiException.badRequest("Indique el motivo de la perdida");
        LeadBase l = base(e, id);
        if (!"ABIERTO".equals(l.estado())) throw ApiException.conflict("El prospecto ya esta cerrado (" + l.estado() + ")");
        jdbc.sql("UPDATE crm_lead SET estado = 'PERDIDO', motivo_perdida = :m, cerrado_en = NOW(3), modificado_en = NOW(3) "
                        + "WHERE id = :id AND empresa_id = :e")
                .param("m", motivo.trim()).param("id", id).param("e", e).update();
        registrar(e, id, "NOTA", "Prospecto perdido: " + motivo.trim());
        audit.registrar(e, "PERDER", "lead", id, Map.of("motivo", motivo.trim()));
    }

    @Transactional
    public void reabrir(long e, long id) {
        LeadBase l = base(e, id);
        if (!"PERDIDO".equals(l.estado())) throw ApiException.conflict("Solo se puede reabrir un prospecto perdido");
        jdbc.sql("UPDATE crm_lead SET estado = 'ABIERTO', motivo_perdida = NULL, cerrado_en = NULL, modificado_en = NOW(3) "
                        + "WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).update();
        registrar(e, id, "NOTA", "Prospecto reabierto");
        audit.registrar(e, "REABRIR", "lead", id, null);
    }

    // ---------------- Seguimiento ----------------

    @Transactional
    public long interaccion(long e, long leadId, String tipo, String detalle) {
        if (!TIPOS.contains(tipo)) throw ApiException.badRequest("Tipo invalido: " + TIPOS);
        if (detalle == null || detalle.isBlank()) throw ApiException.badRequest("Escriba el detalle de la interaccion");
        base(e, leadId);
        return registrar(e, leadId, tipo, detalle.trim());
    }

    @Transactional
    public long crearTarea(long e, long leadId, String titulo, LocalDate vence, Long asignadoId) {
        if (titulo == null || titulo.isBlank()) throw ApiException.badRequest("Indique el titulo de la tarea");
        base(e, leadId);
        Long asig = asignadoId != null ? asignadoId : Tenant.user().id();
        validarUsuario(e, asig);
        return insertar(jdbc.sql("INSERT INTO lead_tarea (empresa_id, lead_id, titulo, vence, asignado_usuario_id) "
                        + "VALUES (:e, :l, :t, :v, :a)")
                .param("e", e).param("l", leadId).param("t", titulo.trim()).param("v", vence).param("a", asig));
    }

    @Transactional
    public void completarTarea(long e, long tareaId, boolean hecha) {
        int n = jdbc.sql("UPDATE lead_tarea SET hecha = :h, completada_en = IF(:h = 1, NOW(3), NULL) "
                        + "WHERE id = :id AND empresa_id = :e")
                .param("h", hecha ? 1 : 0).param("id", tareaId).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Tarea no encontrada");
    }

    /** Tareas pendientes de leads abiertos; soloMias = solo las asignadas al usuario actual. */
    public List<TareaPendienteDto> tareasPendientes(long e, boolean soloMias) {
        return jdbc.sql("SELECT t.id, t.lead_id, CONCAT_WS(' ', l.alumno_nombres, l.alumno_apellidos) AS `lead`, t.titulo, t.vence, "
                        + "(t.vence IS NOT NULL AND t.vence < CURDATE()) AS vencida, CONCAT_WS(' ', u.nombres, u.apellidos) AS asignado "
                        + "FROM lead_tarea t JOIN crm_lead l ON l.id = t.lead_id LEFT JOIN usuario u ON u.id = t.asignado_usuario_id "
                        + "WHERE t.empresa_id = :e AND t.hecha = 0 AND l.estado = 'ABIERTO' AND (:m = 0 OR t.asignado_usuario_id = :u) "
                        + "ORDER BY t.vence IS NULL, t.vence, t.id LIMIT 200")
                .param("e", e).param("m", soloMias ? 1 : 0).param("u", Tenant.user().id())
                .query(TareaPendienteDto.class).list();
    }

    public List<AsesorDto> asesores(long e) {
        return jdbc.sql("SELECT id, CONCAT_WS(' ', nombres, apellidos) AS nombre FROM usuario "
                        + "WHERE empresa_id = :e AND activo = 1 ORDER BY nombres, apellidos")
                .param("e", e).query(AsesorDto.class).list();
    }

    // ---------------- Conversion ----------------

    /** Convierte el prospecto en alumno + apoderado (y matricula si se indica seccion). Todo o nada. */
    @Transactional
    public ConversionResultado convertir(long e, long id, Conversion c) {
        if (!Tenant.tienePermiso("alumnos.manage")) throw ApiException.forbidden("Se requiere permiso para registrar alumnos");
        boolean matricular = c.anioEscolarId() != null && c.seccionId() != null;
        if (matricular && !Tenant.tienePermiso("matricula.manage")) throw ApiException.forbidden("Se requiere permiso para matricular");
        if ((c.anioEscolarId() == null) != (c.seccionId() == null)) throw ApiException.badRequest("Para matricular indique anio escolar y seccion");
        LeadBase l = base(e, id);
        if (!"ABIERTO".equals(l.estado())) throw ApiException.conflict("El prospecto ya esta cerrado (" + l.estado() + ")");

        String[] ape = partirApellidos(l.alumnoApellidos());
        String paterno = nz(c.alumnoApellidoPaterno(), ape[0]);
        if (paterno == null) throw ApiException.badRequest("Indique el apellido paterno del alumno");
        String materno = nz(c.alumnoApellidoMaterno(), ape[1]);
        long alumnoId = alumnos.crear(e, new AlumnoService.Persona(c.alumnoTipoDoc(), c.alumnoNroDoc(), l.alumnoNombres(),
                paterno, materno, null, null, null), c.fechaNacimiento(), c.sexo());

        String[] apeApo = partirApellidos(l.apoderadoApellidos());
        String apoPaterno = nz(c.apoderadoApellidoPaterno(), apeApo[0]);
        if (apoPaterno == null) apoPaterno = paterno;
        String apoMaterno = nz(c.apoderadoApellidoMaterno(), apeApo[1]);
        Long apoderadoId = jdbc.sql("SELECT id FROM apoderado WHERE empresa_id = :e AND tipo_doc = :td AND nro_doc = :nd")
                .param("e", e).param("td", c.apoderadoTipoDoc()).param("nd", c.apoderadoNroDoc() == null ? "" : c.apoderadoNroDoc().trim())
                .query(Long.class).optional().orElse(null);
        if (apoderadoId == null) {
            apoderadoId = alumnos.crearApoderado(e, new AlumnoService.Persona(c.apoderadoTipoDoc(), c.apoderadoNroDoc(),
                    l.apoderadoNombres(), apoPaterno, apoMaterno, null, l.email(), l.telefono()), null);
        }
        alumnos.vincular(e, alumnoId, apoderadoId, c.parentesco(), true, true);

        Long matriculaId = null;
        if (matricular) matriculaId = matriculas.matricular(e, c.anioEscolarId(), alumnoId, c.seccionId(), "Admision " + id, false);

        jdbc.sql("UPDATE crm_lead SET estado = 'GANADO', alumno_id = :a, cerrado_en = NOW(3), modificado_en = NOW(3) "
                        + "WHERE id = :id AND empresa_id = :e").param("a", alumnoId).param("id", id).param("e", e).update();
        registrar(e, id, "NOTA", "Convertido en alumno" + (matricular ? " y matriculado" : ""));
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("alumnoId", alumnoId);
        det.put("matriculaId", matriculaId);
        audit.registrar(e, "CONVERTIR", "lead", id, det);
        return new ConversionResultado(alumnoId, apoderadoId, matriculaId);
    }

    // ---------------- Resumen ----------------

    public Resumen resumen(long e) {
        List<EmbudoEtapa> raw = jdbc.sql("SELECT etapa, COUNT(*) AS total FROM crm_lead WHERE empresa_id = :e AND estado = 'ABIERTO' GROUP BY etapa")
                .param("e", e).query(EmbudoEtapa.class).list();
        List<EmbudoEtapa> embudo = new ArrayList<>();
        for (String et : ETAPAS) {
            int t = raw.stream().filter(x -> et.equals(x.etapa())).mapToInt(EmbudoEtapa::total).sum();
            embudo.add(new EmbudoEtapa(et, t));
        }
        List<CanalResumen> canales = jdbc.sql("SELECT canal, COUNT(*) AS total, COUNT(CASE WHEN estado = 'GANADO' THEN 1 END) AS ganados, "
                        + "COUNT(CASE WHEN estado = 'PERDIDO' THEN 1 END) AS perdidos FROM crm_lead WHERE empresa_id = :e "
                        + "GROUP BY canal ORDER BY total DESC")
                .param("e", e).query(CanalResumen.class).list();
        List<AsesorResumen> asesores = jdbc.sql("SELECT l.asesor_usuario_id AS asesor_id, CONCAT_WS(' ', u.nombres, u.apellidos) AS asesor, "
                        + "COUNT(*) AS total, COUNT(CASE WHEN l.estado = 'GANADO' THEN 1 END) AS ganados "
                        + "FROM crm_lead l LEFT JOIN usuario u ON u.id = l.asesor_usuario_id WHERE l.empresa_id = :e "
                        + "GROUP BY l.asesor_usuario_id, u.nombres, u.apellidos ORDER BY total DESC")
                .param("e", e).query(AsesorResumen.class).list();
        int ganados = canales.stream().mapToInt(CanalResumen::ganados).sum();
        int perdidos = canales.stream().mapToInt(CanalResumen::perdidos).sum();
        int abiertos = embudo.stream().mapToInt(EmbudoEtapa::total).sum();
        int total = ganados + perdidos + abiertos;
        double conv = total == 0 ? 0 : Math.round(1000.0 * ganados / total) / 10.0;
        return new Resumen(embudo, abiertos, ganados, perdidos, conv, canales, asesores);
    }

    // ---------------- Internos ----------------

    private LeadDto lead(long e, long id) {
        return jdbc.sql(SELECT_LEAD + "WHERE l.id = :id AND l.empresa_id = :e").param("id", id).param("e", e)
                .query(LeadDto.class).optional().orElseThrow(() -> ApiException.notFound("Prospecto no encontrado"));
    }

    private LeadBase base(long e, long id) {
        return jdbc.sql("SELECT id, estado, etapa, apoderado_nombres, apoderado_apellidos, telefono, email, alumno_nombres, "
                        + "alumno_apellidos FROM crm_lead WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(LeadBase.class).optional()
                .orElseThrow(() -> ApiException.notFound("Prospecto no encontrado"));
    }

    private long registrar(long e, long leadId, String tipo, String detalle) {
        return insertar(jdbc.sql("INSERT INTO lead_interaccion (empresa_id, lead_id, tipo, detalle, usuario_id) VALUES (:e, :l, :t, :d, :u)")
                .param("e", e).param("l", leadId).param("t", tipo)
                .param("d", detalle.length() > 500 ? detalle.substring(0, 500) : detalle).param("u", Tenant.user().id()));
    }

    private void validar(long e, LeadDatos d) {
        if (d.apoderadoNombres() == null || d.apoderadoNombres().isBlank()) throw ApiException.badRequest("Indique el nombre del apoderado");
        if (d.alumnoNombres() == null || d.alumnoNombres().isBlank()) throw ApiException.badRequest("Indique el nombre del alumno");
        if (vacioANull(d.telefono()) == null && vacioANull(d.email()) == null) throw ApiException.badRequest("Indique un telefono o un correo de contacto");
        if (d.canal() != null && !d.canal().isBlank() && !CANALES.contains(d.canal())) throw ApiException.badRequest("Canal invalido: " + CANALES);
        if (d.gradoId() != null) {
            Integer n = jdbc.sql("SELECT COUNT(*) FROM grado WHERE id = :g AND empresa_id = :e").param("g", d.gradoId()).param("e", e)
                    .query(Integer.class).single();
            if (n == null || n == 0) throw ApiException.badRequest("Grado no encontrado");
        }
        if (d.asesorId() != null) validarUsuario(e, d.asesorId());
    }

    private void validarUsuario(long e, Long usuarioId) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM usuario WHERE id = :u AND empresa_id = :e AND activo = 1")
                .param("u", usuarioId).param("e", e).query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.badRequest("Usuario no encontrado o inactivo");
    }

    private static String canalOrOtro(String c) {
        return c == null || c.isBlank() ? "OTRO" : c;
    }

    private static String[] partirApellidos(String s) {
        if (s == null || s.isBlank()) return new String[] {null, null};
        String[] p = s.trim().split("\\s+", 2);
        return new String[] {p[0], p.length > 1 ? p[1] : null};
    }

    private static String nz(String a, String b) {
        return a != null && !a.isBlank() ? a.trim() : b;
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
