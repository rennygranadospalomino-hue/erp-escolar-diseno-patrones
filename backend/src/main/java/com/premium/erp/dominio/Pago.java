package com.premium.erp.dominio;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class Pago {
    private Long id;
    private String numero;
    private LocalDateTime fecha;
    private Long alumnoId;
    private String alumno;
    private String medio;
    private String referencia;
    private BigDecimal montoTotal;
    private String estado;
    private Long cajaId;
    private String motivoAnulacion;

    public Pago() {}

    public Pago(
            Long id,
            String numero,
            LocalDateTime fecha,
            Long alumnoId,
            String alumno,
            String medio,
            String referencia,
            BigDecimal montoTotal,
            String estado,
            Long cajaId,
            String motivoAnulacion) {
        this.id = id;
        this.numero = numero;
        this.fecha = fecha;
        this.alumnoId = alumnoId;
        this.alumno = alumno;
        this.medio = medio;
        this.referencia = referencia;
        this.montoTotal = montoTotal;
        this.estado = estado;
        this.cajaId = cajaId;
        this.motivoAnulacion = motivoAnulacion;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public String getNumero() { return numero; }
    public void setNumero(String numero) { this.numero = numero; }
    public String numero() { return numero; }

    public LocalDateTime getFecha() { return fecha; }
    public void setFecha(LocalDateTime fecha) { this.fecha = fecha; }
    public LocalDateTime fecha() { return fecha; }

    public Long getAlumnoId() { return alumnoId; }
    public void setAlumnoId(Long alumnoId) { this.alumnoId = alumnoId; }
    public Long alumnoId() { return alumnoId; }

    public String getAlumno() { return alumno; }
    public void setAlumno(String alumno) { this.alumno = alumno; }
    public String alumno() { return alumno; }

    public String getMedio() { return medio; }
    public void setMedio(String medio) { this.medio = medio; }
    public String medio() { return medio; }

    public String getReferencia() { return referencia; }
    public void setReferencia(String referencia) { this.referencia = referencia; }
    public String referencia() { return referencia; }

    public BigDecimal getMontoTotal() { return montoTotal; }
    public void setMontoTotal(BigDecimal montoTotal) { this.montoTotal = montoTotal; }
    public BigDecimal montoTotal() { return montoTotal; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String estado() { return estado; }

    public Long getCajaId() { return cajaId; }
    public void setCajaId(Long cajaId) { this.cajaId = cajaId; }
    public Long cajaId() { return cajaId; }

    public String getMotivoAnulacion() { return motivoAnulacion; }
    public void setMotivoAnulacion(String motivoAnulacion) { this.motivoAnulacion = motivoAnulacion; }
}
