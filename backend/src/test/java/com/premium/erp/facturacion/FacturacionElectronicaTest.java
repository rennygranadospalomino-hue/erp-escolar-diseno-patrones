package com.premium.erp.facturacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

/** Pruebas del nucleo SUNAT sin red: UBL, firma XMLDSig, CDR, simulador y cifrado. */
class FacturacionElectronicaTest {

    private static DocumentoUbl boleta(String nombreCliente) {
        var em = new DocumentoUbl.Emisor("20123456789", "COLEGIO PRUEBA SAC", "COLEGIO PRUEBA", "150101", "LIMA", "LIMA", "LIMA", "AV. TEST 123", "0000");
        var cl = new DocumentoUbl.Cliente("1", "12345678", nombreCliente, null);
        var it = new DocumentoUbl.Item("C1", "Pension marzo", BigDecimal.ONE, "ZZ", new BigDecimal("300"), new BigDecimal("300"),
                new BigDecimal("300.00"), BigDecimal.ZERO, "20");
        return new DocumentoUbl("03", "B001", 7, LocalDate.of(2026, 3, 5), LocalTime.of(10, 0), em, cl, List.of(it), BigDecimal.ZERO,
                new BigDecimal("300.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("300.00"), new BigDecimal("18"), null, null, null, null);
    }

    private static byte[] zip(String xml) throws Exception {
        var bo = new ByteArrayOutputStream();
        try (var z = new ZipOutputStream(bo)) {
            z.putNextEntry(new ZipEntry("x.xml"));
            z.write(xml.getBytes("UTF-8"));
            z.closeEntry();
        }
        return bo.toByteArray();
    }

    @Test
    void montoEnLetras() {
        assertEquals("SON: CIENTO VEINTE CON 50/100 SOLES", NumeroLetras.monto(new BigDecimal("120.50")));
        assertEquals("SON: MIL UN CON 00/100 SOLES", NumeroLetras.monto(new BigDecimal("1001.00")));
    }

    @Test
    void cifradoIdaYVuelta() {
        var c = new CifradoService("clave-de-prueba-larga-123");
        String x = c.cifrar("secreto");
        assertFalse(x.contains("secreto"));
        assertEquals("secreto", c.descifrar(x));
    }

    @Test
    void ublEscapaTextoYUsaExoneracion() {
        String xml = UblBuilder.construir(boleta("PEREZ & HIJOS <X>"));
        assertTrue(xml.contains("<cbc:ID>B001-7</cbc:ID>"));
        assertTrue(xml.contains("PEREZ &amp; HIJOS &lt;X&gt;"));
        assertTrue(xml.contains("<cbc:ID>9997</cbc:ID>"));
    }

    @Test
    void firmaSeVerificaYDetectaAlteraciones() throws Exception {
        Path p12 = Files.createTempFile("fe", ".p12");
        Files.delete(p12);
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        Process pr = new ProcessBuilder(keytool, "-genkeypair", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048", "-dname", "CN=PRUEBA,O=TEST",
                "-validity", "365", "-storetype", "PKCS12", "-keystore", p12.toString(), "-storepass", "clave123", "-noprompt").redirectErrorStream(true).start();
        pr.getInputStream().readAllBytes();
        pr.waitFor();
        var cert = FirmaXml.cargar(Files.readAllBytes(p12), "clave123");
        var f = FirmaXml.firmar(UblBuilder.construir(boleta("PEDRO")), cert, "sha256");
        assertTrue(f.xml().contains("SignatureSP"));
        assertTrue(FirmaXml.verificar(f.xml()));
        assertFalse(FirmaXml.verificar(f.xml().replace("Pension marzo", "Pension abril")));
        Files.deleteIfExists(p12);
    }

    @Test
    void simuladorYCdr() throws Exception {
        var sim = new SunatSimulador();
        var acc = new SunatGateway.Acceso("BETA", "20123456789", "MODDATOS", "moddatos");
        String xml = UblBuilder.construir(boleta("PEDRO"));
        assertTrue(CdrParser.leer(sim.enviar(acc, "n", zip(xml)).cdrZip()).aceptado());
        assertTrue(CdrParser.leer(sim.enviar(acc, "n", zip(xml.replace("PEDRO", "SIMULAR RECHAZO"))).cdrZip()).rechazado());
        assertEquals(SunatGateway.Resultado.INCIERTO, sim.enviar(acc, "n", zip(xml.replace("PEDRO", "SIMULAR ERROR"))).resultado());
    }

    @Test
    void respuestaSoapConFalloYIlegible() {
        String fault = "<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><s:Fault><faultcode>soap-env:Client.1033</faultcode>"
                + "<faultstring>ya registrado</faultstring></s:Fault></s:Body></s:Envelope>";
        var r = SunatClient.interpretar(500, fault.getBytes(), "applicationResponse");
        assertEquals(SunatGateway.Resultado.FALLO, r.resultado());
        assertEquals("1033", r.codigo());
        assertEquals(SunatGateway.Resultado.INCIERTO, SunatClient.interpretar(502, "<html>x".getBytes(), "applicationResponse").resultado());
    }
}
