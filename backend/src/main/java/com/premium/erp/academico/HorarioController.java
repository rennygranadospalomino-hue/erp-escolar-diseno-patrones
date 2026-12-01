package com.premium.erp.academico;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/academico/horarios")
public class HorarioController {
    private static final String LEER = "hasAuthority('academico.read')";
    private static final String GESTIONAR = "hasAuthority('academico.manage')";

    private final HorarioService service;

    public HorarioController(HorarioService service) {
        this.service = service;
    }

    public record HorarioNuevo(@NotNull Long asignacionId, @NotNull Integer diaSemana, @NotNull LocalTime horaInicio,
                               @NotNull LocalTime horaFin, @Size(max = 40) String aula) {}

    @GetMapping @PreAuthorize(LEER)
    public List<HorarioService.HorarioDto> listar(@RequestParam(required = false) Long seccionId,
                                                  @RequestParam(required = false) Long docenteId,
                                                  @RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId), seccionId, docenteId);
    }

    /** Horario del docente que inicio sesion. */
    @GetMapping("/mios") @PreAuthorize(LEER)
    public List<HorarioService.HorarioDto> mios(@RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId), null, Tenant.user().id());
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crear(@Valid @RequestBody HorarioNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crear(Tenant.empresaId(empresaId), r.asignacionId(), r.diaSemana(),
                r.horaInicio(), r.horaFin(), r.aula()));
    }

    @DeleteMapping("/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> eliminar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.eliminar(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }
}
