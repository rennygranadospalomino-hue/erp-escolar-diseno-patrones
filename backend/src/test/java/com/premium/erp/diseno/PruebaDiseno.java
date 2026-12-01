package com.premium.erp.diseno;

import com.premium.erp.alumnos.CatalogoDocumentoAlumno;
import com.premium.erp.dominio.Cuota;
import com.premium.erp.dominio.Seccion;
import com.premium.erp.facturacion.ConstructorComprobante;
import com.premium.erp.facturacion.DocumentoUbl;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public class PruebaDiseno {
    private static void comprobar(boolean condicion, String caso) {
        if (!condicion) throw new AssertionError(caso);
        System.out.println("OK " + caso);
    }

    public static void main(String[] args) {
        comprobar(Seccion.tieneVacante(20, 19), "ultima vacante disponible");
        comprobar(!Seccion.tieneVacante(20, 20), "seccion llena");
        Cuota cuota = new Cuota();
        cuota.setMonto(new BigDecimal("100.00"));
        cuota.setDescuento(new BigDecimal("10.00"));
        cuota.setMontoPagado(new BigDecimal("35.00"));
        comprobar(cuota.saldoPendiente().compareTo(new BigDecimal("55.00")) == 0, "saldo tras pago parcial");
        var catalogo = CatalogoDocumentoAlumno.INSTANCIA;
        comprobar(catalogo.admite("DNI") && !catalogo.admite("INVALIDO"), "catalogo de documentos");
        var builder = new ConstructorComprobante("03", "B001", 1, LocalDate.now(), LocalTime.NOON);
        try {
            builder.construir();
            throw new AssertionError("se acepto un comprobante incompleto");
        } catch (IllegalStateException esperada) {
            System.out.println("OK rechazo de comprobante incompleto");
        }
        var emisor = new DocumentoUbl.Emisor("20000000001","Colegio",null,null,null,null,null,null,null);
        var cliente = new DocumentoUbl.Cliente("1","00000000","Demo",null);
        var cero = BigDecimal.ZERO;
        var uno = BigDecimal.ONE;
        var item = new DocumentoUbl.Item("C1","Cuota",uno,"NIU",uno,uno,uno,cero,"20");
        var documento = builder.partes(emisor, cliente).lineas(List.of(item))
                .importes(cero, uno, cero, cero, uno, cero).construir();
        comprobar(documento.idCompleto().equals("B001-1") && documento.items().size() == 1, "construccion de boleta");
    }
}
