package com.premium.erp.rrhh;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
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
@RequestMapping("/api/v1/rrhh")
public class RrhhController {
    private static final String LEER = "hasAuthority('rrhh.read')";
    private static final String GESTIONAR = "hasAuthority('rrhh.manage')";

    private final RrhhService service;
    private final PlanillaService planillas;

    public RrhhController(RrhhService service, PlanillaService planillas) {
        this.service = service;
        this.planillas = planillas;
    }

    public record CargoNuevo(@NotBlank @Size(max = 100) String nombre) {}
    public record EmpleadoNuevo(@Size(max = 12) String tipoDoc, @NotBlank @Size(max = 20) String nroDoc,
                                @NotBlank @Size(max = 120) String nombres, @NotBlank @Size(max = 80) String apellidoPaterno,
                                @Size(max = 80) String apellidoMaterno, @Email @Size(max = 150) String email,
                                @Size(max = 30) String telefono, Long cargoId, @NotBlank String tipoPersonal,
                                @NotNull LocalDate fechaIngreso, String sistemaPension, @DecimalMin("0") BigDecimal tasaPension,
                                boolean asignacionFamiliar) {}
    public record Cese(@NotNull LocalDate fecha) {}
    public record ContratoNuevo(@NotBlank String tipo, @NotNull LocalDate fechaInicio, LocalDate fechaFin,
                                @NotNull @DecimalMin("0.01") BigDecimal remuneracion) {}
    public record AsistItem(@NotNull Long empleadoId, @NotBlank String estado, LocalTime horaEntrada, LocalTime horaSalida,
                            @Size(max = 200) String observacion) {}
    public record AsistRequest(@NotNull LocalDate fecha, @NotEmpty @Valid List<AsistItem> registros) {}
    public record AusenciaNueva(@NotNull Long empleadoId, @NotBlank String tipo, @NotNull LocalDate fechaInicio,
                                @NotNull LocalDate fechaFin, @Size(max = 200) String motivo) {}
    public record ConfigRequest(@NotNull @DecimalMin("0.01") BigDecimal rmv, @NotNull @DecimalMin("0") BigDecimal asigFamPct,
                                @NotNull @DecimalMin("0") BigDecimal essaludPct) {}
    public record PlanillaNueva(@NotBlank @Pattern(regexp = "\\d{4}-\\d{2}", message = "Use AAAA-MM") String periodo) {}

    // ---- cargos y empleados ----
    @GetMapping("/cargos") @PreAuthorize(LEER)
    public List<RrhhService.CargoDto> cargos(@RequestParam(required = false) Long empresaId) {
        return service.cargos(Tenant.empresaId(empresaId));
    }

    @PostMapping("/cargos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearCargo(@Valid @RequestBody CargoNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearCargo(Tenant.empresaId(empresaId), r.nombre()));
    }

    @GetMapping("/empleados") @PreAuthorize(LEER)
    public List<RrhhService.EmpleadoDto> empleados(@RequestParam(required = false) String q, @RequestParam(required = false) String estado,
                                                   @RequestParam(required = false) Long empresaId) {
        return service.empleados(Tenant.empresaId(empresaId), q, estado);
    }

