package com.premium.erp.facturacion;

import com.premium.erp.dominio.Comprobante;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.shared.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/facturacion")
public class FacturacionController {
    private static final String LEER = "hasAuthority('facturacion.read')";
    private static final String EMITIR = "hasAuthority('facturacion.emit')";
    private static final String CONFIG = "hasAuthority('facturacion.configure')";

    private final FacturacionService service;

    public FacturacionController(FacturacionService service) {
        this.service = service;
    }

    public record Emision(@NotNull Long pagoId, String tipo, FacturacionService.ClienteReq cliente, Boolean enviar) {}
    public record Anulacion(@NotBlank @Size(max = 200) String motivo) {}

    @GetMapping("/config") @PreAuthorize(LEER)
    public Map<String, Object> config(@RequestParam(required = false) Long empresaId) {
        return service.configCompleta(Tenant.empresaId(empresaId));
    }

    @PutMapping("/config") @PreAuthorize(CONFIG)
    public FacturacionService.Config guardar(@RequestBody FacturacionService.ConfigReq r, @RequestParam(required = false) Long empresaId) {
        return service.guardarConfig(Tenant.empresaId(empresaId), r);
    }

    @PostMapping(value = "/credenciales", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(CONFIG)
    public Map<String, Object> credenciales(@RequestParam(required = false) String usuarioSol, @RequestParam(required = false) String claveSol,
                                            @RequestParam(required = false) String claveCertificado,
                                            @RequestParam(required = false) MultipartFile certificado,
                                            @RequestParam(required = false) Long empresaId) throws IOException {
        long e = Tenant.empresaId(empresaId);
        service.guardarCredenciales(e, usuarioSol, claveSol, certificado == null || certificado.isEmpty() ? null : certificado.getBytes(), claveCertificado);
        return service.configCompleta(e);
    }

    @PostMapping("/probar") @PreAuthorize(CONFIG)
    public Map<String, Object> probar(@RequestParam(required = false) Long empresaId) {
        return service.probar(Tenant.empresaId(empresaId));
    }

    @PostMapping("/emitir") @PreAuthorize(EMITIR)
    public Comprobante emitir(@Valid @RequestBody Emision r, @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        Comprobante c = service.emitir(e, r.pagoId(), r.tipo(), r.cliente());
        return r.enviar() == null || r.enviar() ? service.enviar(e, c.id()) : c;
    }

    @GetMapping("/comprobantes") @PreAuthorize(LEER)
    public List<Comprobante> listar(@RequestParam(required = false) String estado, @RequestParam(required = false) String tipo,
                                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                                       @RequestParam(required = false) String q, @RequestParam(defaultValue = "100") int limite,
                                                       @RequestParam(required = false) Long empresaId) {
        return service.listar(Tenant.empresaId(empresaId), estado, tipo, desde, hasta, q, limite);
    }

    @GetMapping("/comprobantes/{id}") @PreAuthorize(LEER)
    public Map<String, Object> detalle(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.detalle(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/comprobantes/{id}/enviar") @PreAuthorize(EMITIR)
    public Comprobante enviar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.enviar(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/comprobantes/{id}/consultar") @PreAuthorize(EMITIR)
    public Comprobante consultar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.consultar(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/comprobantes/{id}/anular") @PreAuthorize(EMITIR)
    public Comprobante anular(@PathVariable long id, @Valid @RequestBody Anulacion r, @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        Comprobante c = service.anular(e, id, r.motivo());
        // si se creo una nota de credito, se envia de inmediato
        return "BORRADOR".equals(c.estado()) && "07".equals(c.tipoCodigo()) ? service.enviar(e, c.id()) : c;
    }

    @GetMapping("/comprobantes/{id}/xml") @PreAuthorize(LEER)
    public ResponseEntity<byte[]> xml(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        return archivo(service.xml(e, id), service.nombreArchivo(e, id) + ".xml", MediaType.APPLICATION_XML);
    }

    @GetMapping("/comprobantes/{id}/cdr") @PreAuthorize(LEER)
    public ResponseEntity<byte[]> cdr(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        return archivo(service.cdr(e, id), "R-" + service.nombreArchivo(e, id) + ".zip", MediaType.parseMediaType("application/zip"));
    }

    @GetMapping("/pago/{pagoId}") @PreAuthorize(LEER)
    public Map<String, Object> deCobro(@PathVariable long pagoId, @RequestParam(required = false) Long empresaId) {
        return service.deCobro(Tenant.empresaId(empresaId), pagoId);
    }

    @GetMapping("/pendientes") @PreAuthorize(LEER)
    public List<Map<String, Object>> pendientes(@RequestParam(defaultValue = "100") int limite, @RequestParam(required = false) Long empresaId) {
        return service.pagosSinComprobante(Tenant.empresaId(empresaId), limite);
    }

    @GetMapping("/resumen") @PreAuthorize(LEER)
    public Map<String, Object> resumen(@RequestParam(required = false) Long empresaId) {
        return service.resumen(Tenant.empresaId(empresaId));
    }

    private static ResponseEntity<byte[]> archivo(byte[] datos, String nombre, MediaType tipo) {
        return ResponseEntity.ok().contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nombre.replaceAll("[^A-Za-z0-9._-]", "_") + "\"").body(datos);
    }
}
