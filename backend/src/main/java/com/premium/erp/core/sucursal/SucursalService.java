package com.premium.erp.core.sucursal;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.saas.SaasService;
import com.premium.erp.shared.ApiException;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SucursalService {
    private final JdbcClient jdbc;
    private final AuditService audit;

    private final SaasService saas;

    public SucursalService(JdbcClient jdbc, AuditService audit, SaasService saas) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.saas = saas;
    }

    public record SucursalDto(Long id, Long empresaId, String codigo, String nombre, String direccion,
                              String telefono, boolean esPrincipal, boolean activo) {}

    private static final String COLS = "id, empresa_id, codigo, nombre, direccion, telefono, es_principal, activo";

    public List<SucursalDto> listar(long empresaId) {
        return jdbc.sql("SELECT " + COLS + " FROM sucursal WHERE empresa_id = :e ORDER BY es_principal DESC, nombre")
                .param("e", empresaId).query(SucursalDto.class).list();
    }

    public SucursalDto obtener(long empresaId, long id) {
        return jdbc.sql("SELECT " + COLS + " FROM sucursal WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", empresaId).query(SucursalDto.class).optional()
                .orElseThrow(() -> ApiException.notFound("Sucursal no encontrada"));
    }

    @Transactional
    public long crear(long empresaId, String codigo, String nombre, String direccion, String telefono, boolean esPrincipal) {
        saas.exigirCupo(empresaId, "SEDES");
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO sucursal (empresa_id, codigo, nombre, direccion, telefono, es_principal) "
                        + "VALUES (:e, :c, :n, :d, :t, :p)")
                .param("e", empresaId).param("c", codigo.trim().toUpperCase()).param("n", nombre.trim())
                .param("d", direccion).param("t", telefono).param("p", esPrincipal).update(kh);
        long id = kh.getKey().longValue();
        if (esPrincipal) soloUnaPrincipal(empresaId, id);
        audit.registrar(empresaId, "CREAR", "sucursal", id, null);
        return id;
    }

    @Transactional
    public void actualizar(long empresaId, long id, String nombre, String direccion, String telefono, boolean esPrincipal) {
        int n = jdbc.sql("UPDATE sucursal SET nombre = :n, direccion = :d, telefono = :t, es_principal = :p, "
                        + "modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("n", nombre.trim()).param("d", direccion).param("t", telefono).param("p", esPrincipal)
                .param("id", id).param("e", empresaId).update();
        if (n == 0) throw ApiException.notFound("Sucursal no encontrada");
        if (esPrincipal) soloUnaPrincipal(empresaId, id);
        audit.registrar(empresaId, "EDITAR", "sucursal", id, null);
    }

    @Transactional
    public void cambiarActivo(long empresaId, long id, boolean activo) {
        int n = jdbc.sql("UPDATE sucursal SET activo = :a, modificado_en = NOW(3) WHERE id = :id AND empresa_id = :e")
                .param("a", activo).param("id", id).param("e", empresaId).update();
        if (n == 0) throw ApiException.notFound("Sucursal no encontrada");
        audit.registrar(empresaId, activo ? "ACTIVAR" : "DESACTIVAR", "sucursal", id, null);
    }

    private void soloUnaPrincipal(long empresaId, long id) {
        jdbc.sql("UPDATE sucursal SET es_principal = 0 WHERE empresa_id = :e AND id <> :id")
                .param("e", empresaId).param("id", id).update();
    }
}
