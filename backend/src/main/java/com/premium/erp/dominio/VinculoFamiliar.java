package com.premium.erp.dominio;

public class VinculoFamiliar {
    private Long apoderadoId;
    private String tipoDoc;
    private String nroDoc;
    private String nombres;
    private String apellidoPaterno;
    private String apellidoMaterno;
    private String telefono;
    private String email;
    private String parentesco;
    private boolean esPrincipal;
    private boolean esResponsablePago;

    public VinculoFamiliar() {}

    public VinculoFamiliar(
            Long apoderadoId,
            String tipoDoc,
            String nroDoc,
            String nombres,
            String apellidoPaterno,
            String apellidoMaterno,
            String telefono,
            String email,
            String parentesco,
            boolean esPrincipal,
            boolean esResponsablePago) {
        this.apoderadoId = apoderadoId;
        this.tipoDoc = tipoDoc;
        this.nroDoc = nroDoc;
        this.nombres = nombres;
        this.apellidoPaterno = apellidoPaterno;
        this.apellidoMaterno = apellidoMaterno;
        this.telefono = telefono;
        this.email = email;
        this.parentesco = parentesco;
        this.esPrincipal = esPrincipal;
        this.esResponsablePago = esResponsablePago;
    }

    public Long getApoderadoId() { return apoderadoId; }
    public void setApoderadoId(Long apoderadoId) { this.apoderadoId = apoderadoId; }
    public Long apoderadoId() { return apoderadoId; }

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

    public String getParentesco() { return parentesco; }
    public void setParentesco(String parentesco) { this.parentesco = parentesco; }
    public String parentesco() { return parentesco; }

    public boolean getEsPrincipal() { return esPrincipal; }
    public void setEsPrincipal(boolean esPrincipal) { this.esPrincipal = esPrincipal; }
    public boolean esPrincipal() { return esPrincipal; }

    public boolean getEsResponsablePago() { return esResponsablePago; }
    public void setEsResponsablePago(boolean esResponsablePago) { this.esResponsablePago = esResponsablePago; }
    public boolean esResponsablePago() { return esResponsablePago; }
}
