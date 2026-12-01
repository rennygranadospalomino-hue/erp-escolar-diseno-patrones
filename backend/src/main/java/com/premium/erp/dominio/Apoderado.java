package com.premium.erp.dominio;

public class Apoderado {
    private Long id;
    private String tipoDoc;
    private String nroDoc;
    private String nombres;
    private String apellidoPaterno;
    private String apellidoMaterno;
    private String telefono;
    private String email;
    private String direccion;
    private String ocupacion;
    private boolean activo;

    public Apoderado() {}

    public Apoderado(
            Long id,
            String tipoDoc,
            String nroDoc,
            String nombres,
            String apellidoPaterno,
            String apellidoMaterno,
            String telefono,
            String email,
            String direccion,
            String ocupacion,
            boolean activo) {
        this.id = id;
        this.tipoDoc = tipoDoc;
        this.nroDoc = nroDoc;
        this.nombres = nombres;
        this.apellidoPaterno = apellidoPaterno;
        this.apellidoMaterno = apellidoMaterno;
        this.telefono = telefono;
        this.email = email;
        this.direccion = direccion;
        this.ocupacion = ocupacion;
        this.activo = activo;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long id() { return id; }

    public String getTipoDoc() { return tipoDoc; }
    public void setTipoDoc(String tipoDoc) { this.tipoDoc = tipoDoc; }
    public String tipoDoc() { return tipoDoc; }

    public String getNroDoc() { return nroDoc; }
    public void setNroDoc(String nroDoc) { this.nroDoc = nroDoc; }
    public String nroDoc() { return nroDoc; }

    public String getNombres() { return nombres; }
    public void setNombres(String nombres) { this.nombres = nombres; }
    public String nombres() { return nombres; }

    public String getApellidoPaterno() { return apellidoPaterno; }
    public void setApellidoPaterno(String apellidoPaterno) { this.apellidoPaterno = apellidoPaterno; }
    public String apellidoPaterno() { return apellidoPaterno; }

    public String getApellidoMaterno() { return apellidoMaterno; }
    public void setApellidoMaterno(String apellidoMaterno) { this.apellidoMaterno = apellidoMaterno; }
    public String apellidoMaterno() { return apellidoMaterno; }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }
    public String telefono() { return telefono; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String email() { return email; }

    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }
    public String direccion() { return direccion; }

    public String getOcupacion() { return ocupacion; }
    public void setOcupacion(String ocupacion) { this.ocupacion = ocupacion; }
    public String ocupacion() { return ocupacion; }

    public boolean getActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public boolean activo() { return activo; }
}
