package com.premium.erp.academico;

import com.premium.erp.dominio.Curso;
import com.premium.erp.dominio.Seccion;
import com.premium.erp.dominio.Grado;
import com.premium.erp.dominio.NivelEducativo;
import com.premium.erp.dominio.AnioEscolar;
import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

/** Catalogos academicos. El superadmin debe indicar ?empresaId=; un usuario de colegio opera siempre en el suyo. */
@RestController
@RequestMapping("/api/v1/academico")
public class AcademicoController {
    private static final String LEER = "hasAuthority('academico.read')";
    private static final String GESTIONAR = "hasAuthority('academico.manage')";

    private final AcademicoService service;

    public AcademicoController(AcademicoService service) {
        this.service = service;
    }

    public record AnioNuevo(@NotNull @Min(2000) @Max(2100) Integer anio, @NotBlank @Size(max = 80) String nombre,
                            @NotNull LocalDate fechaInicio, @NotNull LocalDate fechaFin) {}
    public record AnioEdicion(@NotBlank @Size(max = 80) String nombre, @NotNull LocalDate fechaInicio,
                              @NotNull LocalDate fechaFin) {}
    public record NivelNuevo(@NotBlank @Size(max = 20) String codigo, @NotBlank @Size(max = 80) String nombre,
                             @NotNull Integer orden) {}
    public record NivelEdicion(@NotBlank @Size(max = 80) String nombre, @NotNull Integer orden) {}
    public record GradoNuevo(@NotNull Long nivelId, @NotBlank @Size(max = 80) String nombre, @NotNull Integer orden) {}
    public record SeccionNueva(@NotNull Long anioEscolarId, @NotNull Long sucursalId, @NotNull Long gradoId,
                               @NotBlank @Size(max = 20) String nombre, @NotNull @Min(1) @Max(200) Integer capacidad,
                               @NotBlank String turno) {}
    public record SeccionEdicion(@NotNull @Min(1) @Max(200) Integer capacidad, @NotBlank String turno) {}
    public record CursoNuevo(@NotBlank @Size(max = 20) String codigo, @NotBlank @Size(max = 120) String nombre) {}
    public record CursoEdicion(@NotBlank @Size(max = 120) String nombre) {}

    // ---- años ----
    @GetMapping("/anios") @PreAuthorize(LEER)
    public List<AnioEscolar> anios(@RequestParam(required = false) Long empresaId) {
        return service.anios(Tenant.empresaId(empresaId));
    }

