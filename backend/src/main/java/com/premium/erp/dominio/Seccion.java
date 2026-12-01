package com.premium.erp.dominio;

public class Seccion {
    private Long id;
    private Long anioEscolarId;
    private int anio;
    private Long sucursalId;
    private String sucursal;
    private Long gradoId;
    private String grado;
    private String nivel;
    private String nombre;
    private int capacidad;
    private String turno;
    private boolean activo;

    public static boolean tieneVacante(int capacidad, int ocupadas) {
        return ocupadas < capacidad;
    }

    public Seccion() {}

    public Seccion(
            Long id,
            Long anioEscolarId,
            int anio,
            Long sucursalId,
            String sucursal,
            Long gradoId,
            String grado,
            String nivel,
            String nombre,
            int capacidad,
            String turno,
            boolean activo) {
        this.id = id;
        this.anioEscolarId = anioEscolarId;
        this.anio = anio;
        this.sucursalId = sucursalId;
        this.sucursal = sucursal;
        this.gradoId = gradoId;
        this.grado = grado;
        this.nivel = nivel;
        this.nombre = nombre;
        this.capacidad = capacidad;
        this.turno = turno;
        this.activo = activo;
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

    public Long getSucursalId() { return sucursalId; }
    public void setSucursalId(Long sucursalId) { this.sucursalId = sucursalId; }
    public Long sucursalId() { return sucursalId; }

    public String getSucursal() { return sucursal; }
    public void setSucursal(String sucursal) { this.sucursal = sucursal; }

    public Long getGradoId() { return gradoId; }
    public void setGradoId(Long gradoId) { this.gradoId = gradoId; }
    public Long gradoId() { return gradoId; }

    public String getGrado() { return grado; }
    public void setGrado(String grado) { this.grado = grado; }
    public String grado() { return grado; }

    public String getNivel() { return nivel; }
    public void setNivel(String nivel) { this.nivel = nivel; }
    public String nivel() { return nivel; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String nombre() { return nombre; }

    public int getCapacidad() { return capacidad; }
    public void setCapacidad(int capacidad) { this.capacidad = capacidad; }
    public int capacidad() { return capacidad; }

    public String getTurno() { return turno; }
    public void setTurno(String turno) { this.turno = turno; }
    public String turno() { return turno; }

    public boolean getActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public boolean activo() { return activo; }
}
