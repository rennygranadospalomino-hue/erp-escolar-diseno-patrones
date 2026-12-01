package com.premium.erp.core.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.filter.OncePerRequestFilter;

/** Limita los intentos de ingreso por direccion IP (ventana de un minuto), ademas del bloqueo por cuenta. */
public class LoginRateLimitFilter extends OncePerRequestFilter {
    private final int max;
    private final Map<String, Deque<Long>> intentos = new ConcurrentHashMap<>();

    public LoginRateLimitFilter(int maxPorMinuto) {
        this.max = maxPorMinuto;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (max > 0 && "POST".equals(req.getMethod()) && "/api/v1/auth/login".equals(req.getRequestURI())) {
            long ahora = System.currentTimeMillis();
            if (intentos.size() > 20000) intentos.clear();
            Deque<Long> d = intentos.computeIfAbsent(req.getRemoteAddr(), k -> new ArrayDeque<>());
            boolean excedido;
            synchronized (d) {
                while (!d.isEmpty() && d.peekFirst() < ahora - 60_000L) d.pollFirst();
                excedido = d.size() >= max;
                if (!excedido) d.addLast(ahora);
            }
            if (excedido) {
                res.setStatus(429);
                res.setHeader("Retry-After", "60");
                res.setContentType("application/json;charset=UTF-8");
                res.getWriter().write("{\"status\":429,\"mensaje\":\"Demasiados intentos de ingreso. Espere un minuto.\"}");
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
