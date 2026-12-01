package com.premium.erp.finanzas;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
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
@RequestMapping("/api/v1/compras")
public class ComprasController {
    private static final String LEER = "hasAuthority('finanzas.read')";
    private static final String GESTIONAR = "hasAuthority('finanzas.manage')";

    private final ComprasService service;

    public ComprasController(ComprasService service) {
        this.service = service;
    }

    public record ProveedorNuevo(@Size(max = 12) String tipoDoc, @NotBlank @Size(max = 20) String nroDoc,
                                 @NotBlank @Size(max = 200) String razonSocial, @Size(max = 120) String contacto,
                                 @Size(max = 30) String telefono, @Email @Size(max = 150) String email,
                                 @Size(max = 300) String direccion) {}
    public record ProveedorEdicion(@NotBlank @Size(max = 200) String razonSocial, @Size(max = 120) String contacto,
                                   @Size(max = 30) String telefono, @Email @Size(max = 150) String email,
                                   @Size(max = 300) String direccion, boolean activo) {}
    public record CuentaNueva(@NotNull Long proveedorId, @NotBlank @Size(max = 40) String documento,
                              @NotBlank @Size(max = 200) String descripcion, @NotNull LocalDate fechaEmision,
                              @NotNull LocalDate fechaVencimiento, @NotNull @DecimalMin("0.01") BigDecimal monto) {}
    public record PagoRequest(@NotNull @DecimalMin("0.01") BigDecimal monto, @NotBlank String medio,
                              @Size(max = 60) String referencia, Long bancoCuentaId) {}

    // ---- proveedores ----
    @GetMapping("/proveedores") @PreAuthorize(LEER)
    public List<ComprasService.ProveedorDto> proveedores(@RequestParam(required = false) String q,
                                                         @RequestParam(defaultValue = "false") boolean soloActivos,
                                                         @RequestParam(required = false) Long empresaId) {
        return service.proveedores(Tenant.empresaId(empresaId), q, soloActivos);
    }

    @PostMapping("/proveedores") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearProveedor(@Valid @RequestBody ProveedorNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearProveedor(Tenant.empresaId(empresaId), r.tipoDoc(), r.nroDoc(), r.razonSocial(),
                r.contacto(), r.telefono(), r.email(), r.direccion()));
    }

    @PutMapping("/proveedores/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> editarProveedor(@PathVariable long id, @Valid @RequestBody ProveedorEdicion r,
                                               @RequestParam(required = false) Long empresaId) {
        service.actualizarProveedor(Tenant.empresaId(empresaId), id, r.razonSocial(), r.contacto(), r.telefono(),
                r.email(), r.direccion(), r.activo());
        return Map.of("status", "ok");
    }

    // ---- cuentas por pagar ----
    @GetMapping("/cuentas") @PreAuthorize(LEER)
    public List<ComprasService.CuentaPagarDto> cuentas(@RequestParam(required = false) String estado,
                                                       @RequestParam(required = false) Long proveedorId,
                                                       @RequestParam(defaultValue = "false") boolean soloVencidas,
                                                       @RequestParam(required = false) Long empresaId) {
        return service.cuentas(Tenant.empresaId(empresaId), estado, proveedorId, soloVencidas);
    }

    @GetMapping("/cuentas/resumen") @PreAuthorize(LEER)
    public ComprasService.ResumenCxp resumen(@RequestParam(required = false) Long empresaId) {
        return service.resumen(Tenant.empresaId(empresaId));
    }

    @PostMapping("/cuentas") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearCuenta(@Valid @RequestBody CuentaNueva r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearCuenta(Tenant.empresaId(empresaId), r.proveedorId(), r.documento(), r.descripcion(),
                r.fechaEmision(), r.fechaVencimiento(), r.monto()));
    }

    @PostMapping("/cuentas/{id}/pagos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Object> pagar(@PathVariable long id, @Valid @RequestBody PagoRequest r,
                                     @RequestParam(required = false) Long empresaId) {
        return service.pagar(Tenant.empresaId(empresaId), id, r.monto(), r.medio(), r.referencia(), r.bancoCuentaId());
    }

    @PatchMapping("/cuentas/{id}/anular") @PreAuthorize(GESTIONAR)
    public Map<String, String> anular(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.anular(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }
}
