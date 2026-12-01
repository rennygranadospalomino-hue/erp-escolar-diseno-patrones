package com.premium.erp.reportes;

import com.premium.erp.saas.SaasService;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Ejecuta cada madrugada (04:00) los reportes programados que tocan ese dia. Se desactiva con erp.reportes.programador=false. */
@Component
public class ReportesScheduler {
    private static final Logger log = LoggerFactory.getLogger(ReportesScheduler.class);
    private final ReportesService service;
    private final boolean activo;

    public ReportesScheduler(ReportesService service, @Value("${erp.reportes.programador:true}") boolean activo) {
        this.service = service;
        this.activo = activo;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "America/Lima")
    public void diario() {
        if (!activo) return;
        try {
            log.info("Reportes programados ejecutados: {}", service.ejecutarPendientes(LocalDate.now(SaasService.ZONA)));
        } catch (Exception e) {
            log.error("Fallo la ejecucion de reportes programados", e);
        }
    }
}
