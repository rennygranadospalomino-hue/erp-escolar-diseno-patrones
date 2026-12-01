package com.premium.erp.core.auth;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.JwtService;
import com.premium.erp.shared.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private static final int MAX_INTENTOS = 5;
    private static final int BLOQUEO_MINUTOS = 15;

    private static final String SELECT_USUARIO =
            "SELECT u.id, u.empresa_id, u.username, u.password_hash, u.nombres, u.apellidos, u.activo, "
          + "u.intentos_fallidos, (u.bloqueado_hasta IS NOT NULL AND u.bloqueado_hasta > NOW(3)) AS bloqueado, "
          + "(u.empresa_id IS NULL OR e.activo = 1) AS empresa_activa "
          + "FROM usuario u LEFT JOIN empresa e ON e.id = u.empresa_id ";

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AuditService audit;
    private final int refreshDays;
    private final String hashFalso;
    private final SecureRandom random = new SecureRandom();

    public AuthService(JdbcClient jdbc, PasswordEncoder encoder, JwtService jwt, AuditService audit,
                       @Value("${app.jwt.refresh-days:7}") int refreshDays) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.jwt = jwt;
        this.audit = audit;
        this.refreshDays = refreshDays;
        this.hashFalso = encoder.encode("no-existe"); // iguala el tiempo de respuesta si el usuario no existe
    }

    public record UsuarioAuth(Long id, Long empresaId, String username, String passwordHash, String nombres,
                              String apellidos, boolean activo, int intentosFallidos, boolean bloqueado,
                              boolean empresaActiva) {}

    public record UserInfo(Long id, Long empresaId, String username, String nombres, String apellidos,
                           List<String> roles, List<String> permisos) {}

    public record RefreshRow(Long id, Long usuarioId) {}

    public record LoginResponse(String accessToken, String refreshToken, long expiresIn, UserInfo user) {}

    public LoginResponse login(String login, String password) {
        UsuarioAuth u = jdbc.sql(SELECT_USUARIO + "WHERE u.username = :l OR u.email = :l")
                .param("l", login.trim())
                .query(UsuarioAuth.class).optional().orElse(null);
        if (u == null) {
            encoder.matches(password, hashFalso);
            throw ApiException.unauthorized("Credenciales invalidas");
        }
        if (u.bloqueado()) {
            throw new ApiException(HttpStatus.LOCKED,
                    "Cuenta bloqueada temporalmente por intentos fallidos. Intente mas tarde.");
        }
        if (!encoder.matches(password, u.passwordHash())) {
            registrarFallo(u);
            throw ApiException.unauthorized("Credenciales invalidas");
        }
        if (!u.activo() || !u.empresaActiva()) {
            throw ApiException.forbidden("Usuario o empresa inactivos");
        }
        jdbc.sql("UPDATE usuario SET intentos_fallidos = 0, bloqueado_hasta = NULL, ultimo_acceso = NOW(3) WHERE id = :id")
                .param("id", u.id()).update();
        audit.registrar(u.empresaId(), u.id(), "LOGIN", "usuario", u.id(), null);
        return emitir(u);
    }

    private void registrarFallo(UsuarioAuth u) {
        boolean bloquear = u.intentosFallidos() + 1 >= MAX_INTENTOS;
        jdbc.sql("UPDATE usuario SET intentos_fallidos = IF(:b, 0, intentos_fallidos + 1), "
                        + "bloqueado_hasta = IF(:b, DATE_ADD(NOW(3), INTERVAL " + BLOQUEO_MINUTOS + " MINUTE), bloqueado_hasta) "
                        + "WHERE id = :id")
                .param("b", bloquear).param("id", u.id()).update();
        audit.registrar(u.empresaId(), u.id(), bloquear ? "LOGIN_BLOQUEO" : "LOGIN_FALLIDO", "usuario", u.id(), null);
    }

    @Transactional
    public LoginResponse refresh(String refreshToken) {
        RefreshRow fila = jdbc.sql("SELECT id, usuario_id FROM refresh_token "
                        + "WHERE token_hash = :h AND revocado = 0 AND expira_en > NOW(3)")
                .param("h", sha256(refreshToken)).query(RefreshRow.class).optional()
                .orElseThrow(() -> ApiException.unauthorized("Sesion expirada"));
        Long tokenId = fila.id();
        Long usuarioId = fila.usuarioId();
        jdbc.sql("UPDATE refresh_token SET revocado = 1 WHERE id = :id").param("id", tokenId).update();
        UsuarioAuth u = jdbc.sql(SELECT_USUARIO + "WHERE u.id = :id").param("id", usuarioId)
                .query(UsuarioAuth.class).optional().orElse(null);
        if (u == null || !u.activo() || !u.empresaActiva()) throw ApiException.unauthorized("Sesion expirada");
        return emitir(u);
    }

    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) return;
        jdbc.sql("UPDATE refresh_token SET revocado = 1 WHERE token_hash = :h")
                .param("h", sha256(refreshToken)).update();
    }

    public UserInfo me(long usuarioId) {
        UsuarioAuth u = jdbc.sql(SELECT_USUARIO + "WHERE u.id = :id").param("id", usuarioId)
                .query(UsuarioAuth.class).optional()
                .orElseThrow(() -> ApiException.unauthorized("Usuario no encontrado"));
        return info(u, roles(u.id()), permisos(u.id()));
    }

    @Transactional
    public void cambiarPassword(long usuarioId, String actual, String nueva) {
        UsuarioAuth u = jdbc.sql(SELECT_USUARIO + "WHERE u.id = :id").param("id", usuarioId)
                .query(UsuarioAuth.class).single();
        if (!encoder.matches(actual, u.passwordHash())) throw ApiException.badRequest("La contrasena actual no es correcta");
        jdbc.sql("UPDATE usuario SET password_hash = :h, modificado_en = NOW(3) WHERE id = :id")
                .param("h", encoder.encode(nueva)).param("id", usuarioId).update();
        jdbc.sql("UPDATE refresh_token SET revocado = 1 WHERE usuario_id = :id").param("id", usuarioId).update();
        audit.registrar(u.empresaId(), usuarioId, "CAMBIO_PASSWORD", "usuario", usuarioId, null);
    }

    // ---- internos ----

    private LoginResponse emitir(UsuarioAuth u) {
        List<String> roles = roles(u.id());
        List<String> permisos = permisos(u.id());
        String access = jwt.crearAccessToken(u.id(), u.empresaId(), u.username(), roles, permisos);
        byte[] rnd = new byte[32];
        random.nextBytes(rnd);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(rnd);
        jdbc.sql("INSERT INTO refresh_token (usuario_id, token_hash, expira_en) "
                        + "VALUES (:u, :h, DATE_ADD(NOW(3), INTERVAL " + refreshDays + " DAY))")
                .param("u", u.id()).param("h", sha256(refresh)).update();
        return new LoginResponse(access, refresh, jwt.expiresInSeconds(), info(u, roles, permisos));
    }

    private UserInfo info(UsuarioAuth u, List<String> roles, List<String> permisos) {
        return new UserInfo(u.id(), u.empresaId(), u.username(), u.nombres(), u.apellidos(), roles, permisos);
    }

    private List<String> roles(long usuarioId) {
        return jdbc.sql("SELECT DISTINCT r.codigo FROM usuario_rol ur JOIN rol r ON r.id = ur.rol_id "
                        + "WHERE ur.usuario_id = :id AND r.activo = 1 ORDER BY r.codigo")
                .param("id", usuarioId).query(String.class).list();
    }

    private List<String> permisos(long usuarioId) {
        return jdbc.sql("SELECT DISTINCT p.codigo FROM usuario_rol ur JOIN rol r ON r.id = ur.rol_id "
                        + "JOIN rol_permiso rp ON rp.rol_id = r.id JOIN permiso p ON p.id = rp.permiso_id "
                        + "WHERE ur.usuario_id = :id AND r.activo = 1 ORDER BY p.codigo")
                .param("id", usuarioId).query(String.class).list();
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
