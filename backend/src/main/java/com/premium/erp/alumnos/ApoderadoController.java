package com.premium.erp.alumnos;

import com.premium.erp.dominio.Apoderado;
import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/apoderados")
public class ApoderadoController {
    private static final String LEER = "hasAuthority('alumnos.read')";
    private static final String GESTIONAR = "hasAuthority('alumnos.manage')";

    private final AlumnoService service;

    public ApoderadoController(AlumnoService service) {
        this.service = service;
    }

    public record ApoderadoRequest(
            @NotBlank String tipoDoc, @NotBlank @Size(max = 20) String nroDoc,
            @NotBlank @Size(max = 120) String nombres, @NotBlank @Size(max = 80) String apellidoPaterno,
            @Size(max = 80) String apellidoMaterno, @Size(max = 30) String telefono,
            @Email @Size(max = 150) String email, @Size(max = 300) String direccion,
            @Size(max = 120) String ocupacion) {
        AlumnoService.Persona persona() {
            return new AlumnoService.Persona(tipoDoc, nroDoc, nombres, apellidoPaterno, apellidoMaterno, direccion, email, telefono);
        }
    }

    @GetMapping @PreAuthorize(LEER)
    public List<Apoderado> listar(@RequestParam(required = false) String q,
                                                   @RequestParam(defaultValue = "200") int limite,
                                                   @RequestParam(required = false) Long empresaId) {
        return service.apoderados(Tenant.empresaId(empresaId), q, limite);
    }

    @GetMapping("/{id}") @PreAuthorize(LEER)
    public Apoderado obtener(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.apoderado(Tenant.empresaId(empresaId), id);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crear(@Valid @RequestBody ApoderadoRequest r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearApoderado(Tenant.empresaId(empresaId), r.persona(), r.ocupacion()));
    }

    @PutMapping("/{id}") @PreAuthorize(GESTIONAR)
    public Apoderado actualizar(@PathVariable long id, @Valid @RequestBody ApoderadoRequest r,
                                                 @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        service.actualizarApoderado(e, id, r.persona(), r.ocupacion());
        return service.apoderado(e, id);
    }
}
