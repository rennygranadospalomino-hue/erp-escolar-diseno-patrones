package com.premium.erp.core.empresa;

import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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
@RequestMapping("/api/v1/empresas")
public class EmpresaController {
    private final EmpresaService service;

    public EmpresaController(EmpresaService service) {
        this.service = service;
    }

    public record EmpresaNueva(
            @NotBlank @Size(max = 20) String ruc,
            @NotBlank @Size(max = 200) String razonSocial,
            @Size(max = 200) String nombreComercial,
            @Size(max = 300) String direccion,
            @Size(max = 30) String telefono,
            @Email @Size(max = 150) String email,
            @NotBlank @Size(min = 3, max = 60) String adminUsername,
            @NotBlank @Email @Size(max = 150) String adminEmail,
            @NotBlank @Size(min = 8, max = 72) String adminPassword,
            @NotBlank @Size(max = 120) String adminNombres,
            @NotBlank @Size(max = 120) String adminApellidos,
            @Size(max = 30) String planCodigo) {}

    public record EmpresaEdicion(
            @NotBlank @Size(max = 200) String razonSocial,
            @Size(max = 200) String nombreComercial,
            @Size(max = 300) String direccion,
            @Size(max = 30) String telefono,
            @Email @Size(max = 150) String email,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String moneda,
            @NotBlank @Size(max = 60) String zonaHoraria) {}

    // ---- plataforma (superadmin) ----

    @GetMapping
    @PreAuthorize("hasAuthority('empresas.manage')")
    public List<EmpresaService.EmpresaDto> listar() {
        return service.listar();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('empresas.manage')")
    public Map<String, Long> crear(@Valid @RequestBody EmpresaNueva r) {
        long id = service.crear(r.ruc(), r.razonSocial(), r.nombreComercial(), r.direccion(), r.telefono(), r.email(),
                r.adminUsername(), r.adminEmail(), r.adminPassword(), r.adminNombres(), r.adminApellidos(), r.planCodigo());
        return Map.of("id", id);
    }

    @PatchMapping("/{id}/activo")
    @PreAuthorize("hasAuthority('empresas.manage')")
    public Map<String, String> activo(@PathVariable long id, @RequestParam boolean valor) {
        service.cambiarActivo(id, valor);
        return Map.of("status", "ok");
    }

    // ---- empresa del usuario actual ----

    @GetMapping("/mi-empresa")
    public EmpresaService.EmpresaDto miEmpresa() {
        return service.obtener(empresaPropia());
    }

    @PutMapping("/mi-empresa")
    @PreAuthorize("hasAuthority('empresa.editar')")
    public EmpresaService.EmpresaDto editarMiEmpresa(@Valid @RequestBody EmpresaEdicion r) {
        long id = empresaPropia();
        service.actualizar(id, r.razonSocial(), r.nombreComercial(), r.direccion(), r.telefono(), r.email(),
                r.moneda(), r.zonaHoraria());
        return service.obtener(id);
    }

    // ---- por id (superadmin) ----

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('empresas.manage')")
    public EmpresaService.EmpresaDto obtener(@PathVariable long id) {
        return service.obtener(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('empresas.manage')")
    public EmpresaService.EmpresaDto actualizar(@PathVariable long id, @Valid @RequestBody EmpresaEdicion r) {
        service.actualizar(id, r.razonSocial(), r.nombreComercial(), r.direccion(), r.telefono(), r.email(),
                r.moneda(), r.zonaHoraria());
        return service.obtener(id);
    }

    private long empresaPropia() {
        AuthUser u = Tenant.user();
        if (u.empresaId() == null) throw ApiException.badRequest("El superadmin no pertenece a una empresa; use /empresas/{id}");
        return u.empresaId();
    }
}
