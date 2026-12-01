package com.premium.erp.matricula;

import com.premium.erp.dominio.Matricula;
import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/matriculas")
public class MatriculaController {
    private static final String LEER = "hasAuthority('matricula.read')";
    private static final String GESTIONAR = "hasAuthority('matricula.manage')";

    private final MatriculaService service;

    public MatriculaController(MatriculaService service) {
        this.service = service;
    }

    public record MatriculaNueva(@NotNull Long anioEscolarId, @NotNull Long alumnoId, @NotNull Long seccionId,
                                 @Size(max = 300) String observaciones, boolean ignorarDeuda) {}
    public record Traslado(@NotNull Long seccionId) {}

    @GetMapping @PreAuthorize(LEER)
    public List<Matricula> listar(@RequestParam(required = false) Long anioId,
                                                      @RequestParam(required = false) Long seccionId,
                                                      @RequestParam(required = false) Long alumnoId,
                                                      @RequestParam(required = false) String estado,
                                                      @RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId), anioId, seccionId, alumnoId, estado);
    }

    @GetMapping("/vacantes") @PreAuthorize(LEER)
    public List<com.premium.erp.matricula.repository.MatriculaRepository.VacanteDto> vacantes(@RequestParam Long anioId, @RequestParam(required = false) Long empresaId) {
        return service.vacantes(Tenant.empresaId(empresaId), anioId);
    }

    @GetMapping("/{id}") @PreAuthorize(LEER)
    public Matricula obtener(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.obtener(Tenant.empresaId(empresaId), id);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> matricular(@Valid @RequestBody MatriculaNueva r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.matricular(Tenant.empresaId(empresaId), r.anioEscolarId(), r.alumnoId(),
                r.seccionId(), r.observaciones(), r.ignorarDeuda()));
    }

    @PatchMapping("/{id}/estado") @PreAuthorize(GESTIONAR)
    public Matricula estado(@PathVariable long id, @RequestParam String valor,
                                                @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        service.cambiarEstado(e, id, valor);
        return service.obtener(e, id);
    }

    @PostMapping("/{id}/trasladar") @PreAuthorize(GESTIONAR)
    public Matricula trasladar(@PathVariable long id, @Valid @RequestBody Traslado r,
                                                   @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        service.trasladar(e, id, r.seccionId());
        return service.obtener(e, id);
    }
}
