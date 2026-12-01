# Facturacion electronica SUNAT (SEE - Del Contribuyente)

Emision **directa con SUNAT** (sin OSE/PSE) de boleta, factura y nota de credito a partir de un cobro. Menu **Finanzas > Facturacion SUNAT**.

> **Advertencia importante.** El XML UBL 2.1, la firma y el cliente SOAP se probaron con **SUNAT simulado** y con pruebas unitarias
> (firma verificable, CDR, SOAP fault). **Nunca se han probado contra el ambiente BETA real de SUNAT.** La primera prueba real puede
> exigir ajustes (orden de nodos, algoritmo de firma, catalogos). Haga la puesta en marcha en BETA y con su contador antes de produccion.
> SUNAT cambia manuales y menus: contraste con https://orientacion.sunat.gob.pe/guias-manuales-y-servicios-web

## Que hace
- **Boleta / factura** desde un cobro (manual en *Cobros sin comprobante*, o **automatica** al cobrar si se activa). Cliente por defecto de la boleta: apoderado responsable de pago; sin documento valido -> "CLIENTES VARIOS" (solo hasta el tope configurable, S/ 700). La factura exige RUC y razon social.
- **Anulacion**: comprobante aceptado -> **nota de credito motivo 01** (BC01/FC01) que referencia el original; el original pasa a ANULADO cuando SUNAT acepta la nota. Nunca aceptado -> CANCELADO. Un cobro con comprobante vigente **no se puede anular** hasta anular el comprobante.
- **Estados**: Por enviar, Enviando, Aceptado (solo con CDR), Aceptado con observacion, Rechazado, Error de envio, Por confirmar, Anulado, Cancelado.
- **Reintentos** cada minuto con espera 1, 5, 15, 60, 360 y 720 min (maximo 6). Un resultado incierto en PRODUCCION pasa a *Por confirmar* y se **consulta** el CDR (`getStatusCdr`), nunca se reenvia a ciegas. En BETA no existe consulta: queda *Error de envio* y se reenvia.
- **El cobro nunca depende de SUNAT**: la emision automatica ocurre despues del commit y en segundo plano; si falla, el comprobante queda pendiente y el cobro sigue valido.
- Descarga de **XML firmado** y **CDR**, e **impresion** (ticket 80 mm con QR, hash y monto en letras).

## Puesta en marcha para un colegio (orden)
1. Datos de la empresa: **RUC de 11 digitos**, razon social y direccion fiscal correctos (Configuracion del colegio / superadmin).
2. En SUNAT SOL: afiliar al colegio a **SEE - Del Contribuyente** y crear un **usuario SOL secundario** con perfil de emision/envio de comprobantes (no use la clave del representante legal).
3. Certificado digital de **persona juridica** (.pfx/.p12) de una entidad acreditada ante INDECOPI, y registrarlo en SOL.
4. En el sistema (*Facturacion SUNAT > Configuracion*): ambiente **BETA**, ubigeo (6 digitos INEI), departamento/provincia/distrito, codigo de establecimiento (0000 = domicilio fiscal), series (F001, B001, FC01, BC01) y tratamiento del IGV.
5. Cargar **usuario SOL, clave SOL y certificado con su contrasena** (se guardan cifrados con AES-256-GCM y nunca se devuelven).
6. **Probar configuracion** -> **Activar**. En BETA el usuario es el de SUNAT para pruebas (RUC + `MODDATOS`, clave `moddatos`) con el RUC de pruebas que SUNAT indique.
7. Emitir en BETA: boleta, factura, anulacion con NC, un error forzado y su reintento. Si SUNAT rechaza la firma, probar `FACTURACION_FIRMA=sha1`.
8. Pasar a **PRODUCCION** (se desactiva al cambiar de ambiente; exige prueba correcta), activar y emitir una boleta real de bajo monto.

## Tratamiento del IGV (confirmar con el contador)
Por defecto los servicios de ensenanza se emiten **EXONERADOS** (codigo 20, tributo 9997). Si su colegio factura **gravado** con IGV, cambie a GRAVADO y la tasa; los montos de cobranza se interpretan **con IGV incluido**. No hay ICBPER, descuentos globales, anticipos, detracciones ni exportacion.

## Variables de entorno
| Variable | Uso |
|---|---|
| `ERP_CRYPTO_KEY` | **Obligatoria** (minimo 16 caracteres). Cifra credenciales SUNAT. Si se pierde o cambia hay que volver a cargarlas. Incluirla en el respaldo seguro. |
| `FACTURACION_SIMULADO` | `true` = no se contacta a SUNAT (pruebas/demo). El servidor lo rechaza con ambiente PRODUCCION. |
| `FACTURACION_PROGRAMADOR` | `false` desactiva los reintentos automaticos (por defecto activo). |
| `FACTURACION_FIRMA` | `sha256` (defecto) o `sha1`. |
| `SUNAT_URL_BETA`, `SUNAT_URL_PRODUCCION`, `SUNAT_URL_CONSULTA` | Endpoints configurables (por si SUNAT los cambia). |

## Simulador (pruebas sin SUNAT)
Con `FACTURACION_SIMULADO=true` el comprobante se arma y firma (si hay certificado) y se "envia" a un SUNAT falso. Ganchos por el nombre del cliente: `SIMULAR RECHAZO` (CDR 2335), `SIMULAR OBSERVACION` (aceptado con nota 4000), `SIMULAR ERROR` (resultado incierto). Prueba automatica: `probar_fase11.ps1`.

## Fuera de esta entrega
Resumen diario de boletas (RC) y comunicacion de bajas (RA), notas de debito, notas de credito parciales, guias de remision (GRE), correo/WhatsApp del comprobante, ICBPER y detracciones. SUNAT admite hasta ~3 dias para facturas/notas: el panel muestra los comprobantes en riesgo (mas de 48 h sin aceptar).

## Seguridad
- Secretos cifrados en reposo; nunca en la API, auditoria ni logs.
- Permisos: `facturacion.read` (ver), `facturacion.emit` (emitir/anular), `facturacion.configure` (credenciales y ambiente, solo administrador).
- Cada colegio tiene su propia configuracion, series y credenciales; todo filtrado por `empresa_id`.
