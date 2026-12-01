package com.premium.erp.reportes;

import java.util.List;

/** Resultado tabular de un reporte, independiente del formato de salida. columnasMonto: indices de columnas en soles (se totalizan). */
public record Tabla(String id, String titulo, String subtitulo, List<String> columnas, List<Object[]> filas,
                    List<Integer> columnasMonto, boolean truncado) {}
