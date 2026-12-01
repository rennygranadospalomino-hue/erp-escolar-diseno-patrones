package com.premium.erp.reportes;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reportes")
public class ReportesController {
    private final ReportesService service;

    public ReportesController(ReportesService service) {
        this.service = service;
    }

    public record Programar(@NotBlank String reporte, String formato, @NotBlank String frecuencia, Integer dia, Integer diasAtras) {}

    private static ResponseEntity<byte[]> descarga(ReportesService.Archivo a) {
        MediaType tipo = "PDF".equals(a.formato()) ? MediaType.APPLICATION_PDF
                : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        return ResponseEntity.ok().contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(a.nombre()).build().toString())
                .body(a.contenido());
    }

    @GetMapping("/catalogo")
    @PreAuthorize("hasAuthority('reportes.read')")
    public List<ReportesService.Def> catalogo(@RequestParam(required = false) Long empresaId) {
        return service.catalogo(Tenant.empresaId(empresaId));
    }

    @GetMapping("/programados")
    @PreAuthorize("hasAuthority('reportes.manage')")
    public List<ReportesService.ProgRow> programados(@RequestParam(required = false) Long empresaId) {
        return service.programados(Tenant.empresaId(empresaId));
    }

    @PostMapping("/programados")
    @PreAuthorize("hasAuthority('reportes.manage')")
    public Map<String, Long> programar(@Valid @RequestBody Programar r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearProgramado(Tenant.empresaId(empresaId), r.reporte(), r.formato(), r.frecuencia(), r.dia(), r.diasAtras()));
    }

    @PatchMapping("/programados/{id}/activo")
    @PreAuthorize("hasAuthority('reportes.manage')")
    public Map<String, String> activo(@PathVariable long id, @RequestParam boolean valor, @RequestParam(required = false) Long empresaId) {
        service.activoProgramado(Tenant.empresaId(empresaId), id, valor);
        return Map.of("status", "ok");
    }

    @PostMapping("/programados/{id}/ejecutar")
    @PreAuthorize("hasAuthority('reportes.manage')")
    public Map<String, Long> ejecutar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return Map.of("ejecucionId", service.ejecutarAhora(Tenant.empresaId(empresaId), id));
    }

    @GetMapping("/ejecuciones")
    @PreAuthorize("hasAuthority('reportes.manage')")
    public List<ReportesService.EjecucionDto> ejecuciones(@RequestParam(required = false) Long empresaId) {
        return service.ejecuciones(Tenant.empresaId(empresaId));
    }

    @GetMapping("/ejecuciones/{id}/archivo")
    @PreAuthorize("hasAuthority('reportes.manage')")
    public ResponseEntity<byte[]> archivo(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return descarga(service.ejecucion(Tenant.empresaId(empresaId), id));
    }

    /** formato: JSON (por defecto), XLSX o PDF. Filtros: anioId, seccionId, desde, hasta (AAAA-MM-DD). */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('reportes.read')")
    public ResponseEntity<?> reporte(@PathVariable String id, @RequestParam(required = false) String formato,
                                     @RequestParam Map<String, String> filtros, @RequestParam(required = false) Long empresaId) {
        Object r = service.exportar(Tenant.empresaId(empresaId), id, formato, filtros);
        if (r instanceof ReportesService.Archivo a) return descarga(a);
        return ResponseEntity.ok(r);
    }
}
