package com.premium.erp.saas;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints sin sesion: catalogo de planes, registro autoservicio y marca del colegio por subdominio. */
@RestController
@RequestMapping("/api/v1/public")
public class PublicController {
    private final SaasService saas;
    private final RegistroService registro;
    private final String dominioBase;

    public PublicController(SaasService saas, RegistroService registro, @Value("${erp.saas.dominio-base:}") String dominioBase) {
        this.saas = saas;
        this.registro = registro;
        this.dominioBase = dominioBase == null ? "" : dominioBase.trim().toLowerCase();
    }

    public record Registro(
            @NotBlank @Pattern(regexp = "\\d{11}", message = "El RUC debe tener 11 digitos") String ruc,
            @NotBlank @Size(max = 200) String razonSocial,
            @Size(max = 200) String nombreComercial,
            @NotBlank @Email @Size(max = 150) String email,
            @Size(max = 30) String telefono,
            @NotBlank @Size(min = 3, max = 60) String adminUsername,
            @NotBlank @Size(min = 8, max = 72) String adminPassword,
            @NotBlank @Size(max = 120) String adminNombres,
            @NotBlank @Size(max = 120) String adminApellidos,
            String planCodigo,
            @AssertTrue(message = "Debe aceptar los terminos del servicio") boolean aceptaTerminos) {}

    @GetMapping("/planes")
    public List<SaasService.PlanDto> planes() {
        return saas.planes(true);
    }

    @PostMapping("/registro")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> registrar(@Valid @RequestBody Registro r, HttpServletRequest req) {
        return registro.registrar(req.getRemoteAddr(), r.ruc(), r.razonSocial(), r.nombreComercial(), r.email(), r.telefono(),
                r.adminUsername(), r.adminPassword(), r.adminNombres(), r.adminApellidos(), r.planCodigo());
    }

    @GetMapping("/marca")
    public Map<String, Object> marca(@RequestParam(required = false) String subdominio) {
        return saas.marcaPublica(subdominio);
    }

    /**
     * Pregunta del proxy (Caddy, "on_demand_tls ask"): solo autoriza emitir certificado para el dominio base,
     * www y subdominios de colegios existentes. Evita que terceros agoten los limites de emision del certificador.
     */
    @GetMapping("/tls-permitido")
    public ResponseEntity<Void> tlsPermitido(@RequestParam(required = false) String domain) {
        if (dominioBase.isEmpty() || domain == null) return ResponseEntity.notFound().build();
        String d = domain.trim().toLowerCase();
        if (d.equals(dominioBase) || d.equals("www." + dominioBase)) return ResponseEntity.ok().build();
        String sufijo = "." + dominioBase;
        if (d.endsWith(sufijo)) {
            String sub = d.substring(0, d.length() - sufijo.length());
            if (!sub.contains(".") && Boolean.TRUE.equals(saas.marcaPublica(sub).get("encontrada"))) return ResponseEntity.ok().build();
        }
        return ResponseEntity.notFound().build();
    }
}
