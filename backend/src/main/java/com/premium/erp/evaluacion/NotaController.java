package com.premium.erp.evaluacion;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notas")
public class NotaController {
    private final EvaluacionService service;

    public NotaController(EvaluacionService service) {
        this.service = service;
    }

    public record Item(@NotNull Long matriculaId, @NotNull @DecimalMin("0") @DecimalMax("20") BigDecimal nota) {}
    public record NotasRequest(@NotNull Long asignacionId, @NotNull Long periodoId, @NotEmpty @Valid List<Item> registros) {}

    /** Alumnos del curso/seccion con su nota del periodo (vacia si aun no se registra). */
    @GetMapping @PreAuthorize("hasAuthority('notas.read')")
    public List<EvaluacionService.NotaFila> lista(@RequestParam Long asignacionId, @RequestParam Long periodoId,
                                                  @RequestParam(required = false) Long empresaId) {
        return service.notas(Tenant.empresaId(empresaId), asignacionId, periodoId);
    }

    @PutMapping @PreAuthorize("hasAuthority('notas.manage')")
    public Map<String, Integer> guardar(@Valid @RequestBody NotasRequest r, @RequestParam(required = false) Long empresaId) {
        List<EvaluacionService.NotaItem> items = r.registros().stream()
                .map(i -> new EvaluacionService.NotaItem(i.matriculaId(), i.nota())).toList();
        return Map.of("guardados", service.guardarNotas(Tenant.empresaId(empresaId), r.asignacionId(), r.periodoId(), items));
    }

    /** Libreta: notas por curso y periodo con promedios, de una matricula. */
    @GetMapping("/libreta/{matriculaId}") @PreAuthorize("hasAuthority('notas.read')")
    public EvaluacionService.LibretaDto libreta(@PathVariable long matriculaId, @RequestParam(required = false) Long empresaId) {
        return service.libreta(Tenant.empresaId(empresaId), matriculaId);
    }
}
