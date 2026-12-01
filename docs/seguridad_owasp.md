# Revision de seguridad (OWASP Top 10 2021)

Revision hecha por inspeccion del codigo y la configuracion. **No es una auditoria ni una prueba de penetracion**: antes del piloto con datos reales de menores conviene contratar una prueba de penetracion externa.

| Riesgo | Estado | Controles actuales | Pendiente |
|---|---|---|---|
| A01 Control de acceso roto | Cubierto en gran parte | Permisos por rol en cada endpoint (`@PreAuthorize`); toda consulta filtra por `empresa_id` tomado del token; familias solo ven a sus hijos vinculados; modulos y limites por plan; las pruebas `probar_fase*.ps1` verifican aislamiento entre colegios. | Revisar cada endpoint nuevo con la misma plantilla; prueba automatizada de aislamiento para todos los modulos. |
| A02 Fallos criptograficos | Parcial | Contrasenas con BCrypt; JWT firmado; tokens de refresco guardados como hash. | HTTPS obligatorio en produccion (proxy inverso); `JWT_SECRET` fijo y secreto; cifrar los respaldos externos. |
| A03 Inyeccion | Cubierto | SQL con parametros nombrados; el SQL dinamico solo concatena constantes del codigo; HTML del front escapado con `h()`. | Mantener la regla en revisiones de codigo. |
| A04 Diseno inseguro | Parcial | Auditoria de acciones sensibles; IA solo sugiere, nunca actua sobre menores; el registro autoservicio tiene limite por IP. | Verificar correo y RUC en el registro; modelo de amenazas formal. |
| A05 Configuracion incorrecta | Mejorado en Fase 9 | Cabeceras CSP, X-Frame-Options, Referrer-Policy, HSTS (con HTTPS), Permissions-Policy; sin trazas ni mensajes internos en errores; actuator cerrado salvo `/health` y Prometheus con token; puerto de MySQL no publicado en Docker. | La CSP aun permite scripts en linea (`unsafe-inline`) porque la interfaz usa `onclick` y un script de arranque; migrarlos permitiria quitarlo. |
| A06 Componentes vulnerables | Herramienta lista | Dependabot semanal; `mvn -Pseguridad verify` (OWASP Dependency-Check, falla con CVSS >= 7) y tarea semanal en CI. | Ejecutarlo antes de cada despliegue y atender los hallazgos. |
| A07 Fallos de autenticacion | Parcial | Bloqueo de cuenta por intentos fallidos; limite de intentos por IP (60/min, `LOGIN_MAX_POR_MINUTO`); sesiones con vencimiento y revocables; clave del superadmin aleatoria. | Politica de contrasenas mas fuerte (hoy minimo 8); autenticacion de dos factores para superadmin y administradores; recuperacion de contrasena. |
| A08 Integridad de software y datos | Parcial | Migraciones Flyway versionadas; CI compila en cada cambio. | Firmar imagenes Docker, fijar versiones de las imagenes base. |
| A09 Registro y monitoreo | Mejorado en Fase 9 | Auditoria en base de datos (login, altas, cobros, exportaciones de reportes, cambios de plan); metricas Prometheus y alertas basicas; logs con rotacion. | Alertas por intentos de ingreso fallidos masivos; centralizar logs (Loki/ELK) cuando haya mas de un servidor. |
| A10 SSRF | No aplica hoy | El servidor no hace peticiones a URLs dadas por el usuario (el logo de la marca solo se muestra en el navegador). | Revisar al integrar pasarelas de pago y proveedores de mensajeria. |

## Otros riesgos conocidos
- Los tokens se guardan en `localStorage`: un XSS permitiria robarlos. Mitigado por el escapado y la CSP, pero un token en cookie `HttpOnly` seria mas robusto.
- Datos de menores: aplicar la Ley 29733 de Proteccion de Datos Personales (registro del banco de datos, consentimiento de los apoderados, politica de privacidad). Es un tema legal que debe validar el colegio con su asesor.
- La instancia unica guarda en memoria el limite de intentos y el cache de planes; con varias instancias seria por instancia.
