package com.premium.erp.core.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final SecretKey key;
    private final long accessMinutes;

    public JwtService(@Value("${app.jwt.secret:}") String secret,
                      @Value("${app.jwt.access-minutes:30}") long accessMinutes) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            if (secret != null && !secret.isBlank()) {
                log.warn("JWT_SECRET tiene menos de 32 bytes: se ignora y se genera uno aleatorio.");
            } else {
                log.warn("JWT_SECRET no definido: se genera uno aleatorio (los tokens se invalidan al reiniciar).");
            }
            byte[] rnd = new byte[48];
            new SecureRandom().nextBytes(rnd);
            secret = Base64.getEncoder().encodeToString(rnd);
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessMinutes = accessMinutes;
    }

    public long expiresInSeconds() {
        return accessMinutes * 60;
    }

    public String crearAccessToken(long userId, Long empresaId, String username,
                                   Collection<String> roles, Collection<String> permisos) {
        Date ahora = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("eid", empresaId)
                .claim("usr", username)
                .claim("roles", List.copyOf(roles))
                .claim("perms", List.copyOf(permisos))
                .issuedAt(ahora)
                .expiration(new Date(ahora.getTime() + accessMinutes * 60_000L))
                .signWith(key)
                .compact();
    }

    /** Token de soporte: el superadministrador actua como un usuario del colegio. Dura poco y no se renueva. */
    public String crearAccessTokenSoporte(long userId, Long empresaId, String username, Collection<String> roles,
                                          Collection<String> permisos, long impersonadorId, long minutos) {
        Date ahora = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("eid", empresaId)
                .claim("usr", username)
                .claim("roles", List.copyOf(roles))
                .claim("perms", List.copyOf(permisos))
                .claim("imp", impersonadorId)
                .issuedAt(ahora)
                .expiration(new Date(ahora.getTime() + minutos * 60_000L))
                .signWith(key)
                .compact();
    }

    /** Devuelve el usuario y sus permisos, o null si el token no es valido o expiro. */
    public Parsed parsear(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            Object eid = c.get("eid");
            Long empresaId = eid == null ? null : ((Number) eid).longValue();
            Set<String> roles = new HashSet<>(lista(c.get("roles")));
            Set<String> perms = new HashSet<>(lista(c.get("perms")));
            AuthUser u = new AuthUser(Long.parseLong(c.getSubject()), empresaId, c.get("usr", String.class), roles);
            return new Parsed(u, perms);
        } catch (JwtException | IllegalArgumentException | ClassCastException e) {
            return null;
        }
    }

    private static List<String> lista(Object o) {
        if (o instanceof List<?> l) return l.stream().map(String::valueOf).toList();
        return List.of();
    }

    public record Parsed(AuthUser user, Set<String> permisos) {}
}
