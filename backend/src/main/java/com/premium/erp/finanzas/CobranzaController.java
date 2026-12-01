package com.premium.erp.finanzas;

import com.premium.erp.dominio.Caja;
import com.premium.erp.dominio.Pago;
import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cobranza")
public class CobranzaController {
    private static final String LEER = "hasAuthority('finanzas.read')";
    private static final String GESTIONAR = "hasAuthority('finanzas.manage')";
    private static final String CAJERO = "hasAuthority('caja.manage')";

    private final CobranzaService service;

    public CobranzaController(CobranzaService service) {
        this.service = service;
    }

    public record Item(@NotNull Long cuotaId, @NotNull @DecimalMin("0.01") BigDecimal monto) {}
    public record PagoNuevo(@NotNull Long alumnoId, @NotBlank String medio, @Size(max = 60) String referencia,
                            @NotEmpty @Valid List<Item> items) {}
    public record Anulacion(@NotBlank @Size(max = 200) String motivo) {}
    public record Apertura(@NotNull Long sucursalId, @NotNull @DecimalMin("0") BigDecimal montoInicial) {}
    public record Cierre(@NotNull @DecimalMin("0") BigDecimal montoContado) {}

    // ---- pagos ----
    @PostMapping("/pagos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(CAJERO)
    public CobranzaService.PagoConDetalle cobrar(@Valid @RequestBody PagoNuevo r, @RequestParam(required = false) Long empresaId) {
        List<CobranzaService.PagoItem> items = r.items().stream().map(i -> new CobranzaService.PagoItem(i.cuotaId(), i.monto())).toList();
        return service.cobrar(Tenant.empresaId(empresaId), r.alumnoId(), r.medio(), r.referencia(), items);
    }

    @GetMapping("/pagos") @PreAuthorize(LEER)
    public List<Pago> pagos(@RequestParam(required = false) Long alumnoId,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                               @RequestParam(required = false) String estado,
                                               @RequestParam(defaultValue = "100") int limite,
                                               @RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId), alumnoId, desde, hasta, estado, limite);
    }

    @GetMapping("/pagos/{id}") @PreAuthorize(LEER)
    public CobranzaService.PagoConDetalle pago(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.obtener(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/pagos/{id}/anular") @PreAuthorize(GESTIONAR)
    public CobranzaService.PagoConDetalle anular(@PathVariable long id, @Valid @RequestBody Anulacion r,
                                                 @RequestParam(required = false) Long empresaId) {
        return service.anular(Tenant.empresaId(empresaId), id, r.motivo());
    }

    // ---- caja ----
    @PostMapping("/caja/abrir") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(CAJERO)
    public Caja abrir(@Valid @RequestBody Apertura r, @RequestParam(required = false) Long empresaId) {
        return service.abrirCaja(Tenant.empresaId(empresaId), r.sucursalId(), r.montoInicial());
    }

    @GetMapping("/caja/actual") @PreAuthorize(CAJERO)
    public Caja actual(@RequestParam(required = false) Long empresaId) {
        return service.cajaActual(Tenant.empresaId(empresaId));
    }

    @PostMapping("/caja/cerrar") @PreAuthorize(CAJERO)
    public Caja cerrar(@Valid @RequestBody Cierre r, @RequestParam(required = false) Long empresaId) {
        return service.cerrarCaja(Tenant.empresaId(empresaId), r.montoContado());
    }

    @GetMapping("/caja") @PreAuthorize(LEER)
    public List<Caja> cajas(@RequestParam(required = false) String estado,
                                               @RequestParam(defaultValue = "50") int limite,
                                               @RequestParam(required = false) Long empresaId) {
        return service.cajas(Tenant.empresaId(empresaId), estado, limite);
    }
}
