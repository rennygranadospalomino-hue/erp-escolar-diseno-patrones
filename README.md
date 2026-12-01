# ERP Escolar SaaS — premium_erp_colegio
Stack: Java 25 · Spring Boot 3.5 · MySQL 8 (Laragon).
Plan: Plan_de_Trabajo_ERP_Escolar_SaaS.md

## Inicio rápido
1. Laragon: iniciar MySQL.
2. `crear_bd.bat` (crea la base `premium_erp_colegio`; con contraseña: `crear_bd.bat TU_PASSWORD`).
3. `iniciar_api.bat` (requiere JDK 25 y Maven). Flyway crea las tablas al arrancar.
4. Probar: http://localhost:5090/api/v1/ping y http://localhost:5090/actuator/health

Si root tiene contraseña: `set MYSQL_PASSWORD=tu_clave` antes de `iniciar_api.bat`.

## Estructura
- `database\` — creación de la base (las tablas van por Flyway).
- `backend\` — API Spring Boot (`com.premium.erp.*`, un paquete por módulo).
- `backend\src\main\resources\db\migration\` — migraciones `V1__nucleo.sql`, `V2__...`.

## Fase 1 (hecha y probada): seguridad y nucleo
- Login JWT (`POST /api/v1/auth/login`), refresh con rotacion, logout, `GET /auth/me`, cambio de contrasena.
  Bloqueo de 15 min tras 5 intentos fallidos. Contrasenas con BCrypt.
- Primer arranque: crea el usuario `superadmin` y muestra su clave generada UNA vez en la consola
  (o se define con `SEED_ADMIN_PASSWORD`). Definir `JWT_SECRET` (32+ caracteres) fuera de desarrollo.
- Aislamiento por empresa: la empresa sale del token; un usuario nunca puede salir de la suya.
  El superadmin (sin empresa) indica `?empresaId=` en sucursales/usuarios.
- Endpoints: `/empresas` (superadmin: crea colegio + sede + administrador), `/empresas/mi-empresa`,
  `/sucursales`, `/usuarios`, `/roles`, `/permisos`, `/auditoria`.
- Acceso a datos con `JdbcClient` (SQL explicito con `empresa_id` en cada consulta).
- Roles personalizados por empresa (CRUD) quedan para una siguiente iteracion.

### Probar
1. Iniciar la API (`iniciar_api.bat`) y copiar la clave del superadmin que aparece en la consola.
2. En PowerShell: `powershell -ExecutionPolicy Bypass -File .\probar_fase1.ps1 -SuperPassword "LA_CLAVE"`
   Crea dos colegios de prueba y verifica el aislamiento entre ellos.

## Fase 2A (hecha y probada): academico base y alumnos
- Catalogos (`/api/v1/academico/...`): años escolares (uno activo por colegio), niveles, grados, secciones por
  año/sucursal, cursos. `POST /academico/plantilla-peru` crea Inicial, Primaria y Secundaria con sus grados.
- Alumnos (`/api/v1/alumnos`): alta, edicion, busqueda (`?q=`), estado (ACTIVO/RETIRADO/EGRESADO/INACTIVO),
  codigo automatico (AL000001). Apoderados (`/api/v1/apoderados`) y vinculos con parentesco, principal y
  responsable de pago.
- Permisos: `academico.read/manage`, `alumnos.read/manage` (Secretaria gestiona; Director y Docente solo leen).
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase2.ps1 -SuperPassword "TU_CLAVE"`
- Pendiente de la fase 2: matricula (con validacion de deuda y vacantes), docentes y horarios, asistencia, notas
  y libretas, importacion desde Excel.

## Fase 2B (hecha y probada): matricula, asistencia y notas
- Matricula (`/api/v1/matriculas`): control de vacantes por seccion (bloqueo de fila: seguro ante matriculas
  simultaneas), una matricula por alumno y año, cambio de estado (RETIRADO/TRASLADADO/reactivar), traslado
  de seccion y `GET /matriculas/vacantes?anioId=`. Pendiente: validar deuda (cuando exista Finanzas).
- Periodos de evaluacion y asignacion de cursos a secciones con su docente (`/api/v1/academico/periodos`,
  `/asignaciones`, `/asignaciones/mias`).
