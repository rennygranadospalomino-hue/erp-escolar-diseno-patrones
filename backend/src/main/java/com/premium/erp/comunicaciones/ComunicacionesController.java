package com.premium.erp.comunicaciones;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/comunicaciones")
public class ComunicacionesController {
    private static final String LEER = "hasAuthority('comunicaciones.read')";
    private static final String GESTIONAR = "hasAuthority('comunicaciones.manage')";

    private final ComunicacionesService service;

    public ComunicacionesController(ComunicacionesService service) {
        this.service = service;
    }

    public record ComunicadoNuevo(@NotBlank @Size(max = 150) String titulo, @NotBlank @Size(max = 5000) String cuerpo,
                                  @NotBlank String audiencia, Long nivelId, Long gradoId, Long seccionId,
                                  Boolean porCorreo, Boolean porWhatsapp, Boolean porSms, Boolean publicar) {}
    public record EventoNuevo(@NotBlank @Size(max = 150) String titulo, @Size(max = 500) String descripcion, @NotNull LocalDate fechaInicio,
                              LocalDate fechaFin, LocalTime hora, @Size(max = 120) String lugar, String audiencia,
                              Long nivelId, Long gradoId, Long seccionId) {}
    public record MensajeNuevo(@NotNull Long aUsuarioId, @NotBlank @Size(max = 150) String asunto, @NotBlank @Size(max = 5000) String cuerpo) {}

    private static boolean si(Boolean b) { return b != null && b; }

    // ---- Comunicados ----
    @GetMapping("/comunicados") @PreAuthorize(LEER)
    public List<ComunicacionesService.ComunicadoDto> comunicados(@RequestParam(required = false) String estado,
                                                                @RequestParam(required = false) Long empresaId) {
        return service.comunicados(Tenant.empresaId(empresaId), estado);
    }

    @PostMapping("/comunicados") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Object> crearComunicado(@Valid @RequestBody ComunicadoNuevo r, @RequestParam(required = false) Long empresaId) {
        long e = Tenant.empresaId(empresaId);
        long id = service.crearComunicado(e, r.titulo(), r.cuerpo(), r.audiencia(), r.nivelId(), r.gradoId(), r.seccionId(),
                si(r.porCorreo()), si(r.porWhatsapp()), si(r.porSms()));
        int cola = si(r.publicar()) ? service.publicar(e, id) : 0;
        return Map.of("id", id, "notificaciones", cola);
    }

    @PostMapping("/comunicados/{id}/publicar") @PreAuthorize(GESTIONAR)
    public Map<String, Object> publicar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return Map.of("status", "ok", "notificaciones", service.publicar(Tenant.empresaId(empresaId), id));
    }

    @PostMapping("/comunicados/{id}/archivar") @PreAuthorize(GESTIONAR)
    public Map<String, String> archivar(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.archivar(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    @DeleteMapping("/comunicados/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> eliminarComunicado(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.eliminarComunicado(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    @PostMapping("/comunicados/{id}/leido") @PreAuthorize(LEER)
    public Map<String, String> leido(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.marcarLeido(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    // ---- Agenda ----
    @GetMapping("/agenda") @PreAuthorize(LEER)
    public List<ComunicacionesService.EventoDto> agenda(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                                        @RequestParam(required = false) Long empresaId) {
        return service.agenda(Tenant.empresaId(empresaId), desde, hasta);
    }

    @PostMapping("/agenda") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(GESTIONAR)
    public Map<String, Long> crearEvento(@Valid @RequestBody EventoNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.crearEvento(Tenant.empresaId(empresaId), r.titulo(), r.descripcion(), r.fechaInicio(), r.fechaFin(),
                r.hora(), r.lugar(), r.audiencia(), r.nivelId(), r.gradoId(), r.seccionId()));
    }

    @DeleteMapping("/agenda/{id}") @PreAuthorize(GESTIONAR)
    public Map<String, String> eliminarEvento(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.eliminarEvento(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    // ---- Mensajeria ----
    @GetMapping("/mensajes") @PreAuthorize(LEER)
    public List<ComunicacionesService.MensajeDto> mensajes(@RequestParam(defaultValue = "recibidos") String tipo,
                                                          @RequestParam(required = false) Long empresaId) {
        return service.mensajes(Tenant.empresaId(empresaId), "enviados".equalsIgnoreCase(tipo));
    }

    @GetMapping("/mensajes/contactos") @PreAuthorize(LEER)
    public List<ComunicacionesService.ContactoDto> contactos(@RequestParam(required = false) Long empresaId) {
        return service.contactos(Tenant.empresaId(empresaId));
    }

    @GetMapping("/mensajes/no-leidos") @PreAuthorize(LEER)
    public Map<String, Integer> noLeidos(@RequestParam(required = false) Long empresaId) {
        return Map.of("noLeidos", service.noLeidos(Tenant.empresaId(empresaId)));
    }

    @GetMapping("/mensajes/{id}") @PreAuthorize(LEER)
    public ComunicacionesService.MensajeDto mensaje(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        return service.mensaje(Tenant.empresaId(empresaId), id);
    }

    @PostMapping("/mensajes") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(LEER)
    public Map<String, Long> enviar(@Valid @RequestBody MensajeNuevo r, @RequestParam(required = false) Long empresaId) {
        return Map.of("id", service.enviarMensaje(Tenant.empresaId(empresaId), r.aUsuarioId(), r.asunto(), r.cuerpo()));
    }

    @DeleteMapping("/mensajes/{id}") @PreAuthorize(LEER)
    public Map<String, String> eliminarMensaje(@PathVariable long id, @RequestParam(required = false) Long empresaId) {
        service.eliminarMensaje(Tenant.empresaId(empresaId), id);
        return Map.of("status", "ok");
    }

    // ---- Notificaciones ----
    @GetMapping("/notificaciones") @PreAuthorize(GESTIONAR)
    public List<ComunicacionesService.NotificacionDto> notificaciones(@RequestParam(required = false) String estado,
                                                                     @RequestParam(required = false) Long empresaId) {
        return service.notificaciones(Tenant.empresaId(empresaId), estado);
    }

    @GetMapping("/notificaciones/resumen") @PreAuthorize(GESTIONAR)
    public Map<String, Integer> resumen(@RequestParam(required = false) Long empresaId) {
        return service.resumenNotificaciones(Tenant.empresaId(empresaId));
    }

    @PostMapping("/notificaciones/procesar") @PreAuthorize(GESTIONAR)
    public Map<String, Object> procesar(@RequestParam(required = false) Long empresaId) {
        return service.procesar(Tenant.empresaId(empresaId));
    }

    @PostMapping("/notificaciones/recordatorios-cobranza") @PreAuthorize(GESTIONAR)
    public Map<String, Object> recordatorios(@RequestParam(defaultValue = "EMAIL") String canal, @RequestParam(required = false) Long empresaId) {
        return Map.of("encoladas", service.recordatoriosCobranza(Tenant.empresaId(empresaId), canal));
    }
}
