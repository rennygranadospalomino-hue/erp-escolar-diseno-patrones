package com.premium.erp.evaluacion;

import com.premium.erp.core.security.Tenant;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notas/libreta")
public class LibretaPdfController {
    private final LibretaPdfService pdf;

    public LibretaPdfController(LibretaPdfService pdf) {
        this.pdf = pdf;
    }

    @GetMapping("/{matriculaId}/pdf") @PreAuthorize("hasAuthority('notas.read')")
    public ResponseEntity<byte[]> descargar(@PathVariable long matriculaId, @RequestParam(required = false) Long empresaId) {
        byte[] bytes = pdf.generar(Tenant.empresaId(empresaId), matriculaId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename("libreta-" + matriculaId + ".pdf").build().toString())
                .body(bytes);
    }
}
