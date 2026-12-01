package com.premium.erp.dominio;

import java.time.LocalDate;

public class Matricula {
    private Long id;
    private Long anioEscolarId;
    private int anio;
    private Long alumnoId;
    private String alumnoCodigo;
    private String alumno;
    private Long seccionId;
    private String nivel;
    private String grado;
    private String seccion;
    private String sucursal;
    private LocalDate fecha;
    private String estado;
    private String observaciones;

    public Matricula() {}

    public Matricula(
            Long id,
            Long anioEscolarId,
            int anio,
            Long alumnoId,
            String alumnoCodigo,
            String alumno,
            Long seccionId,
            String nivel,
            String grado,
            String seccion,
            String sucursal,
            LocalDate fecha,
            String estado,
            String observaciones) {
        this.id = id;
        this.anioEscolarId = anioEscolarId;
        this.anio = anio;
        this.alumnoId = alumnoId;
        this.alumnoCodigo = alumnoCodigo;
        this.alumno = alumno;
        this.seccionId = seccionId;
        this.nivel = nivel;
        this.grado = grado;
        this.seccion = seccion;
        this.sucursal = sucursal;
        this.fecha = fecha;
        this.estado = estado;
        this.observaciones = observaciones;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public Long getAnioEscolarId() { return anioEscolarId; }
    public void setAnioEscolarId(Long anioEscolarId) { this.anioEscolarId = anioEscolarId; }
    public Long anioEscolarId() { return anioEscolarId; }

    public int getAnio() { return anio; }
    public void setAnio(int anio) { this.anio = anio; }
    public int anio() { return anio; }

    public Long getAlumnoId() { return alumnoId; }
    public void setAlumnoId(Long alumnoId) { this.alumnoId = alumnoId; }
    public Long alumnoId() { return alumnoId; }

    public String getAlumnoCodigo() { return alumnoCodigo; }
    public void setAlumnoCodigo(String alumnoCodigo) { this.alumnoCodigo = alumnoCodigo; }

    public String getAlumno() { return alumno; }
    public void setAlumno(String alumno) { this.alumno = alumno; }
    public String alumno() { return alumno; }

    public Long getSeccionId() { return seccionId; }
    public void setSeccionId(Long seccionId) { this.seccionId = seccionId; }
    public Long seccionId() { return seccionId; }

    public String getNivel() { return nivel; }
    public void setNivel(String nivel) { this.nivel = nivel; }
    public String nivel() { return nivel; }

    public String getGrado() { return grado; }
    public void setGrado(String grado) { this.grado = grado; }
    public String grado() { return grado; }

    public String getSeccion() { return seccion; }
    public void setSeccion(String seccion) { this.seccion = seccion; }
    public String seccion() { return seccion; }

    public String getSucursal() { return sucursal; }
    public void setSucursal(String sucursal) { this.sucursal = sucursal; }

    public LocalDate getFecha() { return fecha; }
    public void setFecha(LocalDate fecha) { this.fecha = fecha; }
    public LocalDate fecha() { return fecha; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String estado() { return estado; }

    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }
    public String observaciones() { return observaciones; }
}
