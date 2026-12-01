package com.premium.erp.dominio;

public class Grado {
    private Long id;
    private Long nivelId;
    private String nivel;
    private String nombre;
    private int orden;
    private boolean activo;

    public Grado() {}

    public Grado(
            Long id,
            Long nivelId,
            String nivel,
            String nombre,
            int orden,
            boolean activo) {
        this.id = id;
        this.nivelId = nivelId;
        this.nivel = nivel;
        this.nombre = nombre;
        this.orden = orden;
        this.activo = activo;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public Long getNivelId() { return nivelId; }
    public void setNivelId(Long nivelId) { this.nivelId = nivelId; }
    public Long nivelId() { return nivelId; }

    public String getNivel() { return nivel; }
    public void setNivel(String nivel) { this.nivel = nivel; }
    public String nivel() { return nivel; }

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
