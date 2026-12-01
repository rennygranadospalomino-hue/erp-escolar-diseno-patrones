package com.premium.erp.contabilidad;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/contabilidad")
public class ContabilidadController {
    private static final String LEER = "hasAuthority('contabilidad.read')";
    private static final String GESTIONAR = "hasAuthority('contabilidad.manage')";

    private final ContabilidadService service;

    public ContabilidadController(ContabilidadService service) {
        this.service = service;
    }

    public record CuentaNueva(@NotBlank @Size(max = 20) String codigo, @NotBlank @Size(max = 150) String nombre,
                              @NotBlank String tipo, Boolean aceptaMovimiento) {}
    public record Linea(@NotNull Long cuentaId, @DecimalMin("0") BigDecimal debe, @DecimalMin("0") BigDecimal haber,
                        @Size(max = 200) String glosa) {}
    public record AsientoNuevo(@NotNull LocalDate fecha, @NotBlank @Size(max = 250) String glosa, @NotEmpty @Valid List<Linea> lineas) {}

    @GetMapping("/cuentas") @PreAuthorize(LEER)
    public List<ContabilidadService.CuentaDto> cuentas(@RequestParam(required = false) Long empresaId) {
        return service.cuentas(Tenant.empresaId(empresaId));
    }

    @PostMapping("/cuentas") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearCuenta(@Valid @RequestBody CuentaNueva r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearCuenta(Tenant.empresaId(empresaId), r.codigo(), r.nombre(), r.tipo(),
                r.aceptaMovimiento() == null || r.aceptaMovimiento()));
    }

    @PostMapping("/cuentas/plantilla-pcge") @PreAuthorize(GESTIONAR)
    public Map<String, Integer> plantilla(@RequestParam(required = false) Long empresaId) {
        return Map.of("creadas", service.cargarPlantilla(Tenant.empresaId(empresaId)));
    }

    @GetMapping("/asientos") @PreAuthorize(LEER)
    public List<ContabilidadService.AsientoResumen> asientos(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) String origen, @RequestParam(required = false) Long empresaId) {
        return service.asientos(Tenant.empresaId(empresaId), desde, hasta, origen);
    }

    @GetMapping("/asientos/{id}") @PreAuthorize(LEER)
    public ContabilidadService.AsientoDetalle asiento(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.asiento(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/asientos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearAsiento(@Valid @RequestBody AsientoNuevo r, @RequestParam(required = false) Long empresaId) {
        List<ContabilidadService.LineaNueva> ls = r.lineas().stream()
                .map(l -> new ContabilidadService.LineaNueva(l.cuentaId(), l.debe(), l.haber(), l.glosa())).toList();
        return Map.of("id", service.crearAsiento(Tenant.empresaId(empresaId), r.fecha(), r.glosa(), ls));
    }

    @PatchMapping("/asientos/{id}/anular") @PreAuthorize(GESTIONAR)
    public Map<String, String> anular(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.anular(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    @PostMapping("/asientos/generar") @PreAuthorize(GESTIONAR)
    public Map<String, Integer> generar(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                        @RequestParam(required = false) Long empresaId) {
        return service.generar(Tenant.empresaId(empresaId), desde, hasta);
    }

    @GetMapping("/balance") @PreAuthorize(LEER)
    public ContabilidadService.Balance balance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long empresaId) {
        return service.balance(Tenant.empresaId(empresaId), desde, hasta);
    }

    @GetMapping("/mayor") @PreAuthorize(LEER)
    public List<ContabilidadService.MayorFila> mayor(@RequestParam Long cuentaId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long empresaId) {
        return service.mayor(Tenant.empresaId(empresaId), cuentaId, desde, hasta);
    }

    @GetMapping("/resultados") @PreAuthorize(LEER)
    public ContabilidadService.Resultados resultados(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long empresaId) {
        return service.resultados(Tenant.empresaId(empresaId), desde, hasta);
    }
}
