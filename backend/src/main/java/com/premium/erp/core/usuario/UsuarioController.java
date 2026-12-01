package com.premium.erp.core.usuario;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/usuarios")
public class UsuarioController {
    private final UsuarioService service;

    public UsuarioController(UsuarioService service) {
        this.service = service;
    }

    public record UsuarioNuevo(@NotBlank @Size(min = 3, max = 60) String username,
                               @NotBlank @Email @Size(max = 150) String email,
                               @NotBlank @Size(min = 8, max = 72) String password,
                               @NotBlank @Size(max = 120) String nombres,
                               @NotBlank @Size(max = 120) String apellidos,
                               List<String> roles, List<Long> sucursalIds) {}

    public record UsuarioEdicion(@NotBlank @Email @Size(max = 150) String email,
                                 @NotBlank @Size(max = 120) String nombres,
                                 @NotBlank @Size(max = 120) String apellidos,
                                 List<String> roles, List<Long> sucursalIds) {}

    public record NuevaPassword(@NotBlank @Size(min = 8, max = 72) String password) {}

    @GetMapping
    @PreAuthorize("hasAuthority('usuarios.read')")
    public List<UsuarioService.UsuarioDto> listar(@RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('usuarios.read')")
    public UsuarioService.UsuarioDto obtener(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.obtener(Tenant.empresaId(empresaId), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('usuarios.manage')")
    public Map<String, Long> crear(@Valid @RequestBody UsuarioNuevo r, @RequestParam(required = false) Long empresaId) {
        long id = service.crear(Tenant.empresaId(empresaId), r.username(), r.email(), r.password(),
                r.nombres(), r.apellidos(), r.roles(), r.sucursalIds());
        return Map.of("id", id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('usuarios.manage')")
    public UsuarioService.UsuarioDto actualizar(@PathVariable long id, @Valid @RequestBody UsuarioEdicion r,
                                                @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        service.actualizar(e, id, r.email(), r.nombres(), r.apellidos(), r.roles(), r.sucursalIds());
        return service.obtener(e, id);
    }

    @PatchMapping("/{id}/activo")
    @PreAuthorize("hasAuthority('usuarios.manage')")
    public Map<String, String> activo(@PathVariable long id, @RequestParam boolean valor,
                                      @RequestParam(required = false) Long empresaId) {
        service.cambiarActivo(Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('usuarios.manage')")
    public Map<String, String> reset(@PathVariable long id, @Valid @RequestBody NuevaPassword r,
                                     @RequestParam(required = false) Long empresaId) {
        service.resetPassword(Tenant.empresaId(empresaId), id, r.password());
        return Map.of("status", "ok");
    }
}
