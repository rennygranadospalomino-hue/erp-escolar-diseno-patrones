package com.premium.erp.dominio;

import java.math.BigDecimal;

public class DetallePago {
    private Long cuotaId;
    private String descripcion;
    private BigDecimal monto;

    public DetallePago() {}

    public DetallePago(
            Long cuotaId,
            String descripcion,
            BigDecimal monto) {
        this.cuotaId = cuotaId;
        this.descripcion = descripcion;
        this.monto = monto;
    }

    public Long getCuotaId() { return cuotaId; }
    public void setCuotaId(Long cuotaId) { this.cuotaId = cuotaId; }
    public Long cuotaId() { return cuotaId; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public String descripcion() { return descripcion; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }
    public BigDecimal monto() { return monto; }
}
