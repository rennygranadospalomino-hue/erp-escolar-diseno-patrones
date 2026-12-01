package com.premium.erp.dominio;

import java.time.LocalDate;

public class AnioEscolar {
    private Long id;
    private int anio;
    private String nombre;
    private LocalDate fechaInicio;
    private LocalDate fechaFin;
    private String estado;

    public AnioEscolar() {}

    public AnioEscolar(
            Long id,
            int anio,
            String nombre,
            LocalDate fechaInicio,
            LocalDate fechaFin,
            String estado) {
        this.id = id;
        this.anio = anio;
        this.nombre = nombre;
        this.fechaInicio = fechaInicio;
        this.fechaFin = fechaFin;
        this.estado = estado;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public int getAnio() { return anio; }
    public void setAnio(int anio) { this.anio = anio; }
    public int anio() { return anio; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String nombre() { return nombre; }

    public LocalDate getFechaInicio() { return fechaInicio; }
    public void setFechaInicio(LocalDate fechaInicio) { this.fechaInicio = fechaInicio; }
    public LocalDate fechaInicio() { return fechaInicio; }

    public LocalDate getFechaFin() { return fechaFin; }
    public void setFechaFin(LocalDate fechaFin) { this.fechaFin = fechaFin; }
    public LocalDate fechaFin() { return fechaFin; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String estado() { return estado; }
}
