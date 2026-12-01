package com.premium.erp.core.auditoria;

import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auditoria")
public class AuditoriaController {
    private final JdbcClient jdbc;

    public AuditoriaController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record AuditoriaDto(Long id, Long empresaId, Long usuarioId, String accion, String entidad,
                               String entidadId, String detalle, String ip, LocalDateTime fecha) {}

    @GetMapping
    @PreAuthorize("hasAuthority('auditoria.read')")
    public List<AuditoriaDto> listar(@RequestParam(required = false) Long empresaId,
                                     @RequestParam(required = false) String entidad,
                                     @RequestParam(defaultValue = "100") int limite) {
        AuthUser u = Tenant.user();
        Long e = u.empresaId() != null ? u.empresaId() : empresaId; // superadmin: sin filtro si no indica empresa
        int lim = Math.min(Math.max(limite, 1), 500);
        return jdbc.sql("SELECT id, empresa_id, usuario_id, accion, entidad, entidad_id, detalle, ip, fecha "
                        + "FROM auditoria WHERE (:e IS NULL OR empresa_id = :e) AND (:en IS NULL OR entidad = :en) "
                        + "ORDER BY id DESC LIMIT " + lim)
                .param("e", e)
                .param("en", entidad)
                .query(AuditoriaDto.class)
                .list();
    }
}