- Asistencia (`/api/v1/asistencia`): lista de la seccion por fecha, guardado masivo (estados ASISTIO, FALTA,
  TARDANZA, JUSTIFICADO) y resumen por rango.
- Notas (`/api/v1/notas`): escala 0-20 por curso y periodo, guardado masivo, periodo debe estar ABIERTO,
  y libreta con promedios por curso y general (`/notas/libreta/{matriculaId}`).
- Un usuario que solo es DOCENTE solo registra notas/asistencia de sus cursos/secciones asignados.
- Probar (reiniciar la API antes): `powershell -ExecutionPolicy Bypass -File .\probar_fase2b.ps1 -SuperPassword "TU_CLAVE"`
- Horarios, libreta en PDF e importacion desde Excel: ver Fase 2C.

## Interfaz web (primera version)

La API sirve tambien la interfaz web. Para verla:

1. `iniciar_api.bat` (deje la ventana abierta).
2. En otra ventana: `powershell -ExecutionPolicy Bypass -File .\crear_demo.ps1 -SuperPassword "TU_CLAVE"` (una sola vez; crea un colegio con datos de ejemplo).
3. Abra http://localhost:5090 e ingrese con `admin.demo` / `Demo12345` (tambien `secretaria.demo` y `tesoreria.demo`).

Pantallas: panel, alumnos (ficha y estado de cuenta), matricula, finanzas (morosidad, conceptos, generar cuotas), caja y cobranza (recibos), colegios (superadmin).

## Fase 3A (completa y probada): finanzas y cobranza
- Conceptos de cobro (`/api/v1/finanzas/conceptos`) y generacion masiva de cuotas por año o seccion
  (`POST /finanzas/cuotas/generar`, mensual, idempotente). Descuentos/becas por cuota (la beca total deja la cuota
  PAGADA) y anulacion de cuotas sin pagos.
- Estado de cuenta por alumno (`/finanzas/estado-cuenta/{alumnoId}`) y morosidad (`/finanzas/morosidad`) con
  apoderado principal y telefono.
- Cobranza (`/api/v1/cobranza/pagos`): pagos parciales o totales sobre varias cuotas, medios EFECTIVO, TARJETA, YAPE,
  PLIN, TRANSFERENCIA, DEPOSITO; recibo correlativo R001-00000001 por colegio; anulacion con motivo (no si la caja
  del pago ya cerro).
- Caja (`/cobranza/caja/...`): apertura por usuario y sucursal (una abierta por usuario), cobro en efectivo exige caja
  abierta, cierre con monto esperado vs contado y diferencia.
- Matricula: ahora valida deuda vencida; matricular con deuda requiere `ignorarDeuda=true` y permiso `finanzas.manage`.
- Permisos: `finanzas.read`, `finanzas.manage`, `caja.manage` (Tesoreria todo; Secretaria lee y cobra; Director lee).
- Probar (reiniciar la API antes): `powershell -ExecutionPolicy Bypass -File .\probar_fase3a.ps1 -SuperPassword "TU_CLAVE"`
- Mora, cuentas por pagar, proveedores y bancos: ver Fase 3B. Pendiente de finanzas: comprobantes electronicos SUNAT
  (boleta/factura) y pasarelas de pago online (ver Fase 3C para contabilidad).

## Estado
- Fase 0 (preparacion): completa.
- Fase 1 (seguridad y nucleo): completa y probada con probar_fase1.ps1.
- Fase 2A (academico base y alumnos): completa y probada con probar_fase2.ps1.
- Fase 2B (matricula, asistencia, notas): completa y probada con probar_fase2b.ps1.
- Fase 3A (finanzas y cobranza): completa y probada con probar_fase3a.ps1.
- Fase 2C (horarios, libreta PDF, importacion Excel): escrita, pendiente de validar con probar_fase2c.ps1.
- Fase 3B (mora, proveedores, cuentas por pagar, bancos): escrita, pendiente de validar con probar_fase3b.ps1.
- Fase 3C (contabilidad basica): escrita, pendiente de validar con probar_fase3c.ps1.
- Fase 5 (RR. HH.): escrita, pendiente de validar con probar_fase5.ps1.
- Fase 6 (comunicaciones y portales): validada con probar_fase6.ps1.
- Fase 7 (IA explicable): validada con probar_fase7.ps1.
- Fase 8 (SaaS: planes, suscripciones, registro, marca): validada con probar_fase8.ps1.
- Fase 9 (reportes, tableros, seguridad, respaldos, monitoreo, Docker/CI): validada con probar_fase9.ps1.
- Fase 10 (despliegue, migracion piloto, configuracion en pantalla, manuales, go-live): validada con probar_fase10.ps1.
- Fase 11 (facturacion electronica SUNAT directa): escrita; probar con `probar_fase11.ps1` (SUNAT simulado). Sin prueba contra SUNAT BETA real.


