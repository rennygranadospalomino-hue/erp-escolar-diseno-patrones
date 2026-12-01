package com.premium.erp.core.rol;

import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class RolController {
    private final JdbcClient jdbc;

    public RolController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record RolDto(Long id, Long empresaId, String codigo, String nombre, boolean esSistema) {}
    public record PermisoDto(Long id, String codigo, String modulo, String descripcion) {}

    /** Roles que el usuario actual puede asignar (SUPERADMIN nunca se ofrece). */
    @GetMapping("/roles")
    @PreAuthorize("hasAnyAuthority('usuarios.read','roles.manage')")
    public List<RolDto> roles() {
        AuthUser u = Tenant.user();
        return jdbc.sql("SELECT id, empresa_id, codigo, nombre, es_sistema FROM rol "
                        + "WHERE activo = 1 AND codigo <> 'SUPERADMIN' AND (empresa_id IS NULL OR empresa_id = :e) "
                        + "ORDER BY es_sistema DESC, nombre")
                .param("e", u.empresaId())
                .query(RolDto.class).list();
    }

    @GetMapping("/permisos")
    @PreAuthorize("hasAuthority('roles.manage')")
    public List<PermisoDto> permisos() {
        return jdbc.sql("SELECT id, codigo, modulo, descripcion FROM permiso ORDER BY modulo, codigo")
                .query(PermisoDto.class).list();
    }
}
