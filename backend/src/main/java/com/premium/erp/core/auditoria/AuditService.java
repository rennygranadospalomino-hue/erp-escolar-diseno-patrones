package com.premium.erp.core.auditoria;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuditService {
    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public AuditService(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /** Registra con el usuario actual (si lo hay) y la empresa indicada. */
    public void registrar(Long empresaId, String accion, String entidad, Object entidadId, Map<String, Object> detalle) {
        AuthUser u = Tenant.userOrNull();
        registrar(empresaId, u == null ? null : u.id(), accion, entidad, entidadId, detalle);
    }

    public void registrar(Long empresaId, Long usuarioId, String accion, String entidad, Object entidadId,
                          Map<String, Object> detalle) {
        try {
            String json = detalle == null ? null : mapper.writeValueAsString(detalle);
            jdbc.sql("INSERT INTO auditoria (empresa_id, usuario_id, accion, entidad, entidad_id, detalle, ip) "
                            + "VALUES (:e, :u, :a, :en, :eid, :d, :ip)")
                    .param("e", empresaId)
                    .param("u", usuarioId)
                    .param("a", accion)
                    .param("en", entidad)
                    .param("eid", entidadId == null ? null : String.valueOf(entidadId))
                    .param("d", json)
                    .param("ip", ip())
                    .update();
        } catch (Exception e) {
            log.error("No se pudo registrar auditoria {} {}", accion, entidad, e);
        }
    }

    private String ip() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a) {
            return a.getRequest().getRemoteAddr();
        }
        return null;
    }
}
