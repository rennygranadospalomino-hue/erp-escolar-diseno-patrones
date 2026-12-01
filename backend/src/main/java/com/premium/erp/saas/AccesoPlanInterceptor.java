package com.premium.erp.saas;

import com.premium.erp.core.security.AuthUser;
import com.premium.erp.core.security.Tenant;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/** Bloquea a los colegios suspendidos y los modulos que su plan no incluye. No afecta al superadministrador. */
public class AccesoPlanInterceptor implements HandlerInterceptor {
    private static final String PREFIJO = "/api/v1/";
    private final SaasService saas;

    public AccesoPlanInterceptor(SaasService saas) {
        this.saas = saas;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(req.getMethod())) return true;
        AuthUser u = Tenant.userOrNull();
        if (u == null || u.esSuperadmin()) return true;
        String uri = req.getRequestURI();
        if (!uri.startsWith(PREFIJO)) return true;
        saas.verificarAcceso(u.empresaId(), uri.substring(PREFIJO.length()));
        return true;
    }
}
