package com.premium.erp.facturacion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;

/** Construye el XML UBL 2.1 (sin firma) de factura, boleta y nota de credito, con el orden de nodos que exige SUNAT. */
public final class UblBuilder {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    private UblBuilder() {}

    public static String construir(DocumentoUbl d) {
        boolean nota = d.esNota();
        String raiz = nota ? "CreditNote" : "Invoice";
        String ns = nota ? "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2" : "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
        StringBuilder x = new StringBuilder(4096);
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n");
        x.append('<').append(raiz).append(" xmlns=\"").append(ns).append("\"")
         .append(" xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\"")
         .append(" xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\"")
         .append(" xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\"")
         .append(" xmlns:ext=\"urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2\">");
        x.append("<ext:UBLExtensions><ext:UBLExtension><ext:ExtensionContent/></ext:UBLExtension></ext:UBLExtensions>");
        x.append("<cbc:UBLVersionID>2.1</cbc:UBLVersionID><cbc:CustomizationID>2.0</cbc:CustomizationID>");
        x.append("<cbc:ID>").append(esc(d.idCompleto())).append("</cbc:ID>");
        x.append("<cbc:IssueDate>").append(d.fecha()).append("</cbc:IssueDate>");
        x.append("<cbc:IssueTime>").append(d.hora().format(HORA)).append("</cbc:IssueTime>");
        if (!nota) {
            x.append("<cbc:InvoiceTypeCode listAgencyName=\"PE:SUNAT\" listName=\"Tipo de Documento\" listURI=\"urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo01\" listID=\"0101\" name=\"Tipo de Operacion\">")
             .append(d.tipo()).append("</cbc:InvoiceTypeCode>");
        }
        x.append("<cbc:Note languageLocaleID=\"1000\">").append(esc(NumeroLetras.monto(d.total()))).append("</cbc:Note>");
        x.append("<cbc:DocumentCurrencyCode>PEN</cbc:DocumentCurrencyCode>");
        if (!nota) {
            x.append("<cbc:LineCountNumeric>").append(d.items().size()).append("</cbc:LineCountNumeric>");
        } else {
            x.append("<cac:DiscrepancyResponse><cbc:ReferenceID>").append(esc(d.afectadoNumero())).append("</cbc:ReferenceID>")
             .append("<cbc:ResponseCode>").append(esc(d.motivoNota())).append("</cbc:ResponseCode>")
             .append("<cbc:Description>").append(esc(d.motivoTexto())).append("</cbc:Description></cac:DiscrepancyResponse>");
            x.append("<cac:BillingReference><cac:InvoiceDocumentReference><cbc:ID>").append(esc(d.afectadoNumero())).append("</cbc:ID>")
             .append("<cbc:DocumentTypeCode>").append(esc(d.afectadoTipo())).append("</cbc:DocumentTypeCode></cac:InvoiceDocumentReference></cac:BillingReference>");
        }
        DocumentoUbl.Emisor e = d.emisor();
        x.append("<cac:Signature><cbc:ID>").append(esc(e.ruc())).append("</cbc:ID>")
         .append("<cac:SignatoryParty><cac:PartyIdentification><cbc:ID>").append(esc(e.ruc())).append("</cbc:ID></cac:PartyIdentification>")
         .append("<cac:PartyName><cbc:Name><![CDATA[").append(cdata(e.razonSocial())).append("]]></cbc:Name></cac:PartyName></cac:SignatoryParty>")
         .append("<cac:DigitalSignatureAttachment><cac:ExternalReference><cbc:URI>#SignatureSP</cbc:URI></cac:ExternalReference></cac:DigitalSignatureAttachment></cac:Signature>");
        // Emisor
        x.append("<cac:AccountingSupplierParty><cac:Party>")
         .append("<cac:PartyIdentification><cbc:ID schemeID=\"6\">").append(esc(e.ruc())).append("</cbc:ID></cac:PartyIdentification>");
        if (e.nombreComercial() != null && !e.nombreComercial().isBlank()) {
            x.append("<cac:PartyName><cbc:Name>").append(esc(e.nombreComercial())).append("</cbc:Name></cac:PartyName>");
        }
        x.append("<cac:PartyLegalEntity><cbc:RegistrationName>").append(esc(e.razonSocial())).append("</cbc:RegistrationName>")
         .append("<cac:RegistrationAddress><cbc:ID>").append(esc(e.ubigeo())).append("</cbc:ID>")
         .append("<cbc:AddressTypeCode>").append(esc(e.codEstablecimiento())).append("</cbc:AddressTypeCode>")
         .append("<cbc:CityName>").append(esc(e.provincia())).append("</cbc:CityName>")
         .append("<cbc:CountrySubentity>").append(esc(e.departamento())).append("</cbc:CountrySubentity>")
         .append("<cbc:District>").append(esc(e.distrito())).append("</cbc:District>")
         .append("<cac:AddressLine><cbc:Line>").append(esc(e.direccion())).append("</cbc:Line></cac:AddressLine>")
         .append("<cac:Country><cbc:IdentificationCode>PE</cbc:IdentificationCode></cac:Country></cac:RegistrationAddress>")
         .append("</cac:PartyLegalEntity></cac:Party></cac:AccountingSupplierParty>");
        // Cliente
        DocumentoUbl.Cliente c = d.cliente();
        x.append("<cac:AccountingCustomerParty><cac:Party>")
         .append("<cac:PartyIdentification><cbc:ID schemeID=\"").append(esc(c.tipoDoc())).append("\">").append(esc(c.nroDoc())).append("</cbc:ID></cac:PartyIdentification>")
         .append("<cac:PartyLegalEntity><cbc:RegistrationName>").append(esc(c.nombre())).append("</cbc:RegistrationName>");
        if (c.direccion() != null && !c.direccion().isBlank()) {
            x.append("<cac:RegistrationAddress><cac:AddressLine><cbc:Line>").append(esc(c.direccion())).append("</cbc:Line></cac:AddressLine></cac:RegistrationAddress>");
        }
        x.append("</cac:PartyLegalEntity></cac:Party></cac:AccountingCustomerParty>");
        if (!nota) {
            x.append("<cac:PaymentTerms><cbc:ID>FormaPago</cbc:ID><cbc:PaymentMeansID>Contado</cbc:PaymentMeansID></cac:PaymentTerms>");
        }
        // Totales de impuestos
        BigDecimal base0 = BigDecimal.ZERO;
        x.append("<cac:TaxTotal><cbc:TaxAmount currencyID=\"PEN\">").append(m(d.igv())).append("</cbc:TaxAmount>");
        if (d.opGravada().compareTo(base0) > 0) subtotal(x, d.opGravada(), d.igv(), "1000", "IGV", "VAT");
        if (d.opExonerada().compareTo(base0) > 0) subtotal(x, d.opExonerada(), BigDecimal.ZERO, "9997", "EXO", "VAT");
        if (d.opInafecta().compareTo(base0) > 0) subtotal(x, d.opInafecta(), BigDecimal.ZERO, "9998", "INA", "FRE");
        x.append("</cac:TaxTotal>");
        BigDecimal valorVenta = d.opGravada().add(d.opExonerada()).add(d.opInafecta());
        x.append(nota ? "<cac:LegalMonetaryTotal>" : "<cac:LegalMonetaryTotal>")
         .append("<cbc:LineExtensionAmount currencyID=\"PEN\">").append(m(valorVenta)).append("</cbc:LineExtensionAmount>")
         .append("<cbc:TaxInclusiveAmount currencyID=\"PEN\">").append(m(d.total())).append("</cbc:TaxInclusiveAmount>")
         .append("<cbc:PayableAmount currencyID=\"PEN\">").append(m(d.total())).append("</cbc:PayableAmount></cac:LegalMonetaryTotal>");
        // Lineas
        String lineTag = nota ? "CreditNoteLine" : "InvoiceLine";
        String qtyTag = nota ? "CreditedQuantity" : "InvoicedQuantity";
        int i = 1;
        for (DocumentoUbl.Item it : d.items()) {
            String codExo = it.afectacion();
            String trib = "10".equals(codExo) ? "1000" : "20".equals(codExo) ? "9997" : "9998";
            String tribNom = "10".equals(codExo) ? "IGV" : "20".equals(codExo) ? "EXO" : "INA";
            String tribTipo = "30".equals(codExo) ? "FRE" : "VAT";
            BigDecimal pct = "10".equals(codExo) ? d.tasaIgv() : BigDecimal.ZERO;
            x.append('<').append("cac:").append(lineTag).append("><cbc:ID>").append(i++).append("</cbc:ID>")
             .append("<cbc:").append(qtyTag).append(" unitCode=\"").append(esc(it.unidad())).append("\">").append(cant(it.cantidad())).append("</cbc:").append(qtyTag).append('>')
             .append("<cbc:LineExtensionAmount currencyID=\"PEN\">").append(m(it.valorVenta())).append("</cbc:LineExtensionAmount>")
             .append("<cac:PricingReference><cac:AlternativeConditionPrice><cbc:PriceAmount currencyID=\"PEN\">").append(p(it.precioUnitario())).append("</cbc:PriceAmount>")
             .append("<cbc:PriceTypeCode>01</cbc:PriceTypeCode></cac:AlternativeConditionPrice></cac:PricingReference>")
             .append("<cac:TaxTotal><cbc:TaxAmount currencyID=\"PEN\">").append(m(it.igv())).append("</cbc:TaxAmount><cac:TaxSubtotal>")
             .append("<cbc:TaxableAmount currencyID=\"PEN\">").append(m(it.valorVenta())).append("</cbc:TaxableAmount>")
             .append("<cbc:TaxAmount currencyID=\"PEN\">").append(m(it.igv())).append("</cbc:TaxAmount>")
             .append("<cac:TaxCategory><cbc:Percent>").append(m(pct)).append("</cbc:Percent>")
             .append("<cbc:TaxExemptionReasonCode>").append(esc(codExo)).append("</cbc:TaxExemptionReasonCode>")
             .append("<cac:TaxScheme><cbc:ID>").append(trib).append("</cbc:ID><cbc:Name>").append(tribNom).append("</cbc:Name><cbc:TaxTypeCode>").append(tribTipo)
             .append("</cbc:TaxTypeCode></cac:TaxScheme></cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal>")
             .append("<cac:Item><cbc:Description>").append(esc(it.descripcion())).append("</cbc:Description>")
             .append("<cac:SellersItemIdentification><cbc:ID>").append(esc(it.codigo())).append("</cbc:ID></cac:SellersItemIdentification></cac:Item>")
             .append("<cac:Price><cbc:PriceAmount currencyID=\"PEN\">").append(p(it.valorUnitario())).append("</cbc:PriceAmount></cac:Price>")
             .append("</cac:").append(lineTag).append('>');
        }
        x.append("</").append(raiz).append('>');
        return x.toString();
    }

