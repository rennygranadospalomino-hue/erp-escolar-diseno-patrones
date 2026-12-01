package com.premium.erp.evaluacion;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/asistencia")
public class AsistenciaController {
    private final EvaluacionService service;

    public AsistenciaController(EvaluacionService service) {
        this.service = service;
    }

    public record Item(@NotNull Long matriculaId, @NotBlank String estado, @Size(max = 200) String observacion) {}
    public record AsistenciaRequest(@NotNull Long seccionId, @NotNull LocalDate fecha, @NotEmpty @Valid List<Item> registros) {}

    /** Lista de la seccion con el estado ya registrado en la fecha (para marcar asistencia). */
    @GetMapping @PreAuthorize("hasAuthority('asistencia.read')")
    public List<EvaluacionService.AsistenciaFila> lista(@RequestParam Long seccionId,
                                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                                                        @RequestParam(required = false) Long empresaId) {
        return service.asistencia(Tenant.empresaId(empresaId), seccionId, fecha);
    }

    @PutMapping @PreAuthorize("hasAuthority('asistencia.manage')")
    public Map<String, Integer> guardar(@Valid @RequestBody AsistenciaRequest r, @RequestParam(required = false) Long empresaId) {
        List<EvaluacionService.AsistenciaItem> items = r.registros().stream()
                .map(i -> new EvaluacionService.AsistenciaItem(i.matriculaId(), i.estado(), i.observacion())).toList();
        return Map.of("guardados", service.guardarAsistencia(Tenant.empresaId(empresaId), r.seccionId(), r.fecha(), items));
    }

    @GetMapping("/resumen") @PreAuthorize("hasAuthority('asistencia.read')")
    public List<EvaluacionService.ResumenAsistencia> resumen(
            @RequestParam Long seccionId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long empresaId) {
        return service.resumenAsistencia(Tenant.empresaId(empresaId), seccionId, desde, hasta);
    }
}
