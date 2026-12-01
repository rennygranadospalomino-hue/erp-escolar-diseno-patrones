package com.premium.erp.facturacion;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

/** Cliente SOAP 1.1 (WS-Security UsernameToken) del billService de SUNAT. Endpoints configurables. */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "erp.facturacion.simulado", havingValue = "false", matchIfMissing = true)
public class SunatClient implements SunatGateway {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String urlBeta, urlProd, urlConsulta;

    public SunatClient(@Value("${erp.facturacion.url-beta}") String urlBeta,
                       @Value("${erp.facturacion.url-produccion}") String urlProd,
                       @Value("${erp.facturacion.url-consulta}") String urlConsulta) {
        this.urlBeta = urlBeta;
        this.urlProd = urlProd;
        this.urlConsulta = urlConsulta;
    }

    @Override
    public Respuesta enviar(Acceso a, String nombreZip, byte[] zip) {
        String cuerpo = "<ser:sendBill><fileName>" + UblBuilder.esc(nombreZip + ".zip") + "</fileName><contentFile>"
                + Base64.getEncoder().encodeToString(zip) + "</contentFile></ser:sendBill>";
        String url = "PRODUCCION".equals(a.ambiente()) ? urlProd : urlBeta;
        return llamar(url, "urn:sendBill", a, cuerpo, "applicationResponse");
    }

    @Override
    public Respuesta consultarCdr(Acceso a, String tipo, String serie, long numero) {
        if (!"PRODUCCION".equals(a.ambiente())) {
            return Respuesta.fallo("0000", "SUNAT no ofrece consulta de CDR en el ambiente beta");
        }
        String cuerpo = "<ser:getStatusCdr><rucComprobante>" + UblBuilder.esc(a.ruc()) + "</rucComprobante><tipoComprobante>" + tipo
                + "</tipoComprobante><serieComprobante>" + UblBuilder.esc(serie) + "</serieComprobante><numeroComprobante>" + numero
                + "</numeroComprobante></ser:getStatusCdr>";
        return llamar(urlConsulta, "urn:getStatusCdr", a, cuerpo, "content");
    }

    private Respuesta llamar(String url, String accion, Acceso a, String cuerpo, String nodoCdr) {
        String sobre = "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:ser=\"http://service.sunat.gob.pe\" "
                + "xmlns:wsse=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd\">"
                + "<soapenv:Header><wsse:Security><wsse:UsernameToken><wsse:Username>" + UblBuilder.esc(a.usuarioWs()) + "</wsse:Username>"
                + "<wsse:Password>" + UblBuilder.esc(a.claveSol()) + "</wsse:Password></wsse:UsernameToken></wsse:Security></soapenv:Header>"
                + "<soapenv:Body>" + cuerpo + "</soapenv:Body></soapenv:Envelope>";
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "text/xml; charset=utf-8").header("SOAPAction", accion)
                    .POST(HttpRequest.BodyPublishers.ofString(sobre, StandardCharsets.UTF_8)).build();
            HttpResponse<byte[]> r = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
            return interpretar(r.statusCode(), r.body(), nodoCdr);
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return Respuesta.incierto("Sin respuesta de SUNAT: " + e.getClass().getSimpleName());
        } catch (RuntimeException e) {
            return Respuesta.incierto("Error preparando la llamada a SUNAT: " + e.getMessage());
        }
    }

    /** Visible para pruebas. */
    static Respuesta interpretar(int http, byte[] body, String nodoCdr) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(body));
            XPath xp = XPathFactory.newInstance().newXPath();
            String fault = xp.evaluate("//*[local-name()='Fault']/*[local-name()='faultcode']", doc).trim();
            if (!fault.isEmpty()) {
                String cod = fault.replaceAll("(?s).*?(\\d{3,4}).*", "$1");
                if (!cod.matches("\\d{3,4}")) cod = "0000";
                String msg = xp.evaluate("//*[local-name()='Fault']/*[local-name()='faultstring']", doc).trim();
                return Respuesta.fallo(cod, msg);
            }
            String b64 = xp.evaluate("//*[local-name()='" + nodoCdr + "']", doc).trim();
            if (!b64.isEmpty()) return Respuesta.cdr(Base64.getMimeDecoder().decode(b64));
            if ("content".equals(nodoCdr)) {
                String st = xp.evaluate("//*[local-name()='statusCode']", doc).trim();
                String sm = xp.evaluate("//*[local-name()='statusMessage']", doc).trim();
                return Respuesta.fallo(st.isEmpty() ? "0000" : st, sm.isEmpty() ? "SUNAT no devolvio el CDR" : sm);
            }
            return Respuesta.incierto("Respuesta de SUNAT sin CDR (HTTP " + http + ")");
        } catch (Exception e) {
            return Respuesta.incierto("Respuesta ilegible de SUNAT (HTTP " + http + ")");
        }
    }
}
