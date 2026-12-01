package com.premium.erp.saas;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cada madrugada genera los cobros del dia y suspende lo vencido. Se desactiva con erp.saas.programador=false. */
@Component
public class SaasScheduler {
    private static final Logger log = LoggerFactory.getLogger(SaasScheduler.class);
    private final SaasService saas;
    private final boolean activo;

    public SaasScheduler(SaasService saas, @Value("${erp.saas.programador:true}") boolean activo) {
        this.saas = saas;
        this.activo = activo;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "America/Lima")
    public void diario() {
        if (!activo) return;
        try {
            log.info("Proceso SaaS diario: {}", saas.procesar(null));
        } catch (Exception e) {
            log.error("Fallo el proceso SaaS diario", e);
        }
    }
}
