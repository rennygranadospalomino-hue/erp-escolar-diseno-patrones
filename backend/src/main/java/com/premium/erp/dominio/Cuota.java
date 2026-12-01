package com.premium.erp.dominio;

import java.math.BigDecimal;
import java.time.LocalDate;

public class Cuota {
    private Long id;
    private Long matriculaId;
    private Long alumnoId;
    private String alumno;
    private String alumnoCodigo;
    private String concepto;
    private int nro;
    private String descripcion;
    private LocalDate fechaVencimiento;
    private BigDecimal monto;
    private BigDecimal descuento;
    private BigDecimal montoPagado;
    private BigDecimal saldo;
    private String estado;
    private boolean vencida;

    public BigDecimal saldoPendiente() {
        return monto.subtract(descuento).subtract(montoPagado);
    }

    public Cuota() {}

    public Cuota(
            Long id,
            Long matriculaId,
            Long alumnoId,
            String alumno,
            String alumnoCodigo,
            String concepto,
            int nro,
            String descripcion,
            LocalDate fechaVencimiento,
            BigDecimal monto,
            BigDecimal descuento,
            BigDecimal montoPagado,
            BigDecimal saldo,
            String estado,
            boolean vencida) {
        this.id = id;
        this.matriculaId = matriculaId;
        this.alumnoId = alumnoId;
        this.alumno = alumno;
        this.alumnoCodigo = alumnoCodigo;
        this.concepto = concepto;
        this.nro = nro;
        this.descripcion = descripcion;
        this.fechaVencimiento = fechaVencimiento;
        this.monto = monto;
        this.descuento = descuento;
        this.montoPagado = montoPagado;
        this.saldo = saldo;
        this.estado = estado;
        this.vencida = vencida;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public Long getMatriculaId() { return matriculaId; }
    public void setMatriculaId(Long matriculaId) { this.matriculaId = matriculaId; }
    public Long matriculaId() { return matriculaId; }

    public Long getAlumnoId() { return alumnoId; }
    public void setAlumnoId(Long alumnoId) { this.alumnoId = alumnoId; }
    public Long alumnoId() { return alumnoId; }

    public String getAlumno() { return alumno; }
    public void setAlumno(String alumno) { this.alumno = alumno; }
    public String alumno() { return alumno; }

    public String getAlumnoCodigo() { return alumnoCodigo; }
    public void setAlumnoCodigo(String alumnoCodigo) { this.alumnoCodigo = alumnoCodigo; }

    public String getConcepto() { return concepto; }
    public void setConcepto(String concepto) { this.concepto = concepto; }

    public int getNro() { return nro; }
    public void setNro(int nro) { this.nro = nro; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public String descripcion() { return descripcion; }

    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }
    public LocalDate fechaVencimiento() { return fechaVencimiento; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }
    public BigDecimal monto() { return monto; }

    public BigDecimal getDescuento() { return descuento; }
    public void setDescuento(BigDecimal descuento) { this.descuento = descuento; }
    public BigDecimal descuento() { return descuento; }

    public BigDecimal getMontoPagado() { return montoPagado; }
    public void setMontoPagado(BigDecimal montoPagado) { this.montoPagado = montoPagado; }
    public BigDecimal montoPagado() { return montoPagado; }

    public BigDecimal getSaldo() { return saldo; }
    public void setSaldo(BigDecimal saldo) { this.saldo = saldo; }
    public BigDecimal saldo() { return saldo; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String estado() { return estado; }

    public boolean getVencida() { return vencida; }
    public void setVencida(boolean vencida) { this.vencida = vencida; }
    public boolean vencida() { return vencida; }
}