## Fase 4 - CRM y admision (en prueba)

Pantalla **Admision**: embudo en columnas (arrastrar para cambiar de etapa), ficha con seguimiento y tareas,
conversion del prospecto en alumno + apoderado + matricula, y reportes por canal y asesor.

1. Reinicie la API (`iniciar_api.bat`); Flyway aplica V7.
2. Pruebas: `powershell -ExecutionPolicy Bypass -File .\probar_fase4.ps1 -SuperPassword "MiClaveNueva123"`
3. Datos demo: `.\crear_demo_crm.ps1` (y `.\completar_demo_academico.ps1` para Asistencia y Notas).


## Fase 2C (escrita, por validar): horarios, libreta PDF e importacion Excel
- Reiniciar la API: Flyway aplica V8 y Maven descarga OpenPDF y Apache POI (la primera vez tarda).
- Horarios (`/api/v1/academico/horarios`): franja dia + hora por curso/seccion, sin choques de seccion ni de docente
  (409). `GET /horarios/mios` es el horario del docente. Pantalla **Horarios**.
- Libreta en PDF: `GET /api/v1/notas/libreta/{matriculaId}/pdf` (boton "Descargar PDF" en la libreta).
- Importacion de alumnos: `GET /alumnos/importar/plantilla` y `POST /alumnos/importar` (multipart `archivo`,
  `soloValidar=true` para revisar sin guardar). Maximo 2000 filas; los documentos existentes se omiten.
  Boton "Importar Excel" en Alumnos.
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase2c.ps1 -SuperPassword "TU_CLAVE"`

## Fase 3B (escrita, por validar): mora, compras y bancos
- Reiniciar la API (Flyway aplica V9).
- Mora (`/api/v1/finanzas/mora`): interes simple por dia de atraso con dias de gracia, calculo a una fecha de corte y
  generacion de cuotas del concepto MORA (una por cuota vencida, idempotente). Boton **Mora** en Finanzas.
- Compras (`/api/v1/compras`): proveedores, cuentas por pagar y pagos parciales o totales. Pantalla **Compras**.
- Bancos (`/api/v1/bancos`): cuentas, movimientos, saldo en libros vs saldo conciliado. Un pago a proveedor con
  cuenta bancaria genera el egreso solo. Pantalla **Bancos**.
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase3b.ps1 -SuperPassword "TU_CLAVE"`


## Fase 3C (escrita, por validar): contabilidad basica
- Reiniciar la API (Flyway aplica V10). Permisos `contabilidad.read/manage` (Admin; Tesoreria y Director solo leen).
- Plan de cuentas basico (`POST /contabilidad/cuentas/plantilla-pcge`), asientos manuales cuadrados y asientos automaticos
  de cobros, compras y pagos a proveedores (`POST /contabilidad/asientos/generar?desde=&hasta=`, idempotente).
