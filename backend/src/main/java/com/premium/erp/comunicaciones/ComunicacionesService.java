package com.premium.erp.comunicaciones;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Comunicados, agenda, mensajeria interna y cola de notificaciones (correo / WhatsApp / SMS). */
@Service
public class ComunicacionesService {
    static final Set<String> AUDIENCIAS = Set.of("TODOS", "APODERADOS", "ALUMNOS", "DOCENTES", "PERSONAL", "NIVEL", "GRADO", "SECCION");
    private static final List<String> ROLES_PERSONAL = List.of("ADMIN_EMPRESA", "DIRECTOR", "SECRETARIA", "TESORERIA", "DOCENTE");

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final String modoEnvio;

    public ComunicacionesService(JdbcClient jdbc, AuditService audit,
                                 @Value("${erp.notificaciones.modo:SIMULADO}") String modoEnvio) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.modoEnvio = modoEnvio;
    }

    // ---------------- DTOs ----------------
    public record ComunicadoDto(Long id, String titulo, String cuerpo, String audiencia, Long nivelId, Long gradoId, Long seccionId,
                                boolean porCorreo, boolean porWhatsapp, boolean porSms, String estado,
                                LocalDateTime publicadoEn, LocalDateTime creadoEn, String autor, boolean leido, Integer lecturas) {}
    public record EventoDto(Long id, String titulo, String descripcion, LocalDate fechaInicio, LocalDate fechaFin, LocalTime hora,
                            String lugar, String audiencia, Long nivelId, Long gradoId, Long seccionId) {}
    public record MensajeDto(Long id, Long deUsuarioId, String de, Long aUsuarioId, String para, String asunto, String cuerpo,
                             LocalDateTime creadoEn, LocalDateTime leidoEn) {}
    public record ContactoDto(Long id, String nombre, String roles) {}
    public record NotificacionDto(Long id, String canal, String destino, String asunto, String cuerpo, String origenTipo, Long origenId,
                                  String estado, String proveedor, int intentos, String error, LocalDateTime creadoEn, LocalDateTime enviadoEn) {}
    record Ctx(boolean apoderado, boolean alumno, boolean docente, boolean personal, List<Long> alumnoIds) {}
    record Dest(String email, String telefono) {}
    record NotifPend(Long id, String canal) {}

    // ---------------- Audiencia ----------------
    Ctx ctx(long e, AuthUser u) {
        Set<String> r = u.roles() == null ? Set.of() : u.roles();
        boolean personal = r.stream().anyMatch(ROLES_PERSONAL::contains);
        List<Long> ids = new ArrayList<>(jdbc.sql("SELECT aa.alumno_id FROM alumno_apoderado aa JOIN apoderado a ON a.id = aa.apoderado_id "
                        + "WHERE a.usuario_id = :u AND a.empresa_id = :e UNION SELECT id FROM alumno WHERE usuario_id = :u AND empresa_id = :e")
                .param("u", u.id()).param("e", e).query(Long.class).list());
        return new Ctx(r.contains("APODERADO"), r.contains("ALUMNO"), r.contains("DOCENTE"), personal, ids);
    }

    /** Condicion SQL (alias c) de visibilidad de un comunicado / evento para el usuario; parametros :todo :ap :al :dc :pe :ids. */
    private static final String VISIBLE = "(:todo = 1 OR c.audiencia = 'TODOS' OR (c.audiencia = 'APODERADOS' AND :ap = 1) "
            + "OR (c.audiencia = 'ALUMNOS' AND :al = 1) OR (c.audiencia = 'DOCENTES' AND :dc = 1) OR (c.audiencia = 'PERSONAL' AND :pe = 1) "
            + "OR (c.audiencia IN ('NIVEL','GRADO','SECCION') AND EXISTS (SELECT 1 FROM matricula m JOIN seccion s ON s.id = m.seccion_id "
            + "JOIN grado g ON g.id = s.grado_id WHERE m.empresa_id = c.empresa_id AND m.estado = 'MATRICULADO' AND m.alumno_id IN (:ids) "
            + "AND ((c.audiencia = 'NIVEL' AND g.nivel_id = c.nivel_id) OR (c.audiencia = 'GRADO' AND g.id = c.grado_id) "
            + "OR (c.audiencia = 'SECCION' AND s.id = c.seccion_id)))))";

    private JdbcClient.StatementSpec conAudiencia(JdbcClient.StatementSpec sp, Ctx c) {
        return sp.param("todo", Tenant.tienePermiso("comunicaciones.manage") ? 1 : 0).param("ap", c.apoderado() ? 1 : 0)
                .param("al", c.alumno() ? 1 : 0).param("dc", c.docente() ? 1 : 0).param("pe", c.personal() ? 1 : 0)
                .param("ids", c.alumnoIds().isEmpty() ? List.of(-1L) : c.alumnoIds());
    }

    private void validarAudiencia(long e, String audiencia, Long nivelId, Long gradoId, Long seccionId) {
        if (!AUDIENCIAS.contains(audiencia)) throw ApiException.badRequest("Audiencia invalida: " + AUDIENCIAS);
        String tabla = null; Long id = null;
        switch (audiencia) {
            case "NIVEL" -> { tabla = "nivel"; id = nivelId; }
            case "GRADO" -> { tabla = "grado"; id = gradoId; }
            case "SECCION" -> { tabla = "seccion"; id = seccionId; }
            default -> { }
        }
        if (tabla == null) return;
        if (id == null) throw ApiException.badRequest("Indique el " + tabla + " destinatario");
        Integer n = jdbc.sql("SELECT COUNT(*) FROM " + tabla + " WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e)
                .query(Integer.class).single();
        if (n == null || n == 0) throw ApiException.badRequest("El " + tabla + " indicado no existe");
    }

    // ---------------- Comunicados ----------------
    private static final String SEL_COM = "SELECT c.id, c.titulo, c.cuerpo, c.audiencia, c.nivel_id, c.grado_id, c.seccion_id, c.por_correo, "
            + "c.por_whatsapp, c.por_sms, c.estado, c.publicado_en, c.creado_en, CONCAT_WS(' ', u.nombres, u.apellidos) AS autor, "
            + "EXISTS (SELECT 1 FROM comunicado_lectura l WHERE l.comunicado_id = c.id AND l.usuario_id = :yo) AS leido, "
            + "(SELECT COUNT(*) FROM comunicado_lectura l2 WHERE l2.comunicado_id = c.id) AS lecturas "
            + "FROM comunicado c LEFT JOIN usuario u ON u.id = c.creado_por ";

    public List<ComunicadoDto> comunicados(long e, String estado) {
        AuthUser u = Tenant.user();
        boolean gestor = Tenant.tienePermiso("comunicaciones.manage");
        String est = gestor ? estado : "PUBLICADO";
        return conAudiencia(jdbc.sql(SEL_COM + "WHERE c.empresa_id = :e AND (:est IS NULL OR c.estado = :est) AND " + VISIBLE
                + " ORDER BY COALESCE(c.publicado_en, c.creado_en) DESC, c.id DESC LIMIT 300")
                .param("e", e).param("yo", u.id()).param("est", est == null || est.isBlank() ? null : est), ctx(e, u))
                .query(ComunicadoDto.class).list();
    }

    @Transactional
    public long crearComunicado(long e, String titulo, String cuerpo, String audiencia, Long nivelId, Long gradoId, Long seccionId,
                                boolean correo, boolean whatsapp, boolean sms) {
        validarAudiencia(e, audiencia, nivelId, gradoId, seccionId);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO comunicado (empresa_id, titulo, cuerpo, audiencia, nivel_id, grado_id, seccion_id, por_correo, por_whatsapp, por_sms, creado_por) "
                        + "VALUES (:e, :t, :c, :a, :n, :g, :s, :pc, :pw, :ps, :u)")
                .param("e", e).param("t", titulo.trim()).param("c", cuerpo.trim()).param("a", audiencia)
                .param("n", "NIVEL".equals(audiencia) ? nivelId : null).param("g", "GRADO".equals(audiencia) ? gradoId : null)
                .param("s", "SECCION".equals(audiencia) ? seccionId : null).param("pc", correo ? 1 : 0).param("pw", whatsapp ? 1 : 0)
                .param("ps", sms ? 1 : 0).param("u", Tenant.user().id()).update(kh);
        long id = kh.getKey().longValue();
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("titulo", titulo);
        det.put("audiencia", audiencia);
        audit.registrar(e, "CREAR", "comunicado", id, det);
        return id;
    }

    /** Publica un borrador y encola las notificaciones de los canales marcados. */
    @Transactional
    public int publicar(long e, long id) {
        int n = jdbc.sql("UPDATE comunicado SET estado = 'PUBLICADO', publicado_en = CURRENT_TIMESTAMP(3) "
                        + "WHERE id = :id AND empresa_id = :e AND estado = 'BORRADOR'").param("id", id).param("e", e).update();
        if (n == 0) {
            Integer existe = jdbc.sql("SELECT COUNT(*) FROM comunicado WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e)
                    .query(Integer.class).single();
            if (existe == null || existe == 0) throw ApiException.notFound("Comunicado no encontrado");
            throw ApiException.conflict("Solo se puede publicar un comunicado en borrador");
        }
        int cola = encolarComunicado(e, id);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("notificaciones", cola);
        audit.registrar(e, "PUBLICAR", "comunicado", id, det);
        return cola;
    }

    private int encolarComunicado(long e, long id) {
        Map<String, Object> c = jdbc.sql("SELECT titulo, cuerpo, audiencia, nivel_id, grado_id, seccion_id, por_correo, por_whatsapp, por_sms "
                        + "FROM comunicado WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).query().singleRow();
        boolean correo = bool(c.get("por_correo")), wa = bool(c.get("por_whatsapp")), sms = bool(c.get("por_sms"));
        if (!correo && !wa && !sms) return 0;
        String aud = (String) c.get("audiencia");
        String asunto = (String) c.get("titulo");
        String cuerpo = (String) c.get("cuerpo");
        if (cuerpo.length() > 1000) cuerpo = cuerpo.substring(0, 997) + "...";
        List<Dest> dests = new ArrayList<>();
        // apoderados
        if (Set.of("TODOS", "APODERADOS").contains(aud)) {
            dests.addAll(jdbc.sql("SELECT DISTINCT a.email, a.telefono FROM apoderado a WHERE a.empresa_id = :e AND a.activo = 1")
                    .param("e", e).query(Dest.class).list());
        } else if (Set.of("NIVEL", "GRADO", "SECCION").contains(aud)) {
            dests.addAll(jdbc.sql("SELECT DISTINCT a.email, a.telefono FROM apoderado a JOIN alumno_apoderado aa ON aa.apoderado_id = a.id "
                            + "JOIN matricula m ON m.alumno_id = aa.alumno_id AND m.estado = 'MATRICULADO' JOIN seccion s ON s.id = m.seccion_id "
                            + "JOIN grado g ON g.id = s.grado_id WHERE a.empresa_id = :e AND a.activo = 1 AND "
                            + "((:aud = 'NIVEL' AND g.nivel_id = :n) OR (:aud = 'GRADO' AND g.id = :g) OR (:aud = 'SECCION' AND s.id = :s))")
                    .param("e", e).param("aud", aud).param("n", c.get("nivel_id")).param("g", c.get("grado_id")).param("s", c.get("seccion_id"))
                    .query(Dest.class).list());
        }
        // alumnos
        if ("ALUMNOS".equals(aud)) {
            dests.addAll(jdbc.sql("SELECT DISTINCT a.email, a.telefono FROM alumno a WHERE a.empresa_id = :e AND a.estado = 'ACTIVO'")
                    .param("e", e).query(Dest.class).list());
        }
        // personal / docentes (solo correo del usuario)
        if (Set.of("TODOS", "DOCENTES", "PERSONAL").contains(aud)) {
            List<String> roles = "DOCENTES".equals(aud) ? List.of("DOCENTE") : ROLES_PERSONAL;
            dests.addAll(jdbc.sql("SELECT DISTINCT u.email, NULL AS telefono FROM usuario u JOIN usuario_rol ur ON ur.usuario_id = u.id "
                            + "JOIN rol r ON r.id = ur.rol_id WHERE u.empresa_id = :e AND u.activo = 1 AND r.codigo IN (:r)")
                    .param("e", e).param("r", roles).query(Dest.class).list());
        }
        int total = 0;
        for (Dest d : dests) {
            if (correo) total += insertarNotificacion(e, "EMAIL", d.email(), asunto, cuerpo, "COMUNICADO", id);
            if (wa) total += insertarNotificacion(e, "WHATSAPP", d.telefono(), null, asunto + ": " + cuerpo, "COMUNICADO", id);
            if (sms) total += insertarNotificacion(e, "SMS", d.telefono(), null, asunto, "COMUNICADO", id);
        }
        return total;
    }

    private int insertarNotificacion(long e, String canal, String destino, String asunto, String cuerpo, String origen, long origenId) {
        if (destino == null || destino.isBlank()) return 0;
        String cuerpoFinal = cuerpo.length() > 1000 ? cuerpo.substring(0, 1000) : cuerpo;
        return jdbc.sql("INSERT IGNORE INTO notificacion (empresa_id, canal, destino, asunto, cuerpo, origen_tipo, origen_id) "
                        + "VALUES (:e, :c, :d, :a, :b, :o, :i)")
                .param("e", e).param("c", canal).param("d", destino.trim()).param("a", asunto).param("b", cuerpoFinal)
                .param("o", origen).param("i", origenId).update();
    }

    @Transactional
    public void archivar(long e, long id) {
        int n = jdbc.sql("UPDATE comunicado SET estado = 'ARCHIVADO' WHERE id = :id AND empresa_id = :e AND estado = 'PUBLICADO'")
                .param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.conflict("Solo se puede archivar un comunicado publicado");
        audit.registrar(e, "ARCHIVAR", "comunicado", id, null);
    }

    @Transactional
    public void eliminarComunicado(long e, long id) {
        int n = jdbc.sql("DELETE FROM comunicado WHERE id = :id AND empresa_id = :e AND estado = 'BORRADOR'").param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.conflict("Solo se puede eliminar un comunicado en borrador");
        audit.registrar(e, "ELIMINAR", "comunicado", id, null);
    }

    /** Marca como leido por el usuario actual (solo si el comunicado esta publicado y le es visible). */
    @Transactional
    public void marcarLeido(long e, long id) {
        AuthUser u = Tenant.user();
        Integer visible = conAudiencia(jdbc.sql("SELECT COUNT(*) FROM comunicado c WHERE c.id = :id AND c.empresa_id = :e AND c.estado = 'PUBLICADO' AND " + VISIBLE)
                .param("id", id).param("e", e), ctx(e, u)).query(Integer.class).single();
        if (visible == null || visible == 0) throw ApiException.notFound("Comunicado no encontrado");
        jdbc.sql("INSERT IGNORE INTO comunicado_lectura (comunicado_id, usuario_id) VALUES (:c, :u)").param("c", id).param("u", u.id()).update();
    }

    // ---------------- Agenda ----------------
    public List<EventoDto> agenda(long e, LocalDate desde, LocalDate hasta) {
        AuthUser u = Tenant.user();
        LocalDate d = desde != null ? desde : LocalDate.now().minusDays(7);
        LocalDate h = hasta != null ? hasta : LocalDate.now().plusDays(90);
        return conAudiencia(jdbc.sql("SELECT c.id, c.titulo, c.descripcion, c.fecha_inicio, c.fecha_fin, c.hora, c.lugar, c.audiencia, c.nivel_id, c.grado_id, c.seccion_id "
                + "FROM agenda_evento c WHERE c.empresa_id = :e AND c.fecha_fin >= :d AND c.fecha_inicio <= :h AND " + VISIBLE
                + " ORDER BY c.fecha_inicio, c.hora, c.id").param("e", e).param("d", d).param("h", h), ctx(e, u))
                .query(EventoDto.class).list();
    }

    @Transactional
    public long crearEvento(long e, String titulo, String descripcion, LocalDate ini, LocalDate fin, LocalTime hora, String lugar,
                            String audiencia, Long nivelId, Long gradoId, Long seccionId) {
        LocalDate f = fin != null ? fin : ini;
        if (f.isBefore(ini)) throw ApiException.badRequest("La fecha fin no puede ser anterior al inicio");
        String aud = audiencia == null || audiencia.isBlank() ? "TODOS" : audiencia;
        validarAudiencia(e, aud, nivelId, gradoId, seccionId);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO agenda_evento (empresa_id, titulo, descripcion, fecha_inicio, fecha_fin, hora, lugar, audiencia, nivel_id, grado_id, seccion_id, creado_por) "
                        + "VALUES (:e, :t, :d, :i, :f, :h, :l, :a, :n, :g, :s, :u)")
                .param("e", e).param("t", titulo.trim()).param("d", blank(descripcion)).param("i", ini).param("f", f).param("h", hora)
                .param("l", blank(lugar)).param("a", aud).param("n", "NIVEL".equals(aud) ? nivelId : null)
                .param("g", "GRADO".equals(aud) ? gradoId : null).param("s", "SECCION".equals(aud) ? seccionId : null)
                .param("u", Tenant.user().id()).update(kh);
        long id = kh.getKey().longValue();
        audit.registrar(e, "CREAR", "agenda_evento", id, Map.of("titulo", titulo));
        return id;
    }

    @Transactional
    public void eliminarEvento(long e, long id) {
        int n = jdbc.sql("DELETE FROM agenda_evento WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e).update();
        if (n == 0) throw ApiException.notFound("Evento no encontrado");
        audit.registrar(e, "ELIMINAR", "agenda_evento", id, null);
    }

    // ---------------- Mensajeria interna ----------------
    private static final String PREDICADO_PORTAL = "EXISTS (SELECT 1 FROM usuario_rol ur2 JOIN rol r2 ON r2.id = ur2.rol_id "
            + "WHERE ur2.usuario_id = u.id AND r2.codigo NOT IN ('APODERADO','ALUMNO'))";

    private boolean soloPortal(AuthUser u) {
        Set<String> r = u.roles() == null ? Set.of() : u.roles();
        return (r.contains("APODERADO") || r.contains("ALUMNO")) && r.stream().noneMatch(ROLES_PERSONAL::contains);
    }

    /** Usuarios a los que se puede escribir: el personal puede escribir a todos; apoderados y alumnos solo al personal. */
    public List<ContactoDto> contactos(long e) {
        AuthUser me = Tenant.user();
        return jdbc.sql("SELECT u.id, CONCAT_WS(' ', u.nombres, u.apellidos) AS nombre, "
                        + "(SELECT GROUP_CONCAT(r.codigo ORDER BY r.codigo SEPARATOR ', ') FROM usuario_rol ur JOIN rol r ON r.id = ur.rol_id WHERE ur.usuario_id = u.id) AS roles "
                        + "FROM usuario u WHERE u.empresa_id = :e AND u.activo = 1 AND u.id <> :me "
                        + (soloPortal(me) ? "AND " + PREDICADO_PORTAL + " " : "") + "ORDER BY u.apellidos, u.nombres")
                .param("e", e).param("me", me.id()).query(ContactoDto.class).list();
    }

    @Transactional
    public long enviarMensaje(long e, long aUsuarioId, String asunto, String cuerpo) {
        AuthUser me = Tenant.user();
        if (aUsuarioId == me.id()) throw ApiException.badRequest("No puede enviarse un mensaje a si mismo");
        Integer ok = jdbc.sql("SELECT COUNT(*) FROM usuario u WHERE u.id = :a AND u.empresa_id = :e AND u.activo = 1 "
                        + (soloPortal(me) ? "AND " + PREDICADO_PORTAL : ""))
                .param("a", aUsuarioId).param("e", e).query(Integer.class).single();
        if (ok == null || ok == 0) throw ApiException.badRequest("Destinatario no valido");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO mensaje (empresa_id, de_usuario_id, a_usuario_id, asunto, cuerpo) VALUES (:e, :de, :a, :s, :c)")
                .param("e", e).param("de", me.id()).param("a", aUsuarioId).param("s", asunto.trim()).param("c", cuerpo.trim()).update(kh);
        return kh.getKey().longValue();
    }

    private static final String SEL_MSG = "SELECT m.id, m.de_usuario_id, CONCAT_WS(' ', ud.nombres, ud.apellidos) AS de, m.a_usuario_id, "
            + "CONCAT_WS(' ', ua.nombres, ua.apellidos) AS para, m.asunto, m.cuerpo, m.creado_en, m.leido_en "
            + "FROM mensaje m JOIN usuario ud ON ud.id = m.de_usuario_id JOIN usuario ua ON ua.id = m.a_usuario_id ";

    public List<MensajeDto> mensajes(long e, boolean enviados) {
        long yo = Tenant.user().id();
        String filtro = enviados ? "m.de_usuario_id = :yo AND m.oculto_de = 0" : "m.a_usuario_id = :yo AND m.oculto_a = 0";
        return jdbc.sql(SEL_MSG + "WHERE m.empresa_id = :e AND " + filtro + " ORDER BY m.creado_en DESC, m.id DESC LIMIT 200")
                .param("e", e).param("yo", yo).query(MensajeDto.class).list();
    }

    public int noLeidos(long e) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM mensaje WHERE empresa_id = :e AND a_usuario_id = :yo AND leido_en IS NULL AND oculto_a = 0")
                .param("e", e).param("yo", Tenant.user().id()).query(Integer.class).single();
        return n == null ? 0 : n;
    }

    /** Lee un mensaje propio (enviado o recibido); si el usuario es el destinatario lo marca como leido. */
    @Transactional
    public MensajeDto mensaje(long e, long id) {
        long yo = Tenant.user().id();
        List<MensajeDto> l = jdbc.sql(SEL_MSG + "WHERE m.id = :id AND m.empresa_id = :e AND (m.de_usuario_id = :yo OR m.a_usuario_id = :yo)")
                .param("id", id).param("e", e).param("yo", yo).query(MensajeDto.class).list();
        if (l.isEmpty()) throw ApiException.notFound("Mensaje no encontrado");
        MensajeDto m = l.get(0);
        if (m.aUsuarioId() == yo && m.leidoEn() == null) {
            jdbc.sql("UPDATE mensaje SET leido_en = CURRENT_TIMESTAMP(3) WHERE id = :id").param("id", id).update();
            m = new MensajeDto(m.id(), m.deUsuarioId(), m.de(), m.aUsuarioId(), m.para(), m.asunto(), m.cuerpo(), m.creadoEn(), LocalDateTime.now());
        }
        return m;
    }

    @Transactional
    public void eliminarMensaje(long e, long id) {
        long yo = Tenant.user().id();
        int n = jdbc.sql("UPDATE mensaje SET oculto_de = IF(de_usuario_id = :yo, 1, oculto_de), oculto_a = IF(a_usuario_id = :yo, 1, oculto_a) "
                        + "WHERE id = :id AND empresa_id = :e AND (de_usuario_id = :yo OR a_usuario_id = :yo)")
                .param("id", id).param("e", e).param("yo", yo).update();
        if (n == 0) throw ApiException.notFound("Mensaje no encontrado");
    }

    // ---------------- Notificaciones ----------------
    public List<NotificacionDto> notificaciones(long e, String estado) {
        return jdbc.sql("SELECT id, canal, destino, asunto, cuerpo, origen_tipo, origen_id, estado, proveedor, intentos, error, creado_en, enviado_en "
                        + "FROM notificacion WHERE empresa_id = :e AND (:s IS NULL OR estado = :s) ORDER BY id DESC LIMIT 300")
                .param("e", e).param("s", estado == null || estado.isBlank() ? null : estado).query(NotificacionDto.class).list();
    }

    public Map<String, Integer> resumenNotificaciones(long e) {
        Map<String, Integer> r = new LinkedHashMap<>();
        r.put("PENDIENTE", 0); r.put("ENVIADA", 0); r.put("ERROR", 0);
        jdbc.sql("SELECT estado, COUNT(*) AS n FROM notificacion WHERE empresa_id = :e GROUP BY estado").param("e", e).query().listOfRows()
                .forEach(f -> r.put((String) f.get("estado"), ((Number) f.get("n")).intValue()));
        return r;
    }

    /**
     * Procesa la cola. Modo SIMULADO (por defecto): marca como enviadas sin contactar a ningun proveedor.
     * Cualquier otro modo exige un proveedor real (SMTP, WhatsApp Business, SMS) que aun no esta configurado: queda en ERROR.
     */
    @Transactional
    public Map<String, Object> procesar(long e) {
        List<NotifPend> pend = jdbc.sql("SELECT id, canal FROM notificacion WHERE empresa_id = :e AND (estado = 'PENDIENTE' OR (estado = 'ERROR' AND intentos < 3)) ORDER BY id LIMIT 500")
                .param("e", e).query(NotifPend.class).list();
        int enviadas = 0, errores = 0;
        boolean simulado = "SIMULADO".equalsIgnoreCase(modoEnvio);
        for (NotifPend p : pend) {
            if (simulado) {
                jdbc.sql("UPDATE notificacion SET estado = 'ENVIADA', proveedor = 'SIMULADO', intentos = intentos + 1, error = NULL, enviado_en = CURRENT_TIMESTAMP(3) WHERE id = :id")
                        .param("id", p.id()).update();
                enviadas++;
            } else {
                jdbc.sql("UPDATE notificacion SET estado = 'ERROR', intentos = intentos + 1, error = :m WHERE id = :id")
                        .param("m", "Proveedor de " + p.canal() + " no configurado (modo " + modoEnvio + ")").param("id", p.id()).update();
                errores++;
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("modo", simulado ? "SIMULADO" : modoEnvio);
        r.put("procesadas", pend.size());
        r.put("enviadas", enviadas);
        r.put("errores", errores);
        return r;
    }

    /** Encola recordatorios de cuotas vencidas para el apoderado responsable de pago (idempotente por cuota + canal + destino). */
    @Transactional
    public int recordatoriosCobranza(long e, String canal) {
        String c = canal == null || canal.isBlank() ? "EMAIL" : canal.toUpperCase();
        if (!Set.of("EMAIL", "WHATSAPP", "SMS").contains(c)) throw ApiException.badRequest("Canal invalido: EMAIL, WHATSAPP o SMS");
        int n = jdbc.sql("INSERT IGNORE INTO notificacion (empresa_id, canal, destino, asunto, cuerpo, origen_tipo, origen_id) "
                        + "SELECT q.empresa_id, :c, CASE WHEN :c = 'EMAIL' THEN a.email ELSE a.telefono END, "
                        + "CASE WHEN :c = 'EMAIL' THEN 'Recordatorio de pago' ELSE NULL END, "
                        + "LEFT(CONCAT('Estimado apoderado: la cuota \"', q.descripcion, '\" de ', al.nombres, ' ', al.apellido_paterno, ' vencio el ', "
                        + "DATE_FORMAT(q.fecha_vencimiento, '%d/%m/%Y'), '. Saldo pendiente: S/ ', FORMAT(q.monto - q.descuento - q.monto_pagado, 2), '.'), 1000), "
                        + "'CUOTA_VENC', q.id "
                        + "FROM cuota q JOIN alumno al ON al.id = q.alumno_id JOIN alumno_apoderado aa ON aa.alumno_id = q.alumno_id AND aa.es_responsable_pago = 1 "
                        + "JOIN apoderado a ON a.id = aa.apoderado_id "
                        + "WHERE q.empresa_id = :e AND q.estado IN ('PENDIENTE','PARCIAL') AND q.fecha_vencimiento < CURDATE() "
                        + "AND q.monto - q.descuento - q.monto_pagado > 0 "
                        + "AND (CASE WHEN :c = 'EMAIL' THEN a.email ELSE a.telefono END) IS NOT NULL "
                        + "AND TRIM(CASE WHEN :c = 'EMAIL' THEN a.email ELSE a.telefono END) <> ''")
                .param("e", e).param("c", c).update();
        audit.registrar(e, "RECORDATORIOS", "notificacion", null, Map.of("canal", c, "encoladas", n));
        return n;
    }

    /** TINYINT(1) llega como Boolean (driver MySQL) o como numero segun la configuracion. */
    private static boolean bool(Object o) {
        if (o instanceof Boolean b) return b;
        return o instanceof Number n && n.intValue() != 0;
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
