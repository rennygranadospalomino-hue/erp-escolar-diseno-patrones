package com.premium.erp.ia;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ia")
public class IaController {
    private static final String LEER = "hasAuthority('ia.read')";
    private static final String GESTIONAR = "hasAuthority('ia.manage')";
    private static final String ASISTENTE = "hasAuthority('ia.asistente')";

    private final IaService service;
    private final AsistenteService asistente;

    public IaController(IaService service, AsistenteService asistente) {
        this.service = service;
        this.asistente = asistente;
    }

    public record Pregunta(@NotBlank @Size(max = 500) String pregunta) {}
    public record Revision(@NotBlank String estado, @Size(max = 300) String nota) {}

    /** Riesgo academico de alumnos menores de edad: solo direccion y administracion (ia.manage). */
    @GetMapping("/riesgo") @PreAuthorize(GESTIONAR)
    public List<IaService.RiesgoDto> riesgo(@RequestParam(required = false) String nivel, @RequestParam(required = false) Long empresaId) {
        return service.riesgo(Tenant.empresaId(empresaId), null, nivel);
    }

    @GetMapping("/morosidad") @PreAuthorize(LEER)
    public List<IaService.MorosidadDto> morosidad(@RequestParam(required = false) String nivel, @RequestParam(required = false) Long empresaId) {
        return service.morosidad(Tenant.empresaId(empresaId), nivel);
    }

    @GetMapping("/leads") @PreAuthorize(LEER)
    public Map<String, Object> leads(@RequestParam(required = false) Long empresaId) {
        return service.leads(Tenant.empresaId(empresaId));
    }

    @GetMapping("/resumen/alumno/{alumnoId}") @PreAuthorize(GESTIONAR)
    public Map<String, Object> resumen(@PathVariable long alumnoId, @RequestParam(required = false) Long empresaId) {
        return service.resumenAlumno(Tenant.empresaId(empresaId), alumnoId);
    }

    @PostMapping("/alertas/generar") @PreAuthorize(GESTIONAR)
    public Map<String, Object> generar(@RequestParam(required = false) Long empresaId) {
        return service.generarAlertas(Tenant.empresaId(empresaId));
    }

    @GetMapping("/alertas") @PreAuthorize(GESTIONAR)
    public List<IaService.AlertaDto> alertas(@RequestParam(required = false) String estado, @RequestParam(required = false) String tipo,
                                             @RequestParam(required = false) Long empresaId) {
        return service.alertas(Tenant.empresaId(empresaId), estado, tipo);
    }

    @PatchMapping("/alertas/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> revisar(@PathVariable long id, @Valid @RequestBody Revision r, @RequestParam(required = false) Long empresaId) {
        service.revisar(Tenant.empresaId(empresaId), id, r.estado(), r.nota());
        return Map.of("status", "ok");
    }

    @GetMapping("/gobernanza") @PreAuthorize(LEER)
    public Map<String, Object> gobernanza() {
        return service.gobernanza();
    }

    @PostMapping("/asistente") @PreAuthorize(ASISTENTE)
    public Map<String, Object> preguntar(@Valid @RequestBody Pregunta p, @RequestParam(required = false) Long empresaId) {
        return asistente.responder(Tenant.empresaId(empresaId), p.pregunta());
    }
}
