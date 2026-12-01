package com.premium.erp.crm;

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
import org.springframework.format.annotation.DateTimeFormat;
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

@RestController
@RequestMapping("/api/v1/crm")
public class CrmController {
    private static final String LEER = "hasAuthority('crm.read')";
    private static final String GESTIONAR = "hasAuthority('crm.manage')";

    private final CrmService service;

    public CrmController(CrmService service) {
        this.service = service;
    }

    public record LeadRequest(
            @NotBlank @Size(max = 120) String apoderadoNombres, @Size(max = 120) String apoderadoApellidos,
            @Size(max = 30) String telefono, @Email @Size(max = 150) String email,
            @NotBlank @Size(max = 120) String alumnoNombres, @Size(max = 160) String alumnoApellidos,
            Long gradoId, @Size(max = 20) String canal, Long asesorId, @Size(max = 500) String observaciones) {
        CrmService.LeadDatos datos() {
            return new CrmService.LeadDatos(apoderadoNombres, apoderadoApellidos, telefono, email, alumnoNombres,
                    alumnoApellidos, gradoId, canal, asesorId, observaciones);
        }
    }
    public record Perdida(@NotBlank @Size(max = 200) String motivo) {}
    public record InteraccionRequest(@NotBlank String tipo, @NotBlank @Size(max = 500) String detalle) {}
    public record TareaRequest(@NotBlank @Size(max = 150) String titulo, LocalDate vence, Long asignadoId) {}
    public record ConversionRequest(
            @NotBlank String alumnoTipoDoc, @NotBlank @Size(max = 20) String alumnoNroDoc,
            @Size(max = 80) String alumnoApellidoPaterno, @Size(max = 80) String alumnoApellidoMaterno,
            @NotNull @Past LocalDate fechaNacimiento, @NotBlank @Pattern(regexp = "[MF]", message = "Use M o F") String sexo,
            @NotBlank String apoderadoTipoDoc, @NotBlank @Size(max = 20) String apoderadoNroDoc,
            @Size(max = 80) String apoderadoApellidoPaterno, @Size(max = 80) String apoderadoApellidoMaterno,
            @NotBlank String parentesco, Long anioEscolarId, Long seccionId) {}

    @GetMapping("/leads") @PreAuthorize(LEER)
    public List<CrmService.LeadDto> leads(@RequestParam(required = false) String q, @RequestParam(required = false) String etapa,
                                          @RequestParam(required = false) String estado, @RequestParam(required = false) String canal,
                                          @RequestParam(required = false) Long asesorId, @RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId), q, etapa, estado, canal, asesorId);
    }

    @PostMapping("/leads") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crear(@Valid @RequestBody LeadRequest r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crear(Tenant.empresaId(empresaId), r.datos()));
    }

    @GetMapping("/leads/{id}") @PreAuthorize(LEER)
    public CrmService.LeadDetalle obtener(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.obtener(Tenant.empresaId(empresaId), id);
    }

    @PutMapping("/leads/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> actualizar(@PathVariable long id, @Valid @RequestBody LeadRequest r,
                                          @RequestParam(required = false) Long empresaId) {
        service.actualizar(Tenant.empresaId(empresaId), id, r.datos());
        return Map.of("estado", "ok");
    }

    @PatchMapping("/leads/{id}/etapa") @PreAuthorize(GESTIONAR)
    public Map<String, String> etapa(@PathVariable long id, @RequestParam String valor, @RequestParam(required = false) Long empresaId) {
        service.moverEtapa(Tenant.empresaId(empresaId), id, valor);
        return Map.of("etapa", valor);
    }

    @PostMapping("/leads/{id}/perder") @PreAuthorize(GESTIONAR)
    public Map<String, String> perder(@PathVariable long id, @Valid @RequestBody Perdida r, @RequestParam(required = false) Long empresaId) {
        service.perder(Tenant.empresaId(empresaId), id, r.motivo());
        return Map.of("estado", "PERDIDO");
    }

    @PostMapping("/leads/{id}/reabrir") @PreAuthorize(GESTIONAR)
    public Map<String, String> reabrir(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.reabrir(Tenant.empresaId(empresaId), id);
        return Map.of("estado", "ABIERTO");
    }

    @PostMapping("/leads/{id}/interacciones") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> interaccion(@PathVariable long id, @Valid @RequestBody InteraccionRequest r,
                                         @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.interaccion(Tenant.empresaId(empresaId), id, r.tipo(), r.detalle()));
    }

    @PostMapping("/leads/{id}/tareas") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> tarea(@PathVariable long id, @Valid @RequestBody TareaRequest r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearTarea(Tenant.empresaId(empresaId), id, r.titulo(), r.vence(), r.asignadoId()));
    }

    @PatchMapping("/tareas/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, Boolean> completar(@PathVariable long id, @RequestParam(defaultValue = "true") boolean hecha,
                                          @RequestParam(required = false) Long empresaId) {
        service.completarTarea(Tenant.empresaId(empresaId), id, hecha);
        return Map.of("hecha", hecha);
    }

    @GetMapping("/tareas") @PreAuthorize(LEER)
    public List<CrmService.TareaPendienteDto> tareas(@RequestParam(defaultValue = "false") boolean mias,
                                                     @RequestParam(required = false) Long empresaId) {
        return service.tareasPendientes(Tenant.empresaId(empresaId), mias);
    }

    @GetMapping("/asesores") @PreAuthorize(LEER)
    public List<CrmService.AsesorDto> asesores(@RequestParam(required = false) Long empresaId) {
        return service.asesores(Tenant.empresaId(empresaId));
    }

    @PostMapping("/leads/{id}/convertir") @PreAuthorize(GESTIONAR)
    public CrmService.ConversionResultado convertir(@PathVariable long id, @Valid @RequestBody ConversionRequest r,
                                                    @RequestParam(required = false) Long empresaId) {
        return service.convertir(Tenant.empresaId(empresaId), id, new CrmService.Conversion(r.alumnoTipoDoc(), r.alumnoNroDoc(),
                r.alumnoApellidoPaterno(), r.alumnoApellidoMaterno(), r.fechaNacimiento(), r.sexo(), r.apoderadoTipoDoc(),
                r.apoderadoNroDoc(), r.apoderadoApellidoPaterno(), r.apoderadoApellidoMaterno(), r.parentesco(),
                r.anioEscolarId(), r.seccionId()));
    }

    @GetMapping("/resumen") @PreAuthorize(LEER)
    public CrmService.Resumen resumen(@RequestParam(required = false) Long empresaId) {
        return service.resumen(Tenant.empresaId(empresaId));
    }
}
