# Go-live, soporte y mantenimiento

## 1. Checklist de salida a producción
Marcar cada punto con fecha y responsable. **No hay go-live con puntos críticos (★) pendientes.**

### Técnico
- [ ] ★ Servidor desplegado con HTTPS válido (`docs/despliegue_vps.md`), firewall activo, solo 22/80/443.
- [ ] ★ `.env` completo con claves largas y distintas; guardadas en un gestor de contraseñas.
- [ ] ★ Clave del superadmin cambiada.
- [ ] ★ Respaldo diario automático funcionando **y** copia externa verificada.
- [ ] ★ **Restauración probada** en otro servidor con el último respaldo (dejar acta con fecha y tiempo que tomó).
- [ ] `REGISTRO_PUBLICO=false`.
- [ ] Alerta externa de disponibilidad (UptimeRobot/BetterStack) sobre `/actuator/health`.
- [ ] Monitoreo (Grafana) accesible por túnel SSH; alertas de `deploy/alertas.yml` revisadas.
- [ ] `mvn -Pseguridad verify` sin hallazgos críticos en las dependencias.
- [ ] Pruebas de punta a punta ejecutadas en el servidor de ensayo: `probar_fase8.ps1`, `probar_fase9.ps1`, `probar_fase10.ps1` (solo en ensayo, **nunca** en producción).
- [ ] Prueba de carga del día de matrícula: `prueba_carga.ps1` con datos del tamaño del colegio.

### Datos
- [ ] ★ Migración ensayada y **acta de conformidad firmada** (`docs/migracion_piloto.md`, sección 6).
- [ ] Respaldo inmediatamente antes de abrir el sistema al personal.
- [ ] Cuentas de todo el personal creadas con su rol; claves temporales entregadas.

### Personas
- [ ] ★ Capacitación completada y practicada (`docs/manuales/plan_capacitacion.md`).
- [ ] Manuales entregados; canal de soporte comunicado (sección 3).
- [ ] Comunicado a las familias: fecha de inicio, cómo ingresar al portal, a quién consultar.

### Legal y comercial
- [ ] ★ Contrato de servicio con alcance, precios, responsabilidades y niveles de soporte.
- [ ] ★ Aviso/política de privacidad y tratamiento de datos de menores (Ley 29733): consentimiento de apoderados, registro del banco de datos ante la autoridad, encargado del tratamiento. **Lo valida el asesor legal del colegio.**
- [ ] Plan y precios cargados en *Plataforma*; suscripción activa o prueba definida.
- [ ] Aclarado por escrito que **la facturación electrónica SUNAT y los pagos en línea aún no están incluidos**.

## 2. Plan del día del go-live
| Hora | Acción |
|---|---|
| T-1 día | Respaldo; congelar cambios en el sistema anterior; revisión final del checklist |
| 07:00 | Respaldo de producción; verificar `health`, certificado y acceso |
| 07:30 | Equipo del proveedor en el colegio (o en línea) con los manuales |
| 08:00 | Primer ingreso del personal; verificar cada rol con su práctica de salida |
| 12:00 | Revisión de incidencias de la mañana; respaldo adicional |
| 17:00 | Cierre del día: cuadre de caja, asistencia registrada, lista de pendientes |
| T+1 | Reunión de 30 min con Dirección: qué funcionó, qué no |

## 3. Soporte
**Canales:** WhatsApp/correo del soporte designado + formulario de incidencias. El colegio nombra **1 contacto principal** y 1 suplente (evita llamadas dispersas).

**Horario:** primeras 2 semanas: soporte intensivo en horario escolar (7:30–17:30) con respuesta inmediata. Luego: lunes a viernes 8:00–18:00.

| Severidad | Ejemplo | Primera respuesta | Meta de solución |
|---|---|---|---|
| **1 – Crítica** | Sistema caído, no se puede cobrar o ingresar, datos erróneos masivos | 30 min | 4 h (o mitigación) |
| **2 – Alta** | Un módulo no funciona (matrícula, notas), error que bloquea a un área | 2 h | 1 día hábil |
| **3 – Media** | Error con alternativa, reporte incorrecto | 1 día hábil | 5 días hábiles |
| **4 – Baja** | Consulta, mejora, ajuste de texto | 2 días hábiles | Se agenda |

(Son metas propuestas: ajustarlas en el contrato según lo que el proveedor pueda cumplir.)

### Formato de incidencia
```
Fecha y hora:            Quién reporta:
Pantalla/módulo:         Usuario afectado:
Qué hizo:                Qué esperaba / qué pasó:
Captura de pantalla:     Severidad (1-4):
```

### Resolución
1. Reproducir y revisar `docker compose -f docker-compose.prod.yml logs --tail=200 api` y el historial de auditoría.
2. Mitigar primero (volver a la versión anterior, reactivar el servicio), corregir después.
3. Comunicar al contacto del colegio: causa, solución, si hubo pérdida de datos.
4. Registrar en el **libro de incidencias** (fecha, causa, solución, acción preventiva). Revisarlo cada mes.

## 4. Mantenimiento
| Frecuencia | Tarea |
|---|---|
| Diario | Revisar que el respaldo se hizo (`respaldos/respaldo.log`) y que `health` está UP |
| Semanal | Dependabot/CI (alertas de dependencias); espacio en disco; revisar alertas |
| Mensual | **Prueba de restauración**; actualizar sistema operativo y imágenes (`apt upgrade`, `./deploy/actualizar.sh`); revisar el libro de incidencias |
| Trimestral | Revisión de usuarios activos (bajas pendientes); revisión de permisos; prueba de carga |
| Anual | Renovar dominio; revisión de seguridad (idealmente prueba de penetración externa); apertura del nuevo año escolar |

### Ventana de actualizaciones
Fuera del horario de clases (noches o fines de semana). Avisar al colegio con 48 h. Siempre `./deploy/actualizar.sh` (respalda antes).

### Cierre de año escolar
1. Cerrar periodos y generar libretas finales.
2. Respaldo completo y archivarlo.
3. Cerrar el año; crear el nuevo, sus secciones y reasignar cursos; matricular.

## 5. Después del piloto (decisión a los 30 días)
Revisar con el colegio: uso real (¿todos los roles lo usan?), incidencias por severidad, tiempos de respuesta, deseos pendientes. Decidir: continuar, ajustar y ampliar a más colegios, o pausar. Pendientes técnicos conocidos para la siguiente etapa: facturación electrónica SUNAT, pagos en línea, envío real de correo/WhatsApp/SMS, verificación de correo y RUC en el registro público, autenticación de dos factores.
