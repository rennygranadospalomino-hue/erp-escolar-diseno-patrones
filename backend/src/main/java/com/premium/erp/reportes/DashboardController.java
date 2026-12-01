package com.premium.erp.reportes;

import com.premium.erp.core.security.Tenant;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {
    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/direccion")
    @PreAuthorize("hasAuthority('reportes.read')")
    public Map<String, Object> direccion(@RequestParam(required = false) Long empresaId) {
        return service.direccion(Tenant.empresaId(empresaId));
    }

    @GetMapping("/docente")
    @PreAuthorize("hasAuthority('asistencia.read')")
    public Map<String, Object> docente(@RequestParam(required = false) Long empresaId) {
        return service.docente(Tenant.empresaId(empresaId));
    }
}
