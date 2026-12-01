package com.premium.erp.finanzas;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/finanzas/mora")
public class MoraController {
    private static final String LEER = "hasAuthority('finanzas.read')";
    private static final String GESTIONAR = "hasAuthority('finanzas.manage')";

    private final MoraService service;

    public MoraController(MoraService service) {
        this.service = service;
    }

    public record ConfigRequest(@NotNull @DecimalMin("0") @DecimalMax("5") BigDecimal tasaDiaria,
                                @NotNull @Min(0) @Max(90) Integer diasGracia, boolean activo) {}

    @GetMapping("/config") @PreAuthorize(LEER)
    public MoraService.MoraConfig config(@RequestParam(required = false) Long empresaId) {
        return service.config(Tenant.empresaId(empresaId));
    }

    @PutMapping("/config") @PreAuthorize(GESTIONAR)
    public Map<String, String> guardar(@Valid @RequestBody ConfigRequest r, @RequestParam(required = false) Long empresaId) {
        service.guardarConfig(Tenant.empresaId(empresaId), r.tasaDiaria(), r.diasGracia(), r.activo());
        return Map.of("status", "ok");
    }

    @GetMapping("/calculo") @PreAuthorize(LEER)
    public MoraService.MoraCalculo calculo(@RequestParam(required = false) Long alumnoId,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate corte,
                                           @RequestParam(required = false) Long empresaId) {
        return service.calcular(Tenant.empresaId(empresaId), alumnoId, corte);
    }

    @PostMapping("/generar") @PreAuthorize(GESTIONAR)
    public Map<String, Object> generar(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate corte,
                                       @RequestParam(required = false) Long empresaId) {
        return service.generar(Tenant.empresaId(empresaId), corte);
    }
}