    @PostMapping("/anios") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearAnio(@Valid @RequestBody AnioNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearAnio(Tenant.empresaId(empresaId), r.anio(), r.nombre(), r.fechaInicio(), r.fechaFin()));
    }

    @PutMapping("/anios/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> editarAnio(@PathVariable long id, @Valid @RequestBody AnioEdicion r,
                                          @RequestParam(required = false) Long empresaId) {
        service.actualizarAnio(Tenant.empresaId(empresaId), id, r.nombre(), r.fechaInicio(), r.fechaFin());
        return Map.of("status", "ok");
    }

    @PatchMapping("/anios/{id}/estado") @PreAuthorize(GESTIONAR)
    public Map<String, String> estadoAnio(@PathVariable long id, @RequestParam String valor,
                                          @RequestParam(required = false) Long empresaId) {
        service.cambiarEstadoAnio(Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    // ---- niveles ----
    @GetMapping("/niveles") @PreAuthorize(LEER)
    public List<NivelEducativo> niveles(@RequestParam(required = false) Long empresaId) {
        return service.niveles(Tenant.empresaId(empresaId));
    }

    @PostMapping("/niveles") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearNivel(@Valid @RequestBody NivelNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearNivel(Tenant.empresaId(empresaId), r.codigo(), r.nombre(), r.orden()));
    }

    @PutMapping("/niveles/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> editarNivel(@PathVariable long id, @Valid @RequestBody NivelEdicion r,
                                           @RequestParam(required = false) Long empresaId) {
        service.actualizarNivel(Tenant.empresaId(empresaId), id, r.nombre(), r.orden());
        return Map.of("status", "ok");
    }

    @PatchMapping("/niveles/{id}/activo") @PreAuthorize(GESTIONAR)
    public Map<String, String> activoNivel(@PathVariable long id, @RequestParam boolean valor,
                                           @RequestParam(required = false) Long empresaId) {
        service.cambiarActivo("nivel", Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    /** Crea Inicial, Primaria y Secundaria con sus grados (solo si no hay niveles). */
    @PostMapping("/plantilla-peru") @PreAuthorize(GESTIONAR)
    public Map<String, Integer> plantillaPeru(@RequestParam(required = false) Long empresaId) {
        return service.plantillaPeru(Tenant.empresaId(empresaId));
    }

    // ---- grados ----
    @GetMapping("/grados") @PreAuthorize(LEER)
    public List<Grado> grados(@RequestParam(required = false) Long nivelId,
                                                  @RequestParam(required = false) Long empresaId) {
        return service.grados(Tenant.empresaId(empresaId), nivelId);
    }

    @PostMapping("/grados") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearGrado(@Valid @RequestBody GradoNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearGrado(Tenant.empresaId(empresaId), r.nivelId(), r.nombre(), r.orden()));
    }

    @PutMapping("/grados/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> editarGrado(@PathVariable long id, @Valid @RequestBody NivelEdicion r,
                                           @RequestParam(required = false) Long empresaId) {
        service.actualizarGrado(Tenant.empresaId(empresaId), id, r.nombre(), r.orden());
        return Map.of("status", "ok");
    }

    @PatchMapping("/grados/{id}/activo") @PreAuthorize(GESTIONAR)
    public Map<String, String> activoGrado(@PathVariable long id, @RequestParam boolean valor,
                                           @RequestParam(required = false) Long empresaId) {
        service.cambiarActivo("grado", Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    // ---- secciones ----
    @GetMapping("/secciones") @PreAuthorize(LEER)
    public List<Seccion> secciones(@RequestParam(required = false) Long anioId,
                                                       @RequestParam(required = false) Long sucursalId,
                                                       @RequestParam(required = false) Long gradoId,
                                                       @RequestParam(required = false) Long empresaId) {
        return service.secciones(Tenant.empresaId(empresaId), anioId, sucursalId, gradoId);
    }

    @PostMapping("/secciones") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearSeccion(@Valid @RequestBody SeccionNueva r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearSeccion(Tenant.empresaId(empresaId), r.anioEscolarId(), r.sucursalId(),
                r.gradoId(), r.nombre(), r.capacidad(), r.turno()));
    }

    @PutMapping("/secciones/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> editarSeccion(@PathVariable long id, @Valid @RequestBody SeccionEdicion r,
                                             @RequestParam(required = false) Long empresaId) {
        service.actualizarSeccion(Tenant.empresaId(empresaId), id, r.capacidad(), r.turno());
        return Map.of("status", "ok");
    }

    @PatchMapping("/secciones/{id}/activo") @PreAuthorize(GESTIONAR)
    public Map<String, String> activoSeccion(@PathVariable long id, @RequestParam boolean valor,
                                             @RequestParam(required = false) Long empresaId) {
        service.cambiarActivo("seccion", Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    // ---- cursos ----
    @GetMapping("/cursos") @PreAuthorize(LEER)
    public List<Curso> cursos(@RequestParam(required = false) Long empresaId) {
        return service.cursos(Tenant.empresaId(empresaId));
    }

    @PostMapping("/cursos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearCurso(@Valid @RequestBody CursoNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearCurso(Tenant.empresaId(empresaId), r.codigo(), r.nombre()));
    }

    @PutMapping("/cursos/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> editarCurso(@PathVariable long id, @Valid @RequestBody CursoEdicion r,
                                           @RequestParam(required = false) Long empresaId) {
        service.actualizarCurso(Tenant.empresaId(empresaId), id, r.nombre());
        return Map.of("status", "ok");
    }

    @PatchMapping("/cursos/{id}/activo") @PreAuthorize(GESTIONAR)
    public Map<String, String> activoCurso(@PathVariable long id, @RequestParam boolean valor,
                                           @RequestParam(required = false) Long empresaId) {
        service.cambiarActivo("curso", Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }
}
