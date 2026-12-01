package com.premium.erp.alumnos;

import java.util.Set;

/** Catálogo único e inmutable de documentos admitidos para alumnos y apoderados. */
public enum CatalogoDocumentoAlumno {
    INSTANCIA;

    private final Set<String> tipos = Set.of("DNI", "CE", "PASAPORTE", "PTP", "OTRO");

    public boolean admite(String tipo) { return tipo != null && tipos.contains(tipo); }
    public Set<String> tipos() { return tipos; }
}
