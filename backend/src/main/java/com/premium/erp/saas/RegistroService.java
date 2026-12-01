package com.premium.erp.saas;

import com.premium.erp.academico.AcademicoService;
import com.premium.erp.core.empresa.EmpresaService;
import com.premium.erp.shared.ApiException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Alta autoservicio: un colegio se registra solo, recibe la prueba gratuita y su estructura academica inicial. */
@Service
public class RegistroService {
    private static final int MAX_POR_HORA = 5;
    private final EmpresaService empresas;
    private final AcademicoService academico;
    private final SaasService saas;
    private final boolean habilitado;
    private final Map<String, List<Long>> intentos = new ConcurrentHashMap<>();

    public RegistroService(EmpresaService empresas, AcademicoService academico, SaasService saas,
                           @Value("${erp.saas.registro-publico:true}") boolean habilitado) {
        this.empresas = empresas;
        this.academico = academico;
        this.saas = saas;
        this.habilitado = habilitado;
    }

    /** Solo cuentan los registros exitosos: es lo que consume recursos y lo que un abuso crearia en masa. */
    private void verificarLimite(String ip) {
        List<Long> l = intentos.computeIfAbsent(ip == null ? "?" : ip, k -> new ArrayList<>());
        synchronized (l) {
            l.removeIf(t -> t < System.currentTimeMillis() - 3_600_000L);
            if (l.size() >= MAX_POR_HORA) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Demasiados registros desde esta conexion. Intente mas tarde.");
            }
        }
    }

    private void anotarExito(String ip) {
        List<Long> l = intentos.computeIfAbsent(ip == null ? "?" : ip, k -> new ArrayList<>());
        synchronized (l) {
            l.add(System.currentTimeMillis());
        }
    }

    @Transactional
    public Map<String, Object> registrar(String ip, String ruc, String razonSocial, String nombreComercial, String email,
                                         String telefono, String adminUsername, String adminPassword, String adminNombres,
                                         String adminApellidos, String planCodigo) {
        if (!habilitado) throw ApiException.forbidden("El registro de colegios no esta habilitado");
        String plan = planCodigo == null || planCodigo.isBlank() ? "PRO" : planCodigo.trim().toUpperCase();
        if (!plan.equals("BASICO") && !plan.equals("PRO")) throw ApiException.badRequest("Plan no disponible para registro directo");
        verificarLimite(ip);
        long id = empresas.crearInterno(ruc, razonSocial, nombreComercial, null, telefono, email, adminUsername, email,
                adminPassword, adminNombres, adminApellidos, plan);
        academico.plantillaPeru(id);
        anotarExito(ip);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("empresaId", id);
        r.put("usuario", adminUsername);
        r.put("plan", plan);
        LocalDate fin = saas.suscripcion(id).finPrueba();
        r.put("pruebaHasta", fin);
        return r;
    }
}
