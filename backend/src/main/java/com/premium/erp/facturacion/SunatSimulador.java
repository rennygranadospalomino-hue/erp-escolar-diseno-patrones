package com.premium.erp.facturacion;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * SUNAT simulado para pruebas y demos: no sale a internet. Ganchos por el nombre del cliente:
 * "SIMULAR RECHAZO" (CDR 2335), "SIMULAR OBSERVACION" (CDR 0 con nota 4000), "SIMULAR ERROR" (resultado incierto).
 */
@org.springframework.stereotype.Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "erp.facturacion.simulado", havingValue = "true", matchIfMissing = false)
public class SunatSimulador implements SunatGateway {

    @Override
    public Respuesta enviar(Acceso a, String nombreZip, byte[] zip) {
        String xml = "";
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            if (z.getNextEntry() != null) xml = new String(z.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
        String up = xml.toUpperCase();
        if (up.contains("SIMULAR ERROR")) return Respuesta.incierto("Simulacion: timeout de SUNAT");
        String codigo = "0";
        String desc = "La Factura numero " + nombreZip + ", ha sido aceptada";
        String nota = null;
        if (up.contains("SIMULAR RECHAZO")) {
            codigo = "2335";
            desc = "El documento electronico ha sido rechazado (simulacion)";
        } else if (up.contains("SIMULAR OBSERVACION")) {
            nota = "4000 - El documento ya ha sido informado anteriormente (simulacion)";
        }
        return Respuesta.cdr(cdr(nombreZip, codigo, desc, nota));
    }

    @Override
    public Respuesta consultarCdr(Acceso a, String tipo, String serie, long numero) {
        String nombre = a.ruc() + "-" + tipo + "-" + serie + "-" + numero;
        return Respuesta.cdr(cdr(nombre, "0", "El comprobante " + nombre + " ha sido aceptado", null));
    }

    static byte[] cdr(String nombre, String codigo, String desc, String nota) {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><ar:ApplicationResponse xmlns:ar=\"urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2\" "
                + "xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\" xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">"
                + "<cbc:ID>SIM-" + System.currentTimeMillis() + "</cbc:ID>"
                + (nota == null ? "" : "<cbc:Note>" + UblBuilder.esc(nota) + "</cbc:Note>")
                + "<cac:DocumentResponse><cac:Response><cbc:ReferenceID>" + UblBuilder.esc(nombre) + "</cbc:ReferenceID><cbc:ResponseCode>" + codigo
                + "</cbc:ResponseCode><cbc:Description>" + UblBuilder.esc(desc) + "</cbc:Description></cac:Response></cac:DocumentResponse></ar:ApplicationResponse>";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (ZipOutputStream zo = new ZipOutputStream(bo)) {
                zo.putNextEntry(new ZipEntry("R-" + nombre + ".xml"));
                zo.write(xml.getBytes(StandardCharsets.UTF_8));
                zo.closeEntry();
            }
            return bo.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
