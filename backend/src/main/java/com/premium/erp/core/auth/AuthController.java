package com.premium.erp.core.auth;

import com.premium.erp.core.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    public record RefreshRequest(@NotBlank String refreshToken) {}
    public record CambioPassword(@NotBlank String actual, @NotBlank @Size(min = 8, max = 72) String nueva) {}

    @PostMapping("/login")
    public AuthService.LoginResponse login(@Valid @RequestBody LoginRequest r) {
        return auth.login(r.username(), r.password());
    }

    @PostMapping("/refresh")
    public AuthService.LoginResponse refresh(@Valid @RequestBody RefreshRequest r) {
        return auth.refresh(r.refreshToken());
    }

    @PostMapping("/logout")
    public Map<String, String> logout(@RequestBody RefreshRequest r) {
        auth.logout(r.refreshToken());
        return Map.of("status", "ok");
    }

    @GetMapping("/me")
    public AuthService.UserInfo me() {
        return auth.me(Tenant.user().id());
    }

    @PostMapping("/cambiar-password")
    public Map<String, String> cambiarPassword(@Valid @RequestBody CambioPassword r) {
        auth.cambiarPassword(Tenant.user().id(), r.actual(), r.nueva());
        return Map.of("status", "ok");
    }
}
