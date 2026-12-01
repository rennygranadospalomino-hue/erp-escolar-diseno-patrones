package com.premium.erp.saas;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Panel del superadministrador de la plataforma. */
@RestController
@RequestMapping("/api/v1/saas")
@PreAuthorize("hasAuthority('saas.manage')")
public class SaasController {
    private final SaasService saas;
    private final ConsolaSaasService consola;

    public SaasController(SaasService saas, ConsolaSaasService consola) {
        this.saas = saas;
        this.consola = consola;
    }

    public record PlanEdicion(@NotBlank @Size(max = 80) String nombre, @Size(max = 300) String descripcion,
                              @NotNull @DecimalMin("0") BigDecimal precioMensual, Integer maxAlumnos, Integer maxSedes,
                              Integer maxUsuarios, @NotNull List<String> funciones) {}
    public record CambioPlan(@NotBlank String planCodigo, @NotBlank String ciclo) {}
    public record Motivo(@NotBlank @Size(max = 150) String motivo) {}
    public record Pago(@NotBlank String medio, @Size(max = 100) String referencia) {}

    @GetMapping("/resumen")
    public Map<String, Object> resumen() {
        return saas.resumen();
    }

    @GetMapping("/colegios")
    public List<SaasService.ColegioRow> colegios() {
        return saas.colegios();
    }

    @GetMapping("/planes")
    public List<SaasService.PlanDto> planes() {
        return saas.planes(false);
    }

    @PutMapping("/planes/{id}")
    public Map<String, String> editarPlan(@PathVariable long id, @Valid @RequestBody PlanEdicion r) {
        saas.editarPlan(id, r.nombre(), r.descripcion(), r.precioMensual(), r.maxAlumnos(), r.maxSedes(), r.maxUsuarios(), r.funciones());
        return Map.of("status", "ok");
    }

    @GetMapping("/facturas")
    public List<SaasService.FacturaDto> facturas(@RequestParam(required = false) String estado,
                                                 @RequestParam(name = "colegioId", required = false) Long colegioId) {
        return saas.facturas(colegioId, estado);
    }

    @PostMapping("/colegios/{id}/plan")
    public Map<String, Object> cambiarPlan(@PathVariable long id, @Valid @RequestBody CambioPlan r) {
        return saas.cambiarPlan(id, r.planCodigo(), r.ciclo().trim().toUpperCase());
    }

    @PostMapping("/colegios/{id}/suspender")
    public Map<String, String> suspender(@PathVariable long id, @Valid @RequestBody Motivo r) {
        saas.suspender(id, r.motivo());
        return Map.of("status", "ok");
    }

    @PostMapping("/colegios/{id}/reactivar")
    public Map<String, String> reactivar(@PathVariable long id) {
        saas.reactivar(id);
        return Map.of("status", "ok");
    }

    @PostMapping("/colegios/{id}/cancelar")
    public Map<String, String> cancelar(@PathVariable long id, @Valid @RequestBody Motivo r) {
        saas.cancelar(id, r.motivo());
        return Map.of("status", "ok");
    }

    @PostMapping("/colegios/{id}/extender-prueba")
    public Map<String, Object> extenderPrueba(@PathVariable long id, @RequestParam int dias) {
        return Map.of("finPrueba", saas.extenderPrueba(id, dias));
    }

    @PutMapping("/colegios/{id}/marca")
    public Map<String, String> marca(@PathVariable long id, @RequestBody SaasService.MarcaDto m) {
        saas.guardarMarca(id, m, true);
        return Map.of("status", "ok");
    }

    @PostMapping("/facturas/{id}/pagar")
    public Map<String, Object> pagar(@PathVariable long id, @Valid @RequestBody Pago r) {
        return saas.pagarFactura(id, r.medio(), r.referencia());
    }

    @PostMapping("/facturas/{id}/anular")
    public Map<String, Object> anular(@PathVariable long id) {
        return saas.anularFactura(id);
    }

    /** Ejecuta la tarea diaria. fecha (opcional) permite simular otro dia, util para probar cobros y suspensiones. */
    @PostMapping("/procesar")
    public Map<String, Object> procesar(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
        return saas.procesar(fecha);
    }

    // ---- consola SaaS ----
    @GetMapping("/tablero")
    public Map<String, Object> tablero() {
        return consola.tablero();
    }

    @GetMapping("/colegios/{id}")
    public Map<String, Object> ficha(@PathVariable long id) {
        return consola.ficha(id);
    }

    @PostMapping("/colegios/{id}/soporte")
    public Map<String, Object> iniciarSoporte(@PathVariable long id) {
        return consola.iniciarSoporte(id);
    }

    @PostMapping("/colegios/{id}/soporte/fin")
    public Map<String, String> finSoporte(@PathVariable long id) {
        consola.finSoporte(id);
        return Map.of("status", "ok");
    }

    @PostMapping("/colegios/{id}/clave-temporal")
    public Map<String, Object> claveTemporal(@PathVariable long id) {
        return consola.claveTemporal(id);
    }

    @GetMapping("/auditoria")
    public Map<String, Object> auditoria(@RequestParam(name = "colegioId", required = false) Long colegioId,
                                         @RequestParam(required = false) String accion,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                         @RequestParam(defaultValue = "200") int limite) {
        return consola.auditoria(colegioId, accion, desde, hasta, limite);
    }

    @GetMapping("/sistema")
    public Map<String, Object> sistema() {
        return consola.sistema();
    }
}
