package com.premium.erp.dominio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class Comprobante {
    private Long id;
    private Long pagoId;
    private String tipoCodigo;
    private String serie;
    private Long numero;
    private LocalDate fechaEmision;
    private String clienteTipoDoc;
    private String clienteNroDoc;
    private String clienteNombre;
    private BigDecimal total;
    private String estado;
    private String codigoSunat;
    private String mensajeSunat;
    private Integer intentos;
    private String ambiente;
    private Long afectadoId;
    private LocalDateTime aceptadoEn;
    private LocalDateTime creadoEn;

    public Comprobante() {}

    public Comprobante(
            Long id,
            Long pagoId,
            String tipoCodigo,
            String serie,
            Long numero,
            LocalDate fechaEmision,
            String clienteTipoDoc,
            String clienteNroDoc,
            String clienteNombre,
            BigDecimal total,
            String estado,
            String codigoSunat,
            String mensajeSunat,
            Integer intentos,
            String ambiente,
            Long afectadoId,
            LocalDateTime aceptadoEn,
            LocalDateTime creadoEn) {
        this.id = id;
        this.pagoId = pagoId;
        this.tipoCodigo = tipoCodigo;
        this.serie = serie;
        this.numero = numero;
        this.fechaEmision = fechaEmision;
        this.clienteTipoDoc = clienteTipoDoc;
        this.clienteNroDoc = clienteNroDoc;
        this.clienteNombre = clienteNombre;
        this.total = total;
        this.estado = estado;
        this.codigoSunat = codigoSunat;
        this.mensajeSunat = mensajeSunat;
        this.intentos = intentos;
        this.ambiente = ambiente;
        this.afectadoId = afectadoId;
        this.aceptadoEn = aceptadoEn;
        this.creadoEn = creadoEn;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public Long getPagoId() { return pagoId; }
    public void setPagoId(Long pagoId) { this.pagoId = pagoId; }
    public Long pagoId() { return pagoId; }

    public String getTipoCodigo() { return tipoCodigo; }
    public void setTipoCodigo(String tipoCodigo) { this.tipoCodigo = tipoCodigo; }
    public String tipoCodigo() { return tipoCodigo; }

    public String getSerie() { return serie; }
    public void setSerie(String serie) { this.serie = serie; }
    public String serie() { return serie; }

    public Long getNumero() { return numero; }
    public void setNumero(Long numero) { this.numero = numero; }
    public Long numero() { return numero; }

    public LocalDate getFechaEmision() { return fechaEmision; }
    public void setFechaEmision(LocalDate fechaEmision) { this.fechaEmision = fechaEmision; }
    public LocalDate fechaEmision() { return fechaEmision; }

    public String getClienteTipoDoc() { return clienteTipoDoc; }
    public void setClienteTipoDoc(String clienteTipoDoc) { this.clienteTipoDoc = clienteTipoDoc; }
    public String clienteTipoDoc() { return clienteTipoDoc; }

    public String getClienteNroDoc() { return clienteNroDoc; }
    public void setClienteNroDoc(String clienteNroDoc) { this.clienteNroDoc = clienteNroDoc; }
    public String clienteNroDoc() { return clienteNroDoc; }

    public String getClienteNombre() { return clienteNombre; }
    public void setClienteNombre(String clienteNombre) { this.clienteNombre = clienteNombre; }
    public String clienteNombre() { return clienteNombre; }

    public BigDecimal getTotal() { return total; }
    public void setTotal(BigDecimal total) { this.total = total; }
    public BigDecimal total() { return total; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String estado() { return estado; }

    public String getCodigoSunat() { return codigoSunat; }
    public void setCodigoSunat(String codigoSunat) { this.codigoSunat = codigoSunat; }

    public String getMensajeSunat() { return mensajeSunat; }
    public void setMensajeSunat(String mensajeSunat) { this.mensajeSunat = mensajeSunat; }

    public Integer getIntentos() { return intentos; }
    public void setIntentos(Integer intentos) { this.intentos = intentos; }

    public String getAmbiente() { return ambiente; }
    public void setAmbiente(String ambiente) { this.ambiente = ambiente; }
    public String ambiente() { return ambiente; }

    public Long getAfectadoId() { return afectadoId; }
    public void setAfectadoId(Long afectadoId) { this.afectadoId = afectadoId; }
    public Long afectadoId() { return afectadoId; }

    public LocalDateTime getAceptadoEn() { return aceptadoEn; }
    public void setAceptadoEn(LocalDateTime aceptadoEn) { this.aceptadoEn = aceptadoEn; }

    public LocalDateTime getCreadoEn() { return creadoEn; }
    public void setCreadoEn(LocalDateTime creadoEn) { this.creadoEn = creadoEn; }
    public LocalDateTime creadoEn() { return creadoEn; }
}