    @GetMapping("/empleados/{id}") @PreAuthorize(LEER)
    public RrhhService.EmpleadoDto empleado(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.empleado(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/empleados") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearEmpleado(@Valid @RequestBody EmpleadoNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearEmpleado(Tenant.empresaId(empresaId), r.tipoDoc(), r.nroDoc(), r.nombres(), r.apellidoPaterno(),
                r.apellidoMaterno(), r.email(), r.telefono(), r.cargoId(), r.tipoPersonal(), r.fechaIngreso(), r.sistemaPension(),
                r.tasaPension(), r.asignacionFamiliar()));
    }

    @PatchMapping("/empleados/{id}/cesar") @PreAuthorize(GESTIONAR)
    public Map<String, String> cesar(@PathVariable long id, @Valid @RequestBody Cese r, @RequestParam(required = false) Long empresaId) {
        service.cesar(Tenant.empresaId(empresaId), id, r.fecha());
        return Map.of("status", "ok");
    }

    // ---- contratos ----
    @GetMapping("/empleados/{id}/contratos") @PreAuthorize(LEER)
    public List<RrhhService.ContratoDto> contratos(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.contratos(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/empleados/{id}/contratos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearContrato(@PathVariable long id, @Valid @RequestBody ContratoNuevo r,
                                           @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearContrato(Tenant.empresaId(empresaId), id, r.tipo(), r.fechaInicio(), r.fechaFin(), r.remuneracion()));
    }

    // ---- asistencia del personal ----
    @GetMapping("/asistencia") @PreAuthorize(LEER)
    public List<RrhhService.AsistenciaFila> asistencia(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                                                       @RequestParam(required = false) Long empresaId) {
        return service.asistencia(Tenant.empresaId(empresaId), fecha);
    }

    @PutMapping("/asistencia") @PreAuthorize(GESTIONAR)
    public Map<String, Integer> guardarAsistencia(@Valid @RequestBody AsistRequest r, @RequestParam(required = false) Long empresaId) {
        List<RrhhService.AsistenciaItem> items = r.registros().stream()
                .map(i -> new RrhhService.AsistenciaItem(i.empleadoId(), i.estado(), i.horaEntrada(), i.horaSalida(), i.observacion())).toList();
        return Map.of("guardados", service.guardarAsistencia(Tenant.empresaId(empresaId), r.fecha(), items));
    }

    // ---- ausencias ----
    @GetMapping("/ausencias") @PreAuthorize(LEER)
    public List<RrhhService.AusenciaDto> ausencias(@RequestParam(required = false) String estado, @RequestParam(required = false) Long empleadoId,
                                                   @RequestParam(required = false) Long empresaId) {
        return service.ausencias(Tenant.empresaId(empresaId), estado, empleadoId);
    }

    @PostMapping("/ausencias") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> solicitar(@Valid @RequestBody AusenciaNueva r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.solicitarAusencia(Tenant.empresaId(empresaId), r.empleadoId(), r.tipo(), r.fechaInicio(), r.fechaFin(), r.motivo()));
    }

    @PatchMapping("/ausencias/{id}/resolver") @PreAuthorize(GESTIONAR)
    public Map<String, String> resolver(@PathVariable long id, @RequestParam boolean aprobar, @RequestParam(required = false) Long empresaId) {
        service.resolverAusencia(Tenant.empresaId(empresaId), id, aprobar);
        return Map.of("status", "ok");
    }

    @GetMapping("/empleados/{id}/vacaciones") @PreAuthorize(LEER)
    public RrhhService.SaldoVacaciones vacaciones(@PathVariable long id, @RequestParam(required = false) Integer anio,
                                                  @RequestParam(required = false) Long empresaId) {
        return service.saldoVacaciones(Tenant.empresaId(empresaId), id, anio == null ? LocalDate.now().getYear() : anio);
    }

    // ---- planilla ----
    @GetMapping("/planilla/config") @PreAuthorize(LEER)
    public PlanillaService.ConfigDto config(@RequestParam(required = false) Long empresaId) {
        return planillas.config(Tenant.empresaId(empresaId));
    }

    @PutMapping("/planilla/config") @PreAuthorize(GESTIONAR)
    public Map<String, String> guardarConfig(@Valid @RequestBody ConfigRequest r, @RequestParam(required = false) Long empresaId) {
        planillas.guardarConfig(Tenant.empresaId(empresaId), r.rmv(), r.asigFamPct(), r.essaludPct());
        return Map.of("status", "ok");
    }

    @GetMapping("/planillas") @PreAuthorize(LEER)
    public List<PlanillaService.PlanillaDto> planillas(@RequestParam(required = false) Long empresaId) {
        return planillas.planillas(Tenant.empresaId(empresaId));
    }

    @GetMapping("/planillas/{id}") @PreAuthorize(LEER)
    public PlanillaService.PlanillaConDetalle planilla(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return planillas.planilla(Tenant.empresaId(empresaId), id);
    }

    @GetMapping("/planillas/{id}/boleta/{empleadoId}") @PreAuthorize(LEER)
    public PlanillaService.Boleta boleta(@PathVariable long id, @PathVariable long empleadoId, @RequestParam(required = false) Long empresaId) {
        return planillas.boleta(Tenant.empresaId(empresaId), id, empleadoId);
    }

    @PostMapping("/planillas") @PreAuthorize(GESTIONAR)
    public PlanillaService.PlanillaConDetalle generar(@Valid @RequestBody PlanillaNueva r, @RequestParam(required = false) Long empresaId) {
        return planillas.generar(Tenant.empresaId(empresaId), r.periodo());
    }

    @PatchMapping("/planillas/{id}/cerrar") @PreAuthorize(GESTIONAR)
    public Map<String, String> cerrar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        planillas.cerrar(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    @DeleteMapping("/planillas/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> eliminar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        planillas.eliminar(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }
}
