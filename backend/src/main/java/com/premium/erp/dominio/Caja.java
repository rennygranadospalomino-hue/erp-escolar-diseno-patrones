package com.premium.erp.dominio;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class Caja {
    private Long id;
    private Long sucursalId;
    private String sucursal;
    private Long usuarioId;
    private String usuario;
    private LocalDateTime apertura;
    private BigDecimal montoInicial;
    private LocalDateTime cierre;
    private BigDecimal montoEsperado;
    private BigDecimal montoContado;
    private BigDecimal diferencia;
    private String estado;
    private BigDecimal cobradoEfectivo;
    private BigDecimal cobradoOtros;

    public Caja() {}

    public Caja(
            Long id,
            Long sucursalId,
            String sucursal,
            Long usuarioId,
            String usuario,
            LocalDateTime apertura,
            BigDecimal montoInicial,
            LocalDateTime cierre,
            BigDecimal montoEsperado,
            BigDecimal montoContado,
            BigDecimal diferencia,
            String estado,
            BigDecimal cobradoEfectivo,
            BigDecimal cobradoOtros) {
        this.id = id;
        this.sucursalId = sucursalId;
        this.sucursal = sucursal;
        this.usuarioId = usuarioId;
        this.usuario = usuario;
        this.apertura = apertura;
        this.montoInicial = montoInicial;
        this.cierre = cierre;
        this.montoEsperado = montoEsperado;
        this.montoContado = montoContado;
        this.diferencia = diferencia;
        this.estado = estado;
        this.cobradoEfectivo = cobradoEfectivo;
        this.cobradoOtros = cobradoOtros;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public Long getSucursalId() { return sucursalId; }
    public void setSucursalId(Long sucursalId) { this.sucursalId = sucursalId; }
    public Long sucursalId() { return sucursalId; }

    public String getSucursal() { return sucursal; }
    public void setSucursal(String sucursal) { this.sucursal = sucursal; }

    public Long getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Long usuarioId) { this.usuarioId = usuarioId; }
    public Long usuarioId() { return usuarioId; }

    public String getUsuario() { return usuario; }
    public void setUsuario(String usuario) { this.usuario = usuario; }

    public LocalDateTime getApertura() { return apertura; }
    public void setApertura(LocalDateTime apertura) { this.apertura = apertura; }

    public BigDecimal getMontoInicial() { return montoInicial; }
    public void setMontoInicial(BigDecimal montoInicial) { this.montoInicial = montoInicial; }
    public BigDecimal montoInicial() { return montoInicial; }

    public LocalDateTime getCierre() { return cierre; }
    public void setCierre(LocalDateTime cierre) { this.cierre = cierre; }

    public BigDecimal getMontoEsperado() { return montoEsperado; }
    public void setMontoEsperado(BigDecimal montoEsperado) { this.montoEsperado = montoEsperado; }
    public BigDecimal montoEsperado() { return montoEsperado; }

    public BigDecimal getMontoContado() { return montoContado; }
    public void setMontoContado(BigDecimal montoContado) { this.montoContado = montoContado; }
    public BigDecimal montoContado() { return montoContado; }

    public BigDecimal getDiferencia() { return diferencia; }
    public void setDiferencia(BigDecimal diferencia) { this.diferencia = diferencia; }
    public BigDecimal diferencia() { return diferencia; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String estado() { return estado; }

    public BigDecimal getCobradoEfectivo() { return cobradoEfectivo; }
    public void setCobradoEfectivo(BigDecimal cobradoEfectivo) { this.cobradoEfectivo = cobradoEfectivo; }

    public BigDecimal getCobradoOtros() { return cobradoOtros; }
    public void setCobradoOtros(BigDecimal cobradoOtros) { this.cobradoOtros = cobradoOtros; }
}
