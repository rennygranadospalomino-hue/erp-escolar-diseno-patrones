package com.premium.erp.dominio;

public class NivelEducativo {
    private Long id;
    private String codigo;
    private String nombre;
    private int orden;
    private boolean activo;

    public NivelEducativo() {}

    public NivelEducativo(
            Long id,
            String codigo,
            String nombre,
            int orden,
            boolean activo) {
        this.id = id;
        this.codigo = codigo;
        this.nombre = nombre;
        this.orden = orden;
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

    public int getOrden() { return orden; }
    public void setOrden(int orden) { this.orden = orden; }
    public int orden() { return orden; }

    public boolean getActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public boolean activo() { return activo; }
}
