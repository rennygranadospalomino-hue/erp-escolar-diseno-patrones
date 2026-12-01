package com.premium.erp.comunicaciones;

import com.premium.erp.academico.HorarioService;
import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Portal de apoderados y alumnos. Los comunicados, agenda y mensajes usan /api/v1/comunicaciones. */
@RestController
@RequestMapping("/api/v1/portal")
public class PortalController {
    private static final String PORTAL = "hasAuthority('portal.read')";

    private final PortalService service;

    public PortalController(PortalService service) {
        this.service = service;
    }

    public record Vinculo(@NotNull Long usuarioId, Long apoderadoId, Long alumnoId) {}

    @GetMapping("/hijos") @PreAuthorize(PORTAL)
    public List<PortalService.HijoDto> hijos(@RequestParam(required = false) Long empresaId) {
        return service.hijos(Tenant.empresaId(empresaId));
    }

    @GetMapping("/hijos/{alumnoId}/notas") @PreAuthorize(PORTAL)
    public List<PortalService.NotaDto> notas(@PathVariable long alumnoId, @RequestParam(required = false) Long empresaId) {
        return service.notas(Tenant.empresaId(empresaId), alumnoId);
    }

    @GetMapping("/hijos/{alumnoId}/asistencia") @PreAuthorize(PORTAL)
    public Map<String, Object> asistencia(@PathVariable long alumnoId,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                          @RequestParam(required = false) Long empresaId) {
        return service.asistencia(Tenant.empresaId(empresaId), alumnoId, desde, hasta);
    }

    @GetMapping("/hijos/{alumnoId}/deudas") @PreAuthorize(PORTAL)
    public Map<String, Object> deudas(@PathVariable long alumnoId, @RequestParam(required = false) Long empresaId) {
        return service.deudas(Tenant.empresaId(empresaId), alumnoId);
    }

    @GetMapping("/hijos/{alumnoId}/pagos") @PreAuthorize(PORTAL)
    public List<PortalService.PagoDto> pagos(@PathVariable long alumnoId, @RequestParam(required = false) Long empresaId) {
        return service.pagos(Tenant.empresaId(empresaId), alumnoId);
    }

    @GetMapping("/hijos/{alumnoId}/horario") @PreAuthorize(PORTAL)
    public List<HorarioService.HorarioDto> horario(@PathVariable long alumnoId, @RequestParam(required = false) Long empresaId) {
        return service.horario(Tenant.empresaId(empresaId), alumnoId);
    }

    /** Da acceso al portal a un usuario ya creado (roles APODERADO o ALUMNO). */
    @PostMapping("/vincular") @PreAuthorize("hasAuthority('usuarios.manage')")
    public Map<String, String> vincular(@Valid @RequestBody Vinculo r, @RequestParam(required = false) Long empresaId) {
        service.vincular(Tenant.empresaId(empresaId), r.usuarioId(), r.apoderadoId(), r.alumnoId());
        return Map.of("status", "ok");
    }
}
