package com.premium.erp.core.sucursal;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/sucursales")
public class SucursalController {
    private final SucursalService service;

    public SucursalController(SucursalService service) {
        this.service = service;
    }

    public record SucursalNueva(@NotBlank @Size(max = 20) String codigo, @NotBlank @Size(max = 150) String nombre,
                                @Size(max = 300) String direccion, @Size(max = 30) String telefono,
                                boolean esPrincipal) {}

    public record SucursalEdicion(@NotBlank @Size(max = 150) String nombre, @Size(max = 300) String direccion,
                                  @Size(max = 30) String telefono, boolean esPrincipal) {}

    @GetMapping
    @PreAuthorize("hasAuthority('sucursales.read')")
    public List<SucursalService.SucursalDto> listar(@RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('sucursales.read')")
    public SucursalService.SucursalDto obtener(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.obtener(Tenant.empresaId(empresaId), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('sucursales.manage')")
    public Map<String, Long> crear(@Valid @RequestBody SucursalNueva r, @RequestParam(required = false) Long empresaId) {
        long id = service.crear(Tenant.empresaId(empresaId), r.codigo(), r.nombre(), r.direccion(), r.telefono(), r.esPrincipal());
        return Map.of("id", id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('sucursales.manage')")
    public SucursalService.SucursalDto actualizar(@PathVariable long id, @Valid @RequestBody SucursalEdicion r,
                                                  @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        service.actualizar(e, id, r.nombre(), r.direccion(), r.telefono(), r.esPrincipal());
        return service.obtener(e, id);
    }

    @PatchMapping("/{id}/activo")
    @PreAuthorize("hasAuthority('sucursales.manage')")
    public Map<String, String> activo(@PathVariable long id, @RequestParam boolean valor,
                                      @RequestParam(required = false) Long empresaId) {
        service.cambiarActivo(Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }
}
