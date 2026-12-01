package com.premium.erp.core.security;

import com.premium.erp.shared.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Acceso al usuario actual y resolucion de la empresa (tenant) sobre la que se opera. */
public final class Tenant {
    private Tenant() {}

    public static AuthUser userOrNull() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthUser u) return u;
        return null;
    }

    public static AuthUser user() {
        AuthUser u = userOrNull();
        if (u == null) throw ApiException.unauthorized("No autenticado");
        return u;
    }

    /**
     * Usuario de una empresa: siempre su propia empresa (se ignora el parametro, no se puede salir de ella).
     * Superadmin: debe indicar la empresa con el parametro empresaId.
     */
    public static long empresaId(Long param) {
        AuthUser u = user();
        if (u.empresaId() != null) return u.empresaId();
        if (param == null) throw ApiException.badRequest("Indique el parametro empresaId");
        return param;
    }

    public static boolean tienePermiso(String codigo) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> codigo.equals(g.getAuthority()));
    }

    public static void exigirSuperadmin() {
        if (!user().esSuperadmin()) throw ApiException.forbidden("Solo el administrador de la plataforma");
    }
}
