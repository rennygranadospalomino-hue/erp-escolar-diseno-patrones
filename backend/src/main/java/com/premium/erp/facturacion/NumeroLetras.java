package com.premium.erp.facturacion;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Monto en letras para la leyenda 1000: "SON: CIENTO VEINTE CON 50/100 SOLES". */
public final class NumeroLetras {
    private static final String[] UNID = {"", "UN", "DOS", "TRES", "CUATRO", "CINCO", "SEIS", "SIETE", "OCHO", "NUEVE", "DIEZ", "ONCE", "DOCE", "TRECE",
        "CATORCE", "QUINCE", "DIECISEIS", "DIECISIETE", "DIECIOCHO", "DIECINUEVE", "VEINTE", "VEINTIUN", "VEINTIDOS", "VEINTITRES", "VEINTICUATRO",
        "VEINTICINCO", "VEINTISEIS", "VEINTISIETE", "VEINTIOCHO", "VEINTINUEVE"};
    private static final String[] DEC = {"", "", "", "TREINTA", "CUARENTA", "CINCUENTA", "SESENTA", "SETENTA", "OCHENTA", "NOVENTA"};
    private static final String[] CEN = {"", "CIENTO", "DOSCIENTOS", "TRESCIENTOS", "CUATROCIENTOS", "QUINIENTOS", "SEISCIENTOS", "SETECIENTOS", "OCHOCIENTOS", "NOVECIENTOS"};

    private NumeroLetras() {}

    public static String monto(BigDecimal total) {
        BigDecimal t = total.setScale(2, RoundingMode.HALF_UP);
        long entero = t.toBigInteger().longValue();
        int cent = t.remainder(BigDecimal.ONE).movePointRight(2).abs().intValue();
        String letras = entero == 0 ? "CERO" : convertir(entero);
        return "SON: " + letras + String.format(" CON %02d/100 SOLES", cent);
    }

    private static String convertir(long n) {
        if (n >= 1_000_000) {
            long mill = n / 1_000_000, resto = n % 1_000_000;
            String m = mill == 1 ? "UN MILLON" : convertir(mill) + " MILLONES";
            return resto == 0 ? m : m + " " + convertir(resto);
        }
        if (n >= 1000) {
            long mil = n / 1000, resto = n % 1000;
            String m = mil == 1 ? "MIL" : convertir(mil) + " MIL";
            return resto == 0 ? m : m + " " + convertir(resto);
        }
        if (n == 100) return "CIEN";
        if (n >= 100) {
            long r = n % 100;
            return CEN[(int) (n / 100)] + (r == 0 ? "" : " " + convertir(r));
        }
        if (n < 30) return UNID[(int) n];
        long u = n % 10;
        return DEC[(int) (n / 10)] + (u == 0 ? "" : " Y " + UNID[(int) u]);
    }
}
