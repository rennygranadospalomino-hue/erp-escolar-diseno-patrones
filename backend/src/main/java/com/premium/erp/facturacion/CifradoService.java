package com.premium.erp.facturacion;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Cifrado de secretos en reposo (clave SOL, certificado digital y su contrasena) con AES-256-GCM.
 * La clave sale de ERP_CRYPTO_KEY (cualquier texto largo); si no se define, se deriva de JWT_SECRET.
 * Si la clave cambia, lo cifrado deja de poder leerse y hay que volver a cargar las credenciales.
 */
@Service
public class CifradoService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec clave;
    private final boolean disponible;

    @Autowired
    public CifradoService(@Value("${erp.facturacion.clave-cifrado:}") String claveCifrado,
                          @Value("${app.jwt.secret:}") String jwtSecret) {
        String base = claveCifrado != null && !claveCifrado.isBlank() ? claveCifrado : jwtSecret;
        this.disponible = base != null && base.length() >= 16;
        this.clave = disponible ? derivar(base) : null;
    }

    /** Constructor para pruebas unitarias. */
    public CifradoService(String base) {
        this.disponible = true;
        this.clave = derivar(base);
    }

    private void exigir() {
        if (!disponible) {
            throw com.premium.erp.shared.ApiException.conflict("El servidor no tiene ERP_CRYPTO_KEY (minimo 16 caracteres): defina esa variable y reinicie para guardar credenciales SUNAT");
        }
    }

    private static SecretKeySpec derivar(String base) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("fe-v1|" + base).getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(h, "AES");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public String cifrar(String texto) {
        if (texto == null) return null;
        exigir();
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, clave, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(texto.getBytes(StandardCharsets.UTF_8));
            byte[] todo = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, todo, 0, iv.length);
            System.arraycopy(ct, 0, todo, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(todo);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo cifrar", e);
        }
    }

    public String descifrar(String cifrado) {
        if (cifrado == null) return null;
        exigir();
        try {
            byte[] todo = Base64.getDecoder().decode(cifrado);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, clave, new GCMParameterSpec(128, todo, 0, 12));
            return new String(c.doFinal(todo, 12, todo.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo descifrar: la clave de cifrado cambio o el dato esta danado", e);
        }
    }
}
