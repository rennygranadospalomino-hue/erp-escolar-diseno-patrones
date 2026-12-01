package com.premium.erp.saas;

import com.premium.erp.core.security.Tenant;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lo que un colegio ve de su propia suscripcion. Siempre accesible, incluso con el servicio suspendido. */
@RestController
@RequestMapping("/api/v1/suscripcion")
public class SuscripcionController {
    private final SaasService saas;

    public SuscripcionController(SaasService saas) {
        this.saas = saas;
    }

    @GetMapping("/mi")
    public Map<String, Object> mi(@RequestParam(required = false) Long empresaId) {
        return saas.miSuscripcion(Tenant.empresaId(empresaId), Tenant.tienePermiso("suscripcion.read"));
    }

    @GetMapping("/planes")
    public List<SaasService.PlanDto> planes() {
        return saas.planes(true);
    }

    @GetMapping("/facturas")
    @PreAuthorize("hasAuthority('suscripcion.read')")
    public List<SaasService.FacturaDto> facturas(@RequestParam(required = false) Long empresaId) {
        return saas.facturas(Tenant.empresaId(empresaId), null);
    }

    @GetMapping("/marca")
    public SaasService.MarcaDto marca(@RequestParam(required = false) Long empresaId) {
        return saas.marca(Tenant.empresaId(empresaId));
    }

    @PutMapping("/marca")
    @PreAuthorize("hasAuthority('empresa.editar')")
    public Map<String, String> guardarMarca(@RequestBody SaasService.MarcaDto m, @RequestParam(required = false) Long empresaId) {
        saas.guardarMarca(Tenant.empresaId(empresaId), m, Tenant.user().esSuperadmin());
        return Map.of("status", "ok");
    }
}
