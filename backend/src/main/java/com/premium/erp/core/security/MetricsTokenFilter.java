package com.premium.erp.core.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Permite a Prometheus leer /actuator/prometheus con la cabecera X-Metrics-Token. Sin token configurado, el endpoint queda cerrado. */
public class MetricsTokenFilter extends OncePerRequestFilter {
    private final byte[] token;

    public MetricsTokenFilter(String token) {
        this.token = token == null ? new byte[0] : token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (token.length >= 16 && "/actuator/prometheus".equals(req.getRequestURI())) {
            String h = req.getHeader("X-Metrics-Token");
            if (h != null && MessageDigest.isEqual(token, h.getBytes(StandardCharsets.UTF_8))) {
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken("prometheus", null, List.of(new SimpleGrantedAuthority("METRICS"))));
            }
        }
        chain.doFilter(req, res);
    }
}
