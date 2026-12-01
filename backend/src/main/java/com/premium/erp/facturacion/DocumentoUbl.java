package com.premium.erp.facturacion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Datos tributarios ya calculados de un comprobante; entrada del constructor UBL. */
public record DocumentoUbl(
        String tipo,            // 01 factura, 03 boleta, 07 nota de credito
        String serie,
        long numero,
        LocalDate fecha,
        LocalTime hora,
        Emisor emisor,
        Cliente cliente,
        List<Item> items,
        BigDecimal opGravada,
        BigDecimal opExonerada,
        BigDecimal opInafecta,
        BigDecimal igv,
        BigDecimal total,
        BigDecimal tasaIgv,     // porcentaje, ej. 18.00
        String afectadoTipo,    // notas: 01 o 03
        String afectadoNumero,  // notas: "F001-12"
        String motivoNota,      // catalogo 09 (ej. 01)
        String motivoTexto) {

    public record Emisor(String ruc, String razonSocial, String nombreComercial, String ubigeo, String departamento,
                         String provincia, String distrito, String direccion, String codEstablecimiento) {}

    public record Cliente(String tipoDoc, String nroDoc, String nombre, String direccion) {}

    /** afectacion: 10 gravado, 20 exonerado, 30 inafecto. valorUnitario sin IGV; precioUnitario con IGV. */
    public record Item(String codigo, String descripcion, BigDecimal cantidad, String unidad, BigDecimal valorUnitario,
                       BigDecimal precioUnitario, BigDecimal valorVenta, BigDecimal igv, String afectacion) {}

    public String idCompleto() { return serie + "-" + numero; }

    public boolean esNota() { return "07".equals(tipo); }

    public String nombreArchivo() { return emisor.ruc() + "-" + tipo + "-" + serie + "-" + numero; }
}
