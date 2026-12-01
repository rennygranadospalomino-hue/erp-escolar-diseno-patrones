package com.premium.erp.core.auth;

import java.security.SecureRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Crea el superadministrador de la plataforma la primera vez (si no existe ninguno). */
@Component
public class SuperAdminSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SuperAdminSeeder.class);
    private static final String ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final String username;
    private final String email;
    private final String password;

    public SuperAdminSeeder(JdbcClient jdbc, PasswordEncoder encoder,
                            @Value("${app.seed.admin-username:superadmin}") String username,
                            @Value("${app.seed.admin-email:superadmin@premium.local}") String email,
                            @Value("${app.seed.admin-password:}") String password) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.username = username;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer n = jdbc.sql("SELECT COUNT(*) FROM usuario WHERE empresa_id IS NULL").query(Integer.class).single();
        if (n != null && n > 0) return;

        String clave = password;
        boolean generada = clave == null || clave.length() < 8;
        if (generada) {
            SecureRandom r = new SecureRandom();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 14; i++) sb.append(ALFABETO.charAt(r.nextInt(ALFABETO.length())));
            clave = sb.toString();
        }
        jdbc.sql("INSERT INTO usuario (empresa_id, username, email, password_hash, nombres, apellidos) "
                        + "VALUES (NULL, :u, :e, :p, 'Super', 'Administrador')")
                .param("u", username).param("e", email).param("p", encoder.encode(clave)).update();
        jdbc.sql("INSERT INTO usuario_rol (usuario_id, rol_id) "
                        + "SELECT u.id, r.id FROM usuario u JOIN rol r ON r.codigo = 'SUPERADMIN' WHERE u.username = :u")
                .param("u", username).update();

        log.warn("==================================================================");
        log.warn(" SUPERADMINISTRADOR CREADO  usuario: {}", username);
        if (generada) {
            log.warn(" Clave generada (se muestra una sola vez): {}", clave);
        } else {
            log.warn(" Clave: la definida en SEED_ADMIN_PASSWORD");
        }
        log.warn("==================================================================");
    }
}
