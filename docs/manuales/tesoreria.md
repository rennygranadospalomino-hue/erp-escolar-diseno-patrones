# Manual de Tesorería

## 1. Conceptos y cuotas
Menú **Finanzas**:
1. **Conceptos**: matrícula, pensión, otros (nombre, monto, tipo).
2. **Generar cuotas**: elige año (o sección), concepto, cantidad de cuotas y primer vencimiento. Es **mensual** y **no duplica**: puedes repetirlo sin riesgo.
3. **Descuentos y becas**: se aplican por cuota (una beca total deja la cuota pagada). Una cuota sin pagos se puede **anular**.

## 2. Cobranza y caja
Menú **Caja y cobranza**:
- **Abrir caja** al iniciar el turno (una por usuario y sede).
- **Cobrar**: selecciona alumno y cuotas; admite pagos **parciales** o de **varias cuotas**; medios: efectivo, tarjeta, Yape, Plin, transferencia, depósito. Cada cobro genera un **recibo** `R001-00000001`.
- **Anular** un cobro: requiere motivo; no se puede si la caja de ese pago ya cerró.
- **Cerrar caja**: ingresa lo contado; el sistema muestra esperado, contado y **diferencia**.

## 3. Morosidad y mora
- **Finanzas → Morosidad**: alumnos con deuda vencida, monto, apoderado principal y teléfono para gestionar la cobranza.
- **Mora**: interés simple por día de atraso, con días de gracia, calculado a una fecha de corte.
- **Estado de cuenta** por alumno desde su ficha.

## 4. Compras, proveedores y bancos
- **Compras**: proveedores, comprobantes de compra y **cuentas por pagar** con sus vencimientos.
- **Bancos**: cuentas, movimientos y **conciliación** (marcar lo que ya aparece en el estado del banco).

## 5. Contabilidad
Menú **Contabilidad** (plan Pro/Enterprise): plan de cuentas, asientos automáticos desde cobros y compras, libro diario, mayor, balance y resultados.

## 6. Reportes
**Reportes** → *Deuda vencida* y *Cobranza por fechas* en Excel o PDF; se pueden programar.

## 7. Rutina sugerida
| Momento | Tarea |
|---|---|
| Inicio del día | Abrir caja |
| Durante el día | Cobros; recibos a las familias |
| Fin del día | Cerrar caja y cuadrar; revisar cobranza del día |
| Semanal | Lista de morosos y gestión de llamadas |
| Mensual | Cuentas por pagar, conciliación bancaria, reporte de cobranza |

## Nota importante
Los recibos del sistema son **internos**. La emisión de boletas/facturas electrónicas SUNAT todavía no está integrada: sigue usando tu facturador actual hasta que se active esa integración.