- Libro diario, mayor, balance de comprobacion y resultados. Pantalla **Contabilidad**.
- Las cuentas automaticas (1011, 1041, 4212, 7041, 6399) son una simplificacion del PCGE: revisarlas con el contador.
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase3c.ps1 -SuperPassword "TU_CLAVE"`

## Fase 5 (escrita, por validar): recursos humanos
- Reiniciar la API (Flyway aplica V11). Permisos `rrhh.read/manage` (solo Admin de la empresa: hay sueldos).
- Empleados con cargo, sistema de pension y asignacion familiar; contratos (uno vigente por empleado); asistencia del
  personal; vacaciones, licencias y permisos con aprobacion (derecho simplificado de 30 dias por año).
- Planilla mensual (`POST /rrhh/planillas`): remuneracion + asignacion familiar - faltas = bruto; menos aporte
  pensionario = neto; EsSalud del empleador; boleta de pago. Se puede recalcular mientras esta en borrador.
- **No incluye** quinta categoria, gratificaciones, CTS ni horas extra: validar el calculo con el contador.
- Pantalla **Personal**. Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase5.ps1 -SuperPassword "TU_CLAVE"`


## Fase 6 (escrita, por validar): comunicaciones y portales
- Reiniciar la API (Flyway aplica V12). Roles nuevos `APODERADO` y `ALUMNO`; permisos `comunicaciones.read/manage` y `portal.read`.
- **Comunicados** con audiencia (todos, apoderados, alumnos, docentes, personal, nivel, grado o seccion), borrador/publicado/archivado y control de lectura.
- **Agenda** de eventos con la misma audiencia, **mensajeria interna** (los apoderados y alumnos solo pueden escribir al personal) y **cola de notificaciones**
  (correo / WhatsApp / SMS) con recordatorios automaticos de cuotas vencidas (idempotentes).
- **Portal de familias** (pantalla *Mi portal*): notas, asistencia, deudas, pagos y horario de los alumnos vinculados. Un apoderado nunca ve alumnos ajenos (404).
- Dar acceso: crear el usuario con rol APODERADO o ALUMNO (`POST /usuarios`) y vincularlo con `POST /portal/vincular` (`usuarioId` + `apoderadoId` o `alumnoId`).
- **PWA**: la app se puede instalar en el celular (manifest y service worker; las llamadas a /api nunca se guardan en cache).
- **Limitacion**: el envio real de correo / WhatsApp / SMS necesita un proveedor (SMTP, WhatsApp Business, SMS) con credenciales. Mientras tanto
  `erp.notificaciones.modo=SIMULADO` marca la cola como enviada sin contactar a nadie. Tampoco hay notificaciones push todavia.
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase6.ps1 -SuperPassword "TU_CLAVE"`


## Fase 7 (validada): IA explicable
- Reiniciar la API (Flyway aplica V13). Permisos `ia.read`, `ia.manage` (direccion y administracion) e `ia.asistente` (todos los roles).
- **No es aprendizaje automatico**: son modelos de puntaje transparentes (reglas y pesos visibles en `GET /ia/gobernanza` y en la pestaña *Como funciona*),
  porque aun no hay historial suficiente para entrenar y se trabaja con datos de menores. Cada puntaje lista los factores que lo explican.
- **Riesgo academico** (asistencia, notas, tendencia, deuda), **morosidad prevista** (deuda vencida, historial de pagos tardios, cuotas por vencer) y
  **scoring de admision** (probabilidad de matricula por etapa, contactos y canal). Pantalla **Analitica IA**.
- **Alertas con revision humana**: `POST /ia/alertas/generar` crea alertas pendientes; una persona las marca REVISADA o DESCARTADA y no se repiten por 30 dias.
  El sistema nunca ejecuta acciones sobre los alumnos.
- **Resumen automatico**: borrador de informe de seguimiento por alumno a partir de plantillas, marcado para revision del tutor.
- **Asistente virtual** (pantalla *Asistente*): responde por palabras clave con datos que el usuario ya puede ver (las familias, solo sus hijos vinculados). No guarda el texto de las preguntas.
  **Limitacion**: todavia no usa un modelo de lenguaje; conectarlo requiere elegir un proveedor y su clave.
- Los pesos son una primera propuesta: validarlos con el equipo pedagogico y la direccion.
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase7.ps1 -SuperPassword "TU_CLAVE"`


## Fase 8 (escrita, por validar): SaaS
- Reiniciar la API (Flyway aplica V14). Permisos `saas.manage` (superadmin) y `suscripcion.read` (administrador y direccion del colegio).
- **Planes** Basico, Pro y Enterprise (tabla `plan`): limites de alumnos activos, sedes y usuarios del personal (las cuentas de familias no cuentan) y funciones por plan
  (ACADEMICO, FINANZAS, ADMISION, CONTABILIDAD, RRHH, COMUNICACIONES, IA, MARCA_BLANCA, SUBDOMINIO). **Los precios son de ejemplo**: editarlos en *Plataforma > Planes*.
