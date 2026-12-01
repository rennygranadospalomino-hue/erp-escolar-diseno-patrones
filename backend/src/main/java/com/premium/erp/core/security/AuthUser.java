package com.premium.erp.core.security;

import java.util.Set;

/** Usuario autenticado (principal). empresaId == null => superadministrador de la plataforma. */
public record AuthUser(long id, Long empresaId, String username, Set<String> roles) {
    public boolean esSuperadmin() {
        return empresaId == null;
    }
}
