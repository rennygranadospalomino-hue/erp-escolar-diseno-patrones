package com.premium.erp.finanzas;

import com.premium.erp.dominio.Cuota;
import com.premium.erp.dominio.ConceptoCobro;
import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
@RequestMapping("/api/v1/finanzas")
public class FinanzasController {
    private static final String LEER = "hasAuthority('finanzas.read')";
    private static final String GESTIONAR = "hasAuthority('finanzas.manage')";

    private final FinanzasService service;

    public FinanzasController(FinanzasService service) {
        this.service = service;
    }

    public record ConceptoNuevo(@NotBlank @Size(max = 20) String codigo, @NotBlank @Size(max = 100) String nombre,
                                @NotBlank String tipo, @NotNull @DecimalMin("0") BigDecimal montoDefecto) {}
    public record ConceptoEdicion(@NotBlank @Size(max = 100) String nombre, @NotBlank String tipo,
                                  @NotNull @DecimalMin("0") BigDecimal montoDefecto, boolean activo) {}
    public record GenerarCuotas(@NotNull Long anioEscolarId, @NotNull Long conceptoId, Long seccionId,
                                @NotNull @Min(1) @Max(12) Integer cantidad, @NotNull LocalDate primerVencimiento,
                                @DecimalMin("0") BigDecimal monto) {}
    public record Descuento(@NotNull @DecimalMin("0") BigDecimal descuento, @Size(max = 200) String motivo) {}

    // ---- conceptos ----
    @GetMapping("/conceptos") @PreAuthorize(LEER)
    public List<ConceptoCobro> conceptos(@RequestParam(required = false) Long empresaId) {
        return service.conceptos(Tenant.empresaId(empresaId));
    }

    @PostMapping("/conceptos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearConcepto(@Valid @RequestBody ConceptoNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearConcepto(Tenant.empresaId(empresaId), r.codigo(), r.nombre(), r.tipo(), r.montoDefecto()));
    }

    @PutMapping("/conceptos/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> editarConcepto(@PathVariable long id, @Valid @RequestBody ConceptoEdicion r,
                                              @RequestParam(required = false) Long empresaId) {
        service.actualizarConcepto(Tenant.empresaId(empresaId), id, r.nombre(), r.tipo(), r.montoDefecto(), r.activo());
        return Map.of("status", "ok");
    }

    // ---- cuotas ----
    @PostMapping("/cuotas/generar") @PreAuthorize(GESTIONAR)
    public Map<String, Integer> generar(@Valid @RequestBody GenerarCuotas r, @RequestParam(required = false) Long empresaId) {
        return service.generarCuotas(Tenant.empresaId(empresaId), r.anioEscolarId(), r.conceptoId(), r.seccionId(),
                r.cantidad(), r.primerVencimiento(), r.monto());
    }

    @GetMapping("/cuotas") @PreAuthorize(LEER)
    public List<Cuota> cuotas(@RequestParam(required = false) Long alumnoId,
                                                 @RequestParam(required = false) Long matriculaId,
                                                 @RequestParam(required = false) Long anioId,
                                                 @RequestParam(required = false) String estado,
                                                 @RequestParam(defaultValue = "false") boolean soloVencidas,
                                                 @RequestParam(required = false) Long empresaId) {
        return service.cuotas(Tenant.empresaId(empresaId), alumnoId, matriculaId, anioId, estado, soloVencidas);
    }

    @PatchMapping("/cuotas/{id}/descuento") @PreAuthorize(GESTIONAR)
    public Map<String, String> descuento(@PathVariable long id, @Valid @RequestBody Descuento r,
                                         @RequestParam(required = false) Long empresaId) {
        service.aplicarDescuento(Tenant.empresaId(empresaId), id, r.descuento(), r.motivo());
        return Map.of("status", "ok");
    }

    @PatchMapping("/cuotas/{id}/anular") @PreAuthorize(GESTIONAR)
    public Map<String, String> anular(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.anularCuota(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    // ---- consultas ----
    @GetMapping("/estado-cuenta/{alumnoId}") @PreAuthorize(LEER)
    public FinanzasService.EstadoCuenta estadoCuenta(@PathVariable long alumnoId, @RequestParam(required = false) Long empresaId) {
        return service.estadoCuenta(Tenant.empresaId(empresaId), alumnoId);
    }

    @GetMapping("/morosidad") @PreAuthorize(LEER)
    public List<FinanzasService.MorosoDto> morosidad(@RequestParam(required = false) Long empresaId) {
        return service.morosidad(Tenant.empresaId(empresaId));
    }
}
