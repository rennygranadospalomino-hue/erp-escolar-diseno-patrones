package com.premium.erp.alumnos;

import com.premium.erp.core.security.Tenant;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/alumnos/importar")
public class ImportacionAlumnosController {
    private final ImportacionAlumnosService service;

    public ImportacionAlumnosController(ImportacionAlumnosService service) {
        this.service = service;
    }

    @GetMapping("/plantilla") @PreAuthorize("hasAuthority('alumnos.manage')")
    public ResponseEntity<byte[]> plantilla() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("plantilla-alumnos.xlsx").build().toString())
                .body(service.plantilla());
    }

    /** soloValidar=true revisa el archivo y devuelve el reporte sin guardar nada. */
    @PostMapping @PreAuthorize("hasAuthority('alumnos.manage')")
    public ImportacionAlumnosService.Resultado importar(@RequestParam("archivo") MultipartFile archivo,
                                                        @RequestParam(defaultValue = "false") boolean soloValidar,
                                                        @RequestParam(required = false) Long empresaId) {
        return service.importar(Tenant.empresaId(empresaId), archivo, soloValidar);
    }
}
