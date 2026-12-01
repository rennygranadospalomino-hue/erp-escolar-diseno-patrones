package com.premium.erp.shared;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class PingController {
    @GetMapping("/ping")
    public Map<String, String> ping() {
        return Map.of("app", "premium_erp_colegio", "status", "ok");
    }
}
