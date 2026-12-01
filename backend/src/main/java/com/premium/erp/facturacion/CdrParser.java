package com.premium.erp.facturacion;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/** Lee el CDR (ZIP con R-nombre.xml, un ApplicationResponse) usando local-name() porque los prefijos varian. */
public final class CdrParser {
    private CdrParser() {}

    public record Cdr(String codigo, String descripcion, List<String> notas, String referencia) {
        public boolean aceptado() { return "0".equals(codigo); }
        public boolean rechazado() {
            try { return Integer.parseInt(codigo) >= 2000; } catch (NumberFormatException e) { return false; }
        }
    }

    public static Cdr leer(byte[] zip) {
        try {
            byte[] xml = null;
            try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
                ZipEntry e;
                while ((e = z.getNextEntry()) != null) {
                    if (!e.isDirectory() && e.getName().toLowerCase().endsWith(".xml")) {
                        ByteArrayOutputStream o = new ByteArrayOutputStream();
                        z.transferTo(o);
                        xml = o.toByteArray();
                        break;
                    }
                }
            }
            if (xml == null) throw new IllegalArgumentException("El CDR no contiene un XML");
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            XPath xp = XPathFactory.newInstance().newXPath();
            String base = "/*[local-name()='ApplicationResponse']";
            String resp = base + "//*[local-name()='DocumentResponse']/*[local-name()='Response']";
            String codigo = xp.evaluate(resp + "/*[local-name()='ResponseCode']", doc).trim();
            String desc = xp.evaluate(resp + "/*[local-name()='Description']", doc).trim();
            String ref = xp.evaluate(resp + "/*[local-name()='ReferenceID']", doc).trim();
            if (codigo.isEmpty()) throw new IllegalArgumentException("El CDR no trae ResponseCode");
            List<String> notas = new ArrayList<>();
            NodeList nl = (NodeList) xp.evaluate(base + "/*[local-name()='Note']", doc, javax.xml.xpath.XPathConstants.NODESET);
            for (int i = 0; i < nl.getLength(); i++) {
                String t = nl.item(i).getTextContent().trim();
                if (!t.isEmpty()) notas.add(t);
            }
            return new Cdr(codigo, desc, notas, ref);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("No se pudo leer el CDR: " + e.getMessage(), e);
        }
    }
}
