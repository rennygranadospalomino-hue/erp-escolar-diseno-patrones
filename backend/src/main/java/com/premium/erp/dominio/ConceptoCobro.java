package com.premium.erp.dominio;

import java.math.BigDecimal;

public class ConceptoCobro {
    private Long id;
    private String codigo;
    private String nombre;
    private String tipo;
    private BigDecimal montoDefecto;
    private boolean activo;

    public ConceptoCobro() {}

    public ConceptoCobro(
            Long id,
            String codigo,
            String nombre,
            String tipo,
            BigDecimal montoDefecto,
            boolean activo) {
        this.id = id;
        this.codigo = codigo;
        this.nombre = nombre;
        this.tipo = tipo;
        this.montoDefecto = montoDefecto;
        this.activo = activo;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }
    public String codigo() { return codigo; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String nombre() { return nombre; }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public String tipo() { return tipo; }

    public BigDecimal getMontoDefecto() { return montoDefecto; }
    public void setMontoDefecto(BigDecimal montoDefecto) { this.montoDefecto = montoDefecto; }
    public BigDecimal montoDefecto() { return montoDefecto; }

    public boolean getActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public boolean activo() { return activo; }
}
