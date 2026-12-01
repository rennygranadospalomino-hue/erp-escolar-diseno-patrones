package com.premium.erp.core.empresa;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.core.usuario.UsuarioService;
import com.premium.erp.saas.SaasService;
import com.premium.erp.shared.ApiException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmpresaService {
    private final JdbcClient jdbc;
    private final UsuarioService usuarios;
    private final AuditService audit;
    private final SaasService saas;

    public EmpresaService(JdbcClient jdbc, UsuarioService usuarios, AuditService audit, SaasService saas) {
        this.jdbc = jdbc;
        this.usuarios = usuarios;
        this.audit = audit;
        this.saas = saas;
    }

    public record EmpresaDto(Long id, String ruc, String razonSocial, String nombreComercial, String direccion,
                             String telefono, String email, String moneda, String zonaHoraria, boolean activo) {}

    private static final String COLS =
            "id, ruc, razon_social, nombre_comercial, direccion, telefono, email, moneda, zona_horaria, activo";

    public List<EmpresaDto> listar() {
        Tenant.exigirSuperadmin();
        return jdbc.sql("SELECT " + COLS + " FROM empresa ORDER BY razon_social").query(EmpresaDto.class).list();
    }

    public EmpresaDto obtener(long id) {
        return jdbc.sql("SELECT " + COLS + " FROM empresa WHERE id = :id").param("id", id)
                .query(EmpresaDto.class).optional().orElseThrow(() -> ApiException.notFound("Empresa no encontrada"));
    }

    /** Crea el cliente completo: empresa + sede principal + administrador + prueba gratuita. Solo superadmin. */
    @Transactional
    public long crear(String ruc, String razonSocial, String nombreComercial, String direccion, String telefono,
                      String email, String adminUsername, String adminEmail, String adminPassword,
                      String adminNombres, String adminApellidos, String planCodigo) {
        Tenant.exigirSuperadmin();
        return crearInterno(ruc, razonSocial, nombreComercial, direccion, telefono, email, adminUsername, adminEmail,
                adminPassword, adminNombres, adminApellidos, planCodigo);
    }

    /** Misma alta sin exigir superadmin: la usa el registro autoservicio (que aplica sus propias reglas). */
    @Transactional
    public long crearInterno(String ruc, String razonSocial, String nombreComercial, String direccion, String telefono,
                             String email, String adminUsername, String adminEmail, String adminPassword,
                             String adminNombres, String adminApellidos, String planCodigo) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO empresa (ruc, razon_social, nombre_comercial, direccion, telefono, email) "
                        + "VALUES (:ruc, :rs, :nc, :d, :t, :em)")
                .param("ruc", ruc.trim()).param("rs", razonSocial.trim()).param("nc", nombreComercial)
                .param("d", direccion).param("t", telefono).param("em", email).update(kh);
        long empresaId = kh.getKey().longValue();
        saas.iniciarPrueba(empresaId, planCodigo);

        KeyHolder ks = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO sucursal (empresa_id, codigo, nombre, es_principal) VALUES (:e, 'PRINCIPAL', 'Sede principal', 1)")
                .param("e", empresaId).update(ks);
        long sucursalId = ks.getKey().longValue();

        usuarios.crear(empresaId, adminUsername, adminEmail, adminPassword, adminNombres, adminApellidos,
                List.of("ADMIN_EMPRESA"), List.of(sucursalId));

        Map<String, Object> det = new LinkedHashMap<>();
        det.put("ruc", ruc.trim());
        det.put("razonSocial", razonSocial.trim());
        audit.registrar(empresaId, "CREAR", "empresa", empresaId, det);
        return empresaId;
    }

    /** Edita datos de una empresa. Superadmin: cualquiera. Administrador de empresa: solo la suya. */
    @Transactional
    public void actualizar(long id, String razonSocial, String nombreComercial, String direccion, String telefono,
                           String email, String moneda, String zonaHoraria) {
        int n = jdbc.sql("UPDATE empresa SET razon_social = :rs, nombre_comercial = :nc, direccion = :d, telefono = :t, "
                        + "email = :em, moneda = :mo, zona_horaria = :z, modificado_en = NOW(3) WHERE id = :id")
                .param("rs", razonSocial.trim()).param("nc", nombreComercial).param("d", direccion)
                .param("t", telefono).param("em", email).param("mo", moneda.trim().toUpperCase())
                .param("z", zonaHoraria.trim()).param("id", id).update();
        if (n == 0) throw ApiException.notFound("Empresa no encontrada");
        audit.registrar(id, "EDITAR", "empresa", id, null);
    }

    @Transactional
    public void cambiarActivo(long id, boolean activo) {
        Tenant.exigirSuperadmin();
        int n = jdbc.sql("UPDATE empresa SET activo = :a, modificado_en = NOW(3) WHERE id = :id")
                .param("a", activo).param("id", id).update();
        if (n == 0) throw ApiException.notFound("Empresa no encontrada");
        if (!activo) {
            jdbc.sql("UPDATE refresh_token rt JOIN usuario u ON u.id = rt.usuario_id SET rt.revocado = 1 WHERE u.empresa_id = :id")
                    .param("id", id).update();
        }
        audit.registrar(id, activo ? "ACTIVAR" : "DESACTIVAR", "empresa", id, null);
    }
}
