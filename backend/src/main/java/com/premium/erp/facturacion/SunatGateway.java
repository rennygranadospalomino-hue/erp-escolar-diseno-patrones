package com.premium.erp.facturacion;

/** Acceso a SUNAT (real o simulado). Nunca reintenta por si mismo. */
public interface SunatGateway {

    enum Resultado {
        /** SUNAT respondio con un CDR (aceptado, observado o rechazado: ver el CDR). */
        CDR,
        /** SOAP fault de SUNAT (codigos 0100-1999: excepcion o formato; 2000+: rechazo sin CDR). */
        FALLO,
        /** Timeout, corte de red o respuesta ilegible: no se sabe si SUNAT lo recibio. */
        INCIERTO
    }

    record Respuesta(Resultado resultado, byte[] cdrZip, String codigo, String mensaje) {
        public static Respuesta cdr(byte[] zip) { return new Respuesta(Resultado.CDR, zip, null, null); }
        public static Respuesta fallo(String codigo, String mensaje) { return new Respuesta(Resultado.FALLO, null, codigo, mensaje); }
        public static Respuesta incierto(String mensaje) { return new Respuesta(Resultado.INCIERTO, null, null, mensaje); }
    }

    record Acceso(String ambiente, String ruc, String usuarioSol, String claveSol) {
        public String usuarioWs() { return ruc + usuarioSol; }
    }

    Respuesta enviar(Acceso acceso, String nombreZip, byte[] zip);

    /** getStatusCdr: solo existe en produccion. */
    Respuesta consultarCdr(Acceso acceso, String tipo, String serie, long numero);
}