- **Cumplimiento**: un filtro revisa cada peticion de un colegio. Modulo fuera del plan o servicio suspendido responde **402**; solo `/auth`, `/suscripcion` y `/empresas/mi-empresa` siguen disponibles.
  Los limites se validan al crear alumnos (incluida importacion y conversion de prospectos), sedes y usuarios. Los colegios que ya existian quedan en Enterprise sin cobro (cortesia).
- **Suscripcion**: todo colegio nuevo inicia una prueba de 30 dias (`DIAS_PRUEBA`). El superadmin activa un plan (mensual o anual = 10 meses), suspende, reactiva, cancela o extiende la prueba.
  Cambiar de plan no se prorratea y se rechaza si el colegio ya supera los limites del plan nuevo.
- **Facturacion recurrente**: `POST /saas/procesar` (y una tarea diaria a las 03:30, desactivable con `SAAS_PROGRAMADOR=false`) genera las facturas de cada periodo y suspende pruebas vencidas
  y colegios con facturas sin pagar pasados 7 dias de gracia. Registrar el pago (o anular la factura) reactiva solo las suspensiones por impago. Las facturas son **cobros internos de la plataforma**,
  no comprobantes SUNAT, y el pago se registra a mano (no hay pasarela).
- **Registro autoservicio** (`POST /api/v1/public/registro`, sin sesion): crea el colegio, su administrador, la prueba y los niveles y grados del Peru. Maximo 5 registros por hora por IP; se apaga con `REGISTRO_PUBLICO=false`.
  Pendiente antes de produccion: verificar el correo y el RUC (hoy cualquiera puede registrar un RUC).
- **Marca blanca y subdominio**: el plan Enterprise permite subdominio, nombre, color y logo del colegio; la pantalla de ingreso se personaliza segun el primer segmento del host
  (`micolegio.tudominio.com`). El DNS comodin y el certificado del dominio se configuran en el despliegue (Fase 10).
- Pantallas: **Mi plan** (colegio) y **Plataforma** (superadmin: metricas, colegios, facturas, planes, alta de colegio); el menu oculta los modulos que el plan no incluye.
- Los datos del plan se guardan en cache 10 segundos por instancia (relevante si se despliega mas de una).
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase8.ps1 -SuperPassword "TU_CLAVE"`


## Fase 9 (validada): reportes, tableros, seguridad y operacion
- Reiniciar la API (Flyway aplica V15: reportes programados, permisos `reportes.read` / `reportes.manage` e indices).
- **Reportes** (`/api/v1/reportes`): nomina de alumnos, matriculas, asistencia, deuda vencida y cobranza, en JSON, **Excel (.xlsx)** y **PDF**. Cada uno exige el permiso y el modulo del plan correspondiente.
  Limites: 20 000 filas en Excel y 3 000 en PDF (el archivo avisa si se trunco). Cada exportacion queda en la auditoria.
- **Reportes programados**: diarios, semanales o mensuales; se generan a las 04:00 (`REPORTES_PROGRAMADOR=false` lo desactiva), se guardan en la base (ultimos 30 por programacion) y se descargan desde *Reportes > Historial*.
  No se recuperan ejecuciones perdidas si la API estaba apagada a esa hora. No se envian por correo todavia.
- **Tableros**: *Tablero* muestra a direccion matricula, asistencia de 7 dias, finanzas (deuda vencida, morosos, recaudo del mes y su evolucion), alertas de IA y admision; al docente, sus cursos, secciones sin asistencia hoy y notas pendientes. Cada bloque respeta permisos y plan.
- **Seguridad**: cabeceras (CSP, X-Frame-Options, Referrer-Policy, HSTS, Permissions-Policy), limite de intentos de ingreso por IP (`LOGIN_MAX_POR_MINUTO`, 60), actuator cerrado salvo `/actuator/health`.
  Revision OWASP con brechas reconocidas: `docs/seguridad_owasp.md`. Dependencias: `mvn -Pseguridad verify` (requiere `NVD_API_KEY`).
- **Monitoreo**: `/actuator/prometheus` solo con la cabecera `X-Metrics-Token` (definir `METRICS_TOKEN` de 16 caracteres o mas; sin valor queda cerrado). `docker compose --profile monitoreo up` levanta Prometheus y Grafana (`deploy/`).
- **Respaldos**: `respaldar_bd.ps1` y `probar_restauracion.ps1`; procedimiento en `docs/recuperacion_desastres.md`. Rendimiento: `prueba_carga.ps1` y `docs/rendimiento.md`.
- **Docker y CI**: `Dockerfile`, `docker-compose.yml`, `.github/workflows/ci.yml`, `.github/dependabot.yml`. Variables nuevas en `.env.example`.
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase9.ps1 -SuperPassword "TU_CLAVE"` (con `-ProbarLimite` tambien prueba el limite de ingresos).


