package com.premium.erp.dominio;

public class Curso {
    private Long id;
    private String codigo;
    private String nombre;
    private boolean activo;

    public Curso() {}

    public Curso(
            Long id,
            String codigo,
            String nombre,
            boolean activo) {
        this.id = id;
        this.codigo = codigo;
        this.nombre = nombre;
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

    public boolean getActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public boolean activo() { return activo; }
}
