package com.premium.erp.facturacion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class ConstructorComprobante {
    private String tipo;
    private String serie;
    private long numero;
    private LocalDate fecha;
    private LocalTime hora;
    private DocumentoUbl.Emisor emisor;
    private DocumentoUbl.Cliente cliente;
    private List<DocumentoUbl.Item> items;
    private BigDecimal gravada;
    private BigDecimal exonerada;
    private BigDecimal inafecta;
    private BigDecimal igv;
    private BigDecimal total;
    private BigDecimal tasa;
    private String tipoAfectado;
    private String numeroAfectado;
    private String motivo;
    private String texto;

    public ConstructorComprobante(String tipo, String serie, long numero, LocalDate fecha, LocalTime hora) {
        this.tipo = tipo;
        this.serie = serie;
        this.numero = numero;
        this.fecha = fecha;
        this.hora = hora;
    }

    public ConstructorComprobante partes(DocumentoUbl.Emisor emisor, DocumentoUbl.Cliente cliente) {
        this.emisor = emisor;
        this.cliente = cliente;
        return this;
    }

    public ConstructorComprobante lineas(List<DocumentoUbl.Item> items) {
        this.items = items;
        return this;
    }

    public ConstructorComprobante importes(BigDecimal gravada, BigDecimal exonerada, BigDecimal inafecta, BigDecimal igv, BigDecimal total, BigDecimal tasa) {
        this.gravada = gravada;
        this.exonerada = exonerada;
        this.inafecta = inafecta;
        this.igv = igv;
        this.total = total;
        this.tasa = tasa;
        return this;
    }

    public ConstructorComprobante referencia(String tipoAfectado, String numeroAfectado, String motivo, String texto) {
        this.tipoAfectado = tipoAfectado;
        this.numeroAfectado = numeroAfectado;
        this.motivo = motivo;
        this.texto = texto;
        return this;
    }

    public DocumentoUbl construir() {
        if (tipo == null || serie == null || fecha == null || emisor == null || cliente == null
                || items == null || items.isEmpty() || total == null || total.signum() < 0) {
            throw new IllegalStateException("Comprobante incompleto");
        }
        return new DocumentoUbl(tipo, serie, numero, fecha, hora, emisor, cliente, List.copyOf(items),
                gravada, exonerada, inafecta, igv, total, tasa, tipoAfectado, numeroAfectado, motivo, texto);
    }
}
