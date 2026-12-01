package com.premium.erp.facturacion;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.SignedInfo;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.crypto.dsig.keyinfo.KeyInfo;
import javax.xml.crypto.dsig.keyinfo.KeyInfoFactory;
import javax.xml.crypto.dsig.keyinfo.X509Data;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Firma XMLDSig (enveloped, C14N 1.0) dentro de ext:ExtensionContent, como exige SUNAT. */
public final class FirmaXml {
    private static final String NS_EXT = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";

    private FirmaXml() {}

    public record Certificado(PrivateKey clave, X509Certificate cert) {}

    public record Firmado(String xml, String digestValue) {}

    public record InfoCert(String asunto, String serie, java.time.LocalDate vence) {}

    public static Certificado cargar(byte[] pfx, String clave) {
        try {
            KeyStore ks = KeyStore.getInstance("PKCS12");
            ks.load(new ByteArrayInputStream(pfx), clave.toCharArray());
            Enumeration<String> al = ks.aliases();
            while (al.hasMoreElements()) {
                String a = al.nextElement();
                if (ks.isKeyEntry(a)) {
                    PrivateKey pk = (PrivateKey) ks.getKey(a, clave.toCharArray());
                    X509Certificate c = (X509Certificate) ks.getCertificate(a);
                    if (pk != null && c != null) return new Certificado(pk, c);
                }
            }
            throw new IllegalArgumentException("El archivo no contiene una clave privada con certificado");
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Certificado digital invalido o contrasena incorrecta");
        }
    }

    public static InfoCert info(Certificado c) {
        return new InfoCert(c.cert().getSubjectX500Principal().getName(), c.cert().getSerialNumber().toString(16),
                c.cert().getNotAfter().toInstant().atZone(ZoneOffset.UTC).toLocalDate());
    }

    public static Firmado firmar(String xml, Certificado cert, String algoritmo) {
        try {
            boolean sha1 = "sha1".equalsIgnoreCase(algoritmo);
            Document doc = parsear(xml);
            NodeList nl = doc.getElementsByTagNameNS(NS_EXT, "ExtensionContent");
            if (nl.getLength() == 0) throw new IllegalStateException("El XML no tiene ext:ExtensionContent");
            Node destino = nl.item(0);
            XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
            Reference ref = fac.newReference("",
                    fac.newDigestMethod(sha1 ? DigestMethod.SHA1 : DigestMethod.SHA256, null),
                    Collections.singletonList(fac.newTransform(Transform.ENVELOPED, (javax.xml.crypto.dsig.spec.TransformParameterSpec) null)),
                    null, null);
            SignedInfo si = fac.newSignedInfo(
                    fac.newCanonicalizationMethod(CanonicalizationMethod.INCLUSIVE, (C14NMethodParameterSpec) null),
                    fac.newSignatureMethod(sha1 ? SignatureMethod.RSA_SHA1 : "http://www.w3.org/2001/04/xmldsig-more#rsa-sha256", null),
                    Collections.singletonList(ref));
            KeyInfoFactory kif = fac.getKeyInfoFactory();
            X509Data xd = kif.newX509Data(List.of(cert.cert()));
            KeyInfo ki = kif.newKeyInfo(Collections.singletonList(xd));
            DOMSignContext ctx = new DOMSignContext(cert.clave(), destino);
            ctx.setDefaultNamespacePrefix("ds");
            XMLSignature sig = fac.newXMLSignature(si, ki, null, "SignatureSP", null);
            sig.sign(ctx);
            String digest = null;
            NodeList dv = doc.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "DigestValue");
            if (dv.getLength() > 0) digest = dv.item(0).getTextContent();
            return new Firmado(serializar(doc), digest);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo firmar el XML: " + e.getMessage(), e);
        }
    }

    /** Verificador local (pruebas y diagnostico). */
    public static boolean verificar(String xmlFirmado) {
        try {
            Document doc = parsear(xmlFirmado);
            NodeList nl = doc.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature");
            if (nl.getLength() == 0) return false;
            DOMValidateContext vc = new DOMValidateContext(new javax.xml.crypto.KeySelector() {
                @Override
                public javax.xml.crypto.KeySelectorResult select(KeyInfo keyInfo, Purpose purpose, javax.xml.crypto.AlgorithmMethod method, javax.xml.crypto.XMLCryptoContext context) {
                    for (Object o : keyInfo.getContent()) {
                        if (o instanceof X509Data x) {
                            for (Object c : x.getContent()) {
                                if (c instanceof X509Certificate xc) {
                                    java.security.PublicKey pk = xc.getPublicKey();
                                    return () -> pk;
                                }
                            }
                        }
                    }
                    throw new IllegalStateException("sin certificado");
                }
            }, nl.item(0));
            vc.setProperty("org.jcp.xml.dsig.secureValidation", Boolean.FALSE); // permite RSA-SHA1 (solo verificacion local)
            XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
            return fac.unmarshalXMLSignature(vc).validate(vc);
        } catch (Exception e) {
            return false;
        }
    }

    private static Document parsear(String xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static String serializar(Document doc) throws Exception {
        Transformer t = TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        StringWriter w = new StringWriter();
        t.transform(new DOMSource(doc), new StreamResult(w));
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n" + w;
    }
}
