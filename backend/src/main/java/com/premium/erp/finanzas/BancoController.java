package com.premium.erp.finanzas;

import com.premium.erp.core.security.Tenant;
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
@RequestMapping("/api/v1/bancos")
public class BancoController {
    private static final String LEER = "hasAuthority('finanzas.read')";
    private static final String GESTIONAR = "hasAuthority('finanzas.manage')";

    private final BancoService service;

    public BancoController(BancoService service) {
        this.service = service;
    }

    public record CuentaNueva(@NotBlank @Size(max = 60) String banco, @NotBlank @Size(max = 40) String numero,
                              @Size(max = 3) String moneda, @DecimalMin("0") BigDecimal saldoInicial) {}
    public record MovimientoNuevo(@NotNull LocalDate fecha, @NotBlank String tipo, @NotNull @DecimalMin("0.01") BigDecimal monto,
                                  @NotBlank @Size(max = 200) String descripcion, @Size(max = 60) String referencia) {}

    @GetMapping("/cuentas") @PreAuthorize(LEER)
    public List<BancoService.CuentaDto> cuentas(@RequestParam(required = false) Long empresaId) {
        return service.cuentas(Tenant.empresaId(empresaId));
    }

    @PostMapping("/cuentas") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearCuenta(@Valid @RequestBody CuentaNueva r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearCuenta(Tenant.empresaId(empresaId), r.banco(), r.numero(), r.moneda(), r.saldoInicial()));
    }

    @GetMapping("/cuentas/{id}/movimientos") @PreAuthorize(LEER)
    public List<BancoService.MovimientoDto> movimientos(@PathVariable long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Boolean conciliado, @RequestParam(required = false) Long empresaId) {
        return service.movimientos(Tenant.empresaId(empresaId), id, desde, hasta, conciliado);
    }

    @PostMapping("/cuentas/{id}/movimientos") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> registrar(@PathVariable long id, @Valid @RequestBody MovimientoNuevo r,
                                       @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.registrarMovimiento(Tenant.empresaId(empresaId), id, r.fecha(), r.tipo(), r.monto(),
                r.descripcion(), r.referencia()));
    }

    @PatchMapping("/movimientos/{id}/conciliar") @PreAuthorize(GESTIONAR)
    public Map<String, String> conciliar(@PathVariable long id, @RequestParam(defaultValue = "true") boolean valor,
                                         @RequestParam(required = false) Long empresaId) {
        service.conciliar(Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }
}