## Fase 10 (validada): piloto y produccion
- Reiniciar la API (codigo nuevo de importacion y del endpoint de certificados; no hay migracion de base de datos nueva).
- **Pantalla Configuracion** (menu Administracion): usuarios (crear, editar roles, restablecer clave, desactivar), anio escolar y periodos (activar, cerrar, reabrir), secciones (con capacidad y turno; carga de niveles y grados del Peru), cursos y asignacion de docentes, sedes. Antes esto solo se podia hacer por API.
- **Mi cuenta**: cada usuario cambia su propia contrasena (cierra sus sesiones y pide ingresar de nuevo).
- **Importacion de alumnos con apoderados**: la plantilla Excel ahora incluye columnas del apoderado (`apoderado_*`, `parentesco`); se crea o reutiliza el apoderado por documento y se vincula como principal y responsable de pago. Repetir la carga es seguro.
- **Produccion en un VPS**: `docker-compose.prod.yml` (Caddy con HTTPS automatico + API + MySQL con usuario propio; solo se publican 80/443), `deploy/Caddyfile` (certificado bajo demanda por subdominio, autorizado por `/api/v1/public/tls-permitido` segun `DOMINIO_BASE`), `.env.prod.example`, y scripts `deploy/instalar_vps.sh`, `respaldo.sh`, `restaurar.sh`, `actualizar.sh`.
- Documentos: `docs/despliegue_vps.md`, `docs/migracion_piloto.md`, `docs/go_live_soporte.md`, y `docs/manuales/` (administrador, direccion, secretaria, tesoreria, docente, familias, plan de capacitacion).
- Probar (reiniciar la API antes): `powershell -ExecutionPolicy Bypass -File .\probar_fase10.ps1 -SuperPassword "TU_CLAVE"`
- **Pendiente fuera de este alcance**: pagos en linea, envio real de correo/WhatsApp/SMS, verificacion de correo y RUC en el registro publico, 2FA. Ver `docs/go_live_soporte.md`, seccion 5.

## Fase 11 (por validar): facturacion electronica SUNAT
- **Antes de iniciar la API**: `set FACTURACION_SIMULADO=true` (para la prueba sin SUNAT). `iniciar_api.bat` ya define `ERP_CRYPTO_KEY` de desarrollo. Migracion nueva: **V16** (Flyway la aplica sola).
- Menu **Finanzas > Facturacion SUNAT**: comprobantes (filtros, XML, CDR, impresion con QR, anular con nota de credito), cobros sin comprobante (emitir boleta/factura) y configuracion (ambiente, ubigeo, series, IGV, credenciales SOL y certificado).
- Boleta automatica opcional al cobrar (en segundo plano: el cobro nunca depende de SUNAT), reintentos cada minuto, consulta de CDR en produccion.
- Guia completa, puesta en marcha en SUNAT y limites: `docs/facturacion_sunat.md`. En produccion defina `ERP_CRYPTO_KEY` en `.env`.
- Probar: `powershell -ExecutionPolicy Bypass -File .\probar_fase11.ps1 -SuperPassword "TU_CLAVE"`
- **Aviso**: el XML y la firma nunca se han enviado al BETA real de SUNAT; la primera prueba real puede requerir ajustes.