    private static void subtotal(StringBuilder x, BigDecimal base, BigDecimal imp, String id, String nom, String tipo) {
        x.append("<cac:TaxSubtotal><cbc:TaxableAmount currencyID=\"PEN\">").append(m(base)).append("</cbc:TaxableAmount>")
         .append("<cbc:TaxAmount currencyID=\"PEN\">").append(m(imp)).append("</cbc:TaxAmount>")
         .append("<cac:TaxCategory><cac:TaxScheme><cbc:ID>").append(id).append("</cbc:ID><cbc:Name>").append(nom)
         .append("</cbc:Name><cbc:TaxTypeCode>").append(tipo).append("</cbc:TaxTypeCode></cac:TaxScheme></cac:TaxCategory></cac:TaxSubtotal>");
    }

    static String m(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP).toPlainString(); }

    /** Precios y valores unitarios: hasta 6 decimales, minimo 2. */
    static String p(BigDecimal v) {
        BigDecimal s = v.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        if (s.scale() < 2) s = s.setScale(2, RoundingMode.UNNECESSARY);
        return s.toPlainString();
    }

    static String cant(BigDecimal v) {
        BigDecimal s = v.stripTrailingZeros();
        if (s.scale() < 2) s = s.setScale(2, RoundingMode.UNNECESSARY);
        return s.toPlainString();
    }

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&apos;");
                default -> { if (ch >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') b.append(ch); }
            }
        }
        return b.toString();
    }

    private static String cdata(String s) { return s == null ? "" : s.replace("]]>", "]]]]><![CDATA[>"); }
}
