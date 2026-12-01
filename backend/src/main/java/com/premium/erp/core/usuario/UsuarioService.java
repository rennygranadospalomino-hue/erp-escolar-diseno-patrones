package com.premium.erp.core.usuario;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsuarioService {
    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final com.premium.erp.saas.SaasService saas;

    public UsuarioService(JdbcClient jdbc, PasswordEncoder encoder, AuditService audit, com.premium.erp.saas.SaasService saas) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.audit = audit;
        this.saas = saas;
    }

    public record UsuarioRow(Long id, Long empresaId, String username, String email, String nombres,
                             String apellidos, boolean activo, LocalDateTime ultimoAcceso) {}
    public record UsuarioDto(Long id, Long empresaId, String username, String email, String nombres,
                             String apellidos, boolean activo, LocalDateTime ultimoAcceso,
                             List<String> roles, List<Long> sucursalIds) {}
    public record UsuarioRolRow(Long usuarioId, String codigo) {}
    public record UsuarioSucursalRow(Long usuarioId, Long sucursalId) {}

    private static final String COLS =
            "u.id, u.empresa_id, u.username, u.email, u.nombres, u.apellidos, u.activo, u.ultimo_acceso";

    public List<UsuarioDto> listar(long empresaId) {
        List<UsuarioRow> filas = jdbc.sql("SELECT " + COLS + " FROM usuario u WHERE u.empresa_id = :e ORDER BY u.apellidos, u.nombres")
                .param("e", empresaId).query(UsuarioRow.class).list();
        Map<Long, List<String>> roles = jdbc.sql("SELECT ur.usuario_id, r.codigo FROM usuario_rol ur "
                        + "JOIN rol r ON r.id = ur.rol_id JOIN usuario u ON u.id = ur.usuario_id WHERE u.empresa_id = :e")
                .param("e", empresaId).query(UsuarioRolRow.class).list().stream()
                .collect(Collectors.groupingBy(UsuarioRolRow::usuarioId,
                        Collectors.mapping(UsuarioRolRow::codigo, Collectors.toList())));
        Map<Long, List<Long>> sucs = jdbc.sql("SELECT us.usuario_id, us.sucursal_id FROM usuario_sucursal us "
                        + "JOIN usuario u ON u.id = us.usuario_id WHERE u.empresa_id = :e")
                .param("e", empresaId).query(UsuarioSucursalRow.class).list().stream()
                .collect(Collectors.groupingBy(UsuarioSucursalRow::usuarioId,
                        Collectors.mapping(UsuarioSucursalRow::sucursalId, Collectors.toList())));
        return filas.stream().map(f -> dto(f, roles.getOrDefault(f.id(), List.of()), sucs.getOrDefault(f.id(), List.of()))).toList();
    }

    public UsuarioDto obtener(long empresaId, long id) {
        UsuarioRow f = jdbc.sql("SELECT " + COLS + " FROM usuario u WHERE u.id = :id AND u.empresa_id = :e")
                .param("id", id).param("e", empresaId).query(UsuarioRow.class).optional()
                .orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
        List<String> roles = jdbc.sql("SELECT r.codigo FROM usuario_rol ur JOIN rol r ON r.id = ur.rol_id WHERE ur.usuario_id = :id")
                .param("id", id).query(String.class).list();
        List<Long> sucs = jdbc.sql("SELECT sucursal_id FROM usuario_sucursal WHERE usuario_id = :id")
                .param("id", id).query(Long.class).list();
        return dto(f, roles, sucs);
    }

    @Transactional
    public long crear(long empresaId, String username, String email, String password, String nombres,
                      String apellidos, List<String> roles, List<Long> sucursalIds) {
        saas.exigirCupoUsuario(empresaId, roles);
        List<Long> rolIds = resolverRoles(empresaId, roles);
        List<Long> sucIds = validarSucursales(empresaId, sucursalIds);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO usuario (empresa_id, username, email, password_hash, nombres, apellidos) "
                        + "VALUES (:e, :u, :em, :p, :n, :a)")
                .param("e", empresaId).param("u", username.trim()).param("em", email.trim())
                .param("p", encoder.encode(password)).param("n", nombres.trim()).param("a", apellidos.trim())
                .update(kh);
        long id = kh.getKey().longValue();
        asignarRoles(id, rolIds);
        asignarSucursales(id, sucIds);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("username", username.trim());
        det.put("roles", roles);
        audit.registrar(empresaId, "CREAR", "usuario", id, det);
        return id;
    }

    @Transactional
    public void actualizar(long empresaId, long id, String email, String nombres, String apellidos,
                           List<String> roles, List<Long> sucursalIds) {
        int n = jdbc.sql("UPDATE usuario SET email = :em, nombres = :n, apellidos = :a, modificado_en = NOW(3) "
                        + "WHERE id = :id AND empresa_id = :e")
                .param("em", email.trim()).param("n", nombres.trim()).param("a", apellidos.trim())
                .param("id", id).param("e", empresaId).update();
        if (n == 0) throw ApiException.notFound("Usuario no encontrado");
        if (roles != null) {
            List<Long> rolIds = resolverRoles(empresaId, roles);
            jdbc.sql("DELETE FROM usuario_rol WHERE usuario_id = :id").param("id", id).update();
            asignarRoles(id, rolIds);
        }
        if (sucursalIds != null) {
            List<Long> sucIds = validarSucursales(empresaId, sucursalIds);
            jdbc.sql("DELETE FROM usuario_sucursal WHERE usuario_id = :id").param("id", id).update();
            asignarSucursales(id, sucIds);
        }
        audit.registrar(empresaId, "EDITAR", "usuario", id, null);
    }

    @Transactional
    public void cambiarActivo(long empresaId, long id, boolean activo) {
        AuthUser actual = Tenant.user();
        if (!activo && actual.id() == id) throw ApiException.badRequest("No puede desactivar su propia cuenta");
        int n = jdbc.sql("UPDATE usuario SET activo = :a, modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("a", activo).param("id", id).param("e", empresaId).update();
        if (n == 0) throw ApiException.notFound("Usuario no encontrado");
        if (!activo) revocarSesiones(id);
        audit.registrar(empresaId, activo ? "ACTIVAR" : "DESACTIVAR", "usuario", id, null);
    }

    @Transactional
    public void resetPassword(long empresaId, long id, String nueva) {
        int n = jdbc.sql("UPDATE usuario SET password_hash = :h, intentos_fallidos = 0, bloqueado_hasta = NULL, "
                        + "modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("h", encoder.encode(nueva)).param("id", id).param("e", empresaId).update();
        if (n == 0) throw ApiException.notFound("Usuario no encontrado");
        revocarSesiones(id);
        audit.registrar(empresaId, "RESET_PASSWORD", "usuario", id, null);
    }

    // ---- internos ----

    private void revocarSesiones(long usuarioId) {
        jdbc.sql("UPDATE refresh_token SET revocado = 1 WHERE usuario_id = :id").param("id", usuarioId).update();
    }

    /** Convierte codigos de rol en ids, solo roles del sistema o de la empresa. SUPERADMIN nunca se asigna aqui. */
    private List<Long> resolverRoles(long empresaId, List<String> codigos) {
        if (codigos == null || codigos.isEmpty()) return List.of();
        Set<String> unicos = new HashSet<>(codigos);
        if (unicos.contains("SUPERADMIN")) throw ApiException.forbidden("No se puede asignar el rol SUPERADMIN");
        List<Long> ids = jdbc.sql("SELECT id FROM rol WHERE activo = 1 AND codigo IN (:c) AND (empresa_id IS NULL OR empresa_id = :e)")
                .param("c", unicos).param("e", empresaId).query(Long.class).list();
        if (ids.size() != unicos.size()) throw ApiException.badRequest("Algun rol indicado no existe");
        return ids;
    }

    private List<Long> validarSucursales(long empresaId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        Set<Long> unicos = new HashSet<>(ids);
        List<Long> ok = jdbc.sql("SELECT id FROM sucursal WHERE empresa_id = :e AND id IN (:ids)")
                .param("e", empresaId).param("ids", unicos).query(Long.class).list();
        if (ok.size() != unicos.size()) throw ApiException.badRequest("Alguna sucursal no pertenece a la empresa");
        return new ArrayList<>(unicos);
    }

    private void asignarRoles(long usuarioId, List<Long> rolIds) {
        for (Long r : rolIds) {
            jdbc.sql("INSERT INTO usuario_rol (usuario_id, rol_id) VALUES (:u, :r)").param("u", usuarioId).param("r", r).update();
        }
    }

    private void asignarSucursales(long usuarioId, List<Long> sucIds) {
        for (Long s : sucIds) {
            jdbc.sql("INSERT INTO usuario_sucursal (usuario_id, sucursal_id) VALUES (:u, :s)").param("u", usuarioId).param("s", s).update();
        }
    }

    private static UsuarioDto dto(UsuarioRow f, List<String> roles, List<Long> sucs) {
        return new UsuarioDto(f.id(), f.empresaId(), f.username(), f.email(), f.nombres(), f.apellidos(),
                f.activo(), f.ultimoAcceso(), roles, sucs);
    }
}
