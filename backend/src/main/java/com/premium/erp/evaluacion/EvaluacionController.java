package com.premium.erp.evaluacion;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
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

/** Periodos de evaluacion y asignacion de cursos (con docente) a secciones. */
@RestController
@RequestMapping("/api/v1/academico")
public class EvaluacionController {
    private static final String LEER = "hasAuthority('academico.read')";
    private static final String GESTIONAR = "hasAuthority('academico.manage')";

    private final EvaluacionService service;

    public EvaluacionController(EvaluacionService service) {
        this.service = service;
    }

    public record PeriodoNuevo(@NotNull Long anioEscolarId, @NotBlank @Size(max = 40) String nombre,
                               @NotNull Integer orden, @NotNull LocalDate fechaInicio, @NotNull LocalDate fechaFin) {}
    public record AsignacionNueva(@NotNull Long seccionId, @NotNull Long cursoId, Long docenteUsuarioId) {}
    public record CambioDocente(Long docenteUsuarioId) {}

    // ---- periodos ----
    @GetMapping("/periodos") @PreAuthorize(LEER)
    public List<EvaluacionService.PeriodoDto> periodos(@RequestParam(required = false) Long anioId,
                                                       @RequestParam(required = false) Long empresaId) {
        return service.periodos(Tenant.empresaId(empresaId), anioId);
    }

    @PostMapping("/periodos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearPeriodo(@Valid @RequestBody PeriodoNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearPeriodo(Tenant.empresaId(empresaId), r.anioEscolarId(), r.nombre(), r.orden(),
                r.fechaInicio(), r.fechaFin()));
    }

    @PatchMapping("/periodos/{id}/estado") @PreAuthorize(GESTIONAR)
    public Map<String, String> estadoPeriodo(@PathVariable long id, @RequestParam String valor,
                                             @RequestParam(required = false) Long empresaId) {
        service.estadoPeriodo(Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    // ---- asignaciones ----
    @GetMapping("/asignaciones") @PreAuthorize(LEER)
    public List<EvaluacionService.AsignacionDto> asignaciones(@RequestParam(required = false) Long seccionId,
                                                              @RequestParam(required = false) Long empresaId) {
        return service.asignaciones(Tenant.empresaId(empresaId), seccionId);
    }

    /** Cursos que dicta el docente que inicio sesion. */
    @GetMapping("/asignaciones/mias") @PreAuthorize(LEER)
    public List<EvaluacionService.AsignacionDto> mias(@RequestParam(required = false) Long empresaId) {
        return service.misAsignaciones(Tenant.empresaId(empresaId), Tenant.user().id());
    }

    @PostMapping("/asignaciones") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearAsignacion(@Valid @RequestBody AsignacionNueva r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearAsignacion(Tenant.empresaId(empresaId), r.seccionId(), r.cursoId(), r.docenteUsuarioId()));
    }

    @PutMapping("/asignaciones/{id}/docente") @PreAuthorize(GESTIONAR)
    public Map<String, String> cambiarDocente(@PathVariable long id, @RequestBody CambioDocente r,
                                              @RequestParam(required = false) Long empresaId) {
        service.cambiarDocente(Tenant.empresaId(empresaId), id, r.docenteUsuarioId());
        return Map.of("status", "ok");
    }

    @DeleteMapping("/asignaciones/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> eliminar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.eliminarAsignacion(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }
}
