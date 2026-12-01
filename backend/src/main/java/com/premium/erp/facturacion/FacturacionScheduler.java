package com.premium.erp.facturacion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cada minuto reintenta envios con espera creciente y consulta los comprobantes con resultado incierto. */
@Component
public class FacturacionScheduler {
    private static final Logger log = LoggerFactory.getLogger(FacturacionScheduler.class);
    private final FacturacionService service;
    private final boolean activo;

    public FacturacionScheduler(FacturacionService service, @Value("${erp.facturacion.programador:true}") boolean activo) {
        this.service = service;
        this.activo = activo;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    public void procesar() {
        if (!activo) return;
        try {
            int n = service.procesarPendientes();
            if (n > 0) log.info("Facturacion electronica: {} comprobantes procesados", n);
        } catch (Exception e) {
            log.error("Fallo el proceso de reintentos de facturacion electronica", e);
        }
    }
}
