package com.premium.erp.alumnos;

import com.premium.erp.dominio.Alumno;
import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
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

@RestController
@RequestMapping("/api/v1/alumnos")
public class AlumnoController {
    private static final String LEER = "hasAuthority('alumnos.read')";
    private static final String GESTIONAR = "hasAuthority('alumnos.manage')";

    private final AlumnoService service;

    public AlumnoController(AlumnoService service) {
        this.service = service;
    }

    public record AlumnoRequest(
            @NotBlank String tipoDoc, @NotBlank @Size(max = 20) String nroDoc,
            @NotBlank @Size(max = 120) String nombres, @NotBlank @Size(max = 80) String apellidoPaterno,
            @Size(max = 80) String apellidoMaterno, @NotNull @Past LocalDate fechaNacimiento,
            @NotBlank @Pattern(regexp = "[MF]", message = "Use M o F") String sexo,
            @Size(max = 300) String direccion, @Email @Size(max = 150) String email, @Size(max = 30) String telefono) {
        AlumnoService.Persona persona() {
            return new AlumnoService.Persona(tipoDoc, nroDoc, nombres, apellidoPaterno, apellidoMaterno, direccion, email, telefono);
        }
    }

    public record VinculoRequest(@NotNull Long apoderadoId, @NotBlank String parentesco, boolean esPrincipal,
                                 boolean esResponsablePago) {}

    @GetMapping @PreAuthorize(LEER)
    public List<Alumno> listar(@RequestParam(required = false) String q,
                                                @RequestParam(required = false) String estado,
                                                @RequestParam(defaultValue = "200") int limite,
                                                @RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId), q, estado, limite);
    }

    @GetMapping("/{id}") @PreAuthorize(LEER)
    public AlumnoService.AlumnoDetalle obtener(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.obtener(Tenant.empresaId(empresaId), id);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crear(@Valid @RequestBody AlumnoRequest r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crear(Tenant.empresaId(empresaId), r.persona(), r.fechaNacimiento(), r.sexo()));
    }

    @PutMapping("/{id}") @PreAuthorize(GESTIONAR)
    public AlumnoService.AlumnoDetalle actualizar(@PathVariable long id, @Valid @RequestBody AlumnoRequest r,
                                                  @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        service.actualizar(e, id, r.persona(), r.fechaNacimiento(), r.sexo());
        return service.obtener(e, id);
    }

    @PatchMapping("/{id}/estado") @PreAuthorize(GESTIONAR)
    public Map<String, String> estado(@PathVariable long id, @RequestParam String valor,
                                      @RequestParam(required = false) Long empresaId) {
        service.cambiarEstado(Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    @PostMapping("/{id}/apoderados") @PreAuthorize(GESTIONAR)
    public AlumnoService.AlumnoDetalle vincular(@PathVariable long id, @Valid @RequestBody VinculoRequest r,
                                                @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        service.vincular(e, id, r.apoderadoId(), r.parentesco(), r.esPrincipal(), r.esResponsablePago());
        return service.obtener(e, id);
    }

    @DeleteMapping("/{id}/apoderados/{apoderadoId}") @PreAuthorize(GESTIONAR)
    public Map<String, String> desvincular(@PathVariable long id, @PathVariable long apoderadoId,
                                           @RequestParam(required = false) Long empresaId) {
        service.desvincular(Tenant.empresaId(empresaId), id, apoderadoId);
        return Map.of("status", "ok");
    }
}
