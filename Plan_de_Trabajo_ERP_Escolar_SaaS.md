# Plan de Trabajo — ERP Escolar Web SaaS

**Proyecto:** premium_erp_colegio
**Stack:** Java 21 (LTS) · Spring Boot 3.x · MySQL 8
**Modelo:** SaaS multiempresa y multisucursal
**Fecha de elaboración:** 20/11/2026

---

## 1. Visión y alcance

ERP escolar integral en la nube, donde múltiples instituciones (empresas/colegios) operan en una misma plataforma con datos aislados, y cada una puede tener varias sedes (sucursales).

### Módulos

| # | Módulo | Descripción |
|---|--------|-------------|
| 1 | **Núcleo / Seguridad** | Empresas, sucursales, usuarios, roles, permisos, auditoría |
| 2 | **Académico** | Años escolares, niveles, grados, secciones, cursos, horarios, matrícula, asistencia, notas, libretas |
| 3 | **Estudiantes y familias** | Alumnos, apoderados, legajo, documentos, salud |
| 4 | **CRM / Admisión** | Leads, captación, seguimiento, embudo de admisión, campañas, comunicación |
| 5 | **Finanzas** | Conceptos de pago, pensiones, cuentas por cobrar/pagar, caja, bancos, facturación electrónica, contabilidad básica, reportes |
| 6 | **RR. HH.** | Personal docente/administrativo, contratos, asistencia, planilla, vacaciones, evaluación |
| 7 | **Comunicaciones** | Notificaciones, correo, WhatsApp/SMS, comunicados, portal de padres |
| 8 | **Inteligencia Artificial** | Predicción de deserción y riesgo académico, scoring de leads, asistente virtual, análisis de morosidad |
| 9 | **SaaS / Plataforma** | Planes, suscripciones, facturación del servicio, onboarding de clientes, límites por plan |
| 10 | **Reportes y BI** | Dashboards, KPIs, exportaciones (Excel/PDF) |

> Nota: si se factura en Perú, usar el esquema de facturación electrónica SUNAT (factura, boleta, notas, GRE) en el módulo de Finanzas.

---

## 2. Configuración del servidor MySQL

| Parámetro | Valor |
|-----------|-------|
| server | `localhost` |
| user | `root` |
| password | *(vacío o tu contraseña)* |
| database | `premium_erp_colegio` |
| port | `3306` |

> La base de datos **aún no existe y debe crearse** (Fase 0).

### Script de creación

```sql
CREATE DATABASE IF NOT EXISTS premium_erp_colegio
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
```

### `application.yml` (perfil dev)

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/premium_erp_colegio?useSSL=false&serverTimezone=America/Lima&allowPublicKeyRetrieval=true
    username: root
    password: ${DB_PASSWORD:}
    driver-class-name: com.mysql.cj.jdbc.Driver
  jpa:
    hibernate:
      ddl-auto: validate      # el esquema lo controla Flyway
    open-in-view: false
  flyway:
    enabled: true
    locations: classpath:db/migration
```

> Recomendación: en producción **no usar `root`**; crear un usuario dedicado con privilegios solo sobre `premium_erp_colegio` y guardar credenciales en variables de entorno o un gestor de secretos.

---

## 3. Decisiones de arquitectura

### 3.1 Arquitectura general
- **Monolito modular** (Spring Modulith o paquetes por módulo) para arrancar rápido; separable en microservicios más adelante si el volumen lo exige.
- API REST (OpenAPI/Swagger) + frontend web desacoplado (Angular o React, a definir).
- Capas por módulo: `controller → service → repository → domain`.

### 3.2 Multiempresa y multisucursal
- **Estrategia recomendada:** base de datos única, esquema compartido, con columna `empresa_id` en todas las tablas de negocio (y `sucursal_id` donde aplique).
- Filtro automático por tenant (Hibernate `@Filter` / `@TenantId`) alimentado desde el JWT del usuario.
- Un usuario puede pertenecer a una empresa y tener acceso a una o varias sucursales.
- Prueba obligatoria de **aislamiento entre tenants** en CI.

### 3.3 Seguridad
- Spring Security + JWT (access + refresh), contraseñas con BCrypt/Argon2.
- RBAC: roles por empresa + permisos granulares por módulo/acción.
- Auditoría (quién, cuándo, qué cambió) en tablas críticas.
- Cumplimiento de protección de datos personales (datos de menores): consentimiento, cifrado de campos sensibles, backups cifrados.

### 3.4 Stack técnico

| Capa | Tecnología |
|------|-----------|
| Lenguaje | Java 21 |
| Framework | Spring Boot 3.x (Web, Data JPA, Security, Validation, Actuator) |
| Base de datos | MySQL 8 + Flyway (migraciones) |
| Caché / colas | Redis (caché, sesiones, rate limit); RabbitMQ opcional |
| Mapeo | MapStruct |
| Documentación API | springdoc-openapi |
| Reportes | JasperReports / OpenPDF + Apache POI |
| Tareas programadas | Spring Scheduler / Quartz |
| Pruebas | JUnit 5, Mockito, Testcontainers (MySQL) |
| Build | Maven |
| Contenedores | Docker + docker-compose |
| CI/CD | GitHub Actions |
| IA | Servicio Python (FastAPI) o integración con API de LLM; modelos predictivos con scikit-learn |

### 3.4 Estructura de paquetes (propuesta)

```
com.premium.erp
├── core            (empresa, sucursal, usuario, rol, permiso, auditoría, tenant)
├── academico
├── estudiantes
├── crm
├── finanzas
├── rrhh
├── comunicaciones
├── ia
├── saas            (planes, suscripciones)
├── reportes
└── shared          (excepciones, utilidades, configuración)
```

---

## 4. Fases y cronograma

> Duración estimada con un equipo de 4–6 personas. Ajustar según tamaño real del equipo.

| Fase | Nombre | Duración | Entregable principal |
|------|--------|----------|----------------------|
| 0 | Preparación y fundamentos | 2 semanas | Entorno, BD creada, repositorio, CI |
| 1 | Núcleo, multitenancy y seguridad | 4 semanas | Login, empresas, sucursales, roles |
| 2 | Estudiantes y académico | 6 semanas | Matrícula, asistencia, notas |
| 3 | Finanzas | 6 semanas | Pensiones, cobranza, caja, facturación |
| 4 | CRM y admisión | 4 semanas | Embudo de admisión y seguimiento |
| 5 | Recursos Humanos | 5 semanas | Personal, asistencia, planilla |
| 6 | Comunicaciones y portales | 4 semanas | Portal de padres/alumnos/docentes |
| 7 | Inteligencia Artificial | 5 semanas | Predicción de deserción, scoring, asistente |
| 8 | SaaS (planes y suscripciones) | 3 semanas | Onboarding y cobro del servicio |
| 9 | Reportes, BI y hardening | 3 semanas | Dashboards, pruebas de carga y seguridad |
| 10 | Piloto y salida a producción | 3 semanas | Colegio piloto, go-live |

**Total estimado:** ~45 semanas (≈ 10–11 meses). Las fases 4, 5 y 6 pueden solaparse si hay equipo suficiente.

---

## 5. Detalle por fase

### Fase 0 — Preparación (2 semanas)
- [ ] Levantar MySQL local y **crear la base `premium_erp_colegio`** (script de la sección 2).
- [ ] Verificar conexión: `mysql -h localhost -P 3306 -u root -p`.
- [ ] Crear repositorio Git, estrategia de ramas (`main`, `develop`, `feature/*`).
- [ ] Generar proyecto Spring Boot (Spring Initializr) con dependencias base.
- [ ] Configurar Flyway y migración inicial `V1__init.sql`.
- [ ] Docker-compose (app + MySQL + Redis).
- [ ] Pipeline CI: build, tests, análisis estático (SonarQube/Checkstyle).
- [ ] Definir estándares: convenciones de código, nombres de tablas, formato de errores de API.
- [ ] Levantamiento de requisitos y priorización (backlog inicial).
- [ ] Prototipos/wireframes de las pantallas clave.

**Criterio de cierre:** la aplicación arranca, conecta a MySQL, migra el esquema y corre en CI.

### Fase 1 — Núcleo, multitenancy y seguridad (4 semanas)
- [ ] Modelo de datos: `empresa`, `sucursal`, `usuario`, `rol`, `permiso`, `usuario_rol`, `usuario_sucursal`, `auditoria`.
- [ ] Autenticación JWT + refresh tokens, recuperación de contraseña.
- [ ] Filtro de tenant (`empresa_id`) y contexto de sucursal activa.
- [ ] CRUD de empresas y sucursales, parametrización por empresa (logo, moneda, zona horaria, impuestos).
- [ ] Gestión de usuarios, roles y permisos.
- [ ] Auditoría automática de cambios.
- [ ] Manejo global de excepciones y validaciones.
- [ ] Pruebas de aislamiento entre empresas.

**Criterio de cierre:** dos empresas de prueba operan sin ver los datos de la otra.

### Fase 2 — Estudiantes y académico (6 semanas)
- [ ] Catálogos: año escolar, periodos, niveles, grados, secciones, aulas, cursos/áreas.
- [ ] Alumnos, apoderados, relaciones familiares, documentos adjuntos, ficha de salud.
- [ ] Proceso de **matrícula** (con validación de deuda y vacantes).
- [ ] Asignación de docentes, horarios.
- [ ] Asistencia diaria (alumnos).
- [ ] Registro de notas, criterios de evaluación, promedios por periodo.
- [ ] Libretas/boletas de notas (PDF), actas.
- [ ] Importación masiva desde Excel.

**Criterio de cierre:** un colegio puede matricular alumnos, tomar asistencia y emitir libretas.

### Fase 3 — Finanzas (6 semanas)
- [ ] Conceptos de cobro (matrícula, pensión, cuota de ingreso, extras) y cronogramas.
- [ ] Generación masiva de cuotas por alumno, descuentos y becas.
- [ ] Cuentas por cobrar, mora e intereses.
- [ ] Caja y bancos: apertura/cierre de caja, arqueo, conciliación bancaria.
- [ ] Cuentas por pagar y proveedores, compras.
- [ ] Comprobantes electrónicos (facturas, boletas, notas) — integración con OSE/SUNAT si aplica.
- [ ] Contabilidad básica: plan de cuentas, asientos automáticos, libros.
- [ ] Pasarelas de pago online (Culqi / Niubiz / Mercado Pago, según país).
- [ ] Reportes: morosidad, ingresos, flujo de caja, estado de cuenta por alumno.

**Criterio de cierre:** ciclo completo cuota → cobro → comprobante → caja → reporte.

### Fase 4 — CRM y admisión (4 semanas)
- [ ] Captación de leads (formulario web, importación, redes).
- [ ] Embudo configurable (contacto, visita, entrevista, vacante, matrícula).
- [ ] Seguimiento: tareas, llamadas, citas, historial de interacciones.
- [ ] Campañas de correo/WhatsApp y plantillas.
- [ ] Conversión de lead → alumno/matrícula en un clic.
- [ ] Reportes de conversión por canal y asesor.

### Fase 5 — Recursos Humanos (5 semanas)
- [ ] Ficha del trabajador, cargos, contratos, documentos.
- [ ] Control de asistencia (marcación manual/biométrico/importación).
- [ ] Planilla: remuneraciones, descuentos, aportes, gratificaciones, CTS (según legislación aplicable), boletas de pago.
- [ ] Vacaciones, licencias, permisos.
- [ ] Evaluación del desempeño y capacitaciones.
- [ ] Asignación de carga horaria docente (integrada con académico).

### Fase 6 — Comunicaciones y portales (4 semanas)
- [ ] Portal de **padres/apoderados**: notas, asistencia, deudas, pagos, comunicados.
- [ ] Portal de **alumnos** y de **docentes** (registro de notas y asistencia).
- [ ] Motor de notificaciones: email, push, WhatsApp/SMS.
- [ ] Comunicados, agenda y mensajería interna.
- [ ] App móvil o PWA.

### Fase 7 — Inteligencia Artificial (5 semanas)
- [ ] Preparar datos históricos y consolidar un *feature store* (asistencia, notas, pagos, interacciones).
- [ ] **Riesgo de deserción/rendimiento:** modelo predictivo y alertas tempranas.
- [ ] **Scoring de leads:** probabilidad de matrícula.
- [ ] **Predicción de morosidad** y sugerencia de acciones de cobranza.
- [ ] **Asistente virtual** para padres/personal (consultas sobre notas, pagos, trámites) con acceso restringido por rol y tenant.
- [ ] Resúmenes automáticos (informes de comportamiento, observaciones).
- [ ] Gobernanza: explicabilidad, supervisión humana, sin decisiones automáticas sobre menores, anonimización al entrenar.

### Fase 8 — SaaS (3 semanas)
- [ ] Planes (Básico/Pro/Enterprise) y límites (alumnos, sedes, módulos).
- [ ] Alta autoservicio de empresas (onboarding) y datos semilla.
- [ ] Suscripciones, facturación recurrente y suspensión por impago.
- [ ] Feature flags por plan.
- [ ] Panel de superadministrador (gestión de clientes, métricas de uso).
- [ ] Subdominios por colegio (`colegio.tuerp.com`) y marca blanca básica.

### Fase 9 — Reportes, BI y hardening (3 semanas)
- [ ] Dashboards por rol (dirección, administración, docentes).
- [ ] Exportación a Excel/PDF y reportes programados.
- [ ] Pruebas de rendimiento y carga (JMeter/Gatling); índices y optimización SQL.
- [ ] Pruebas de seguridad (OWASP Top 10), revisión de dependencias.
- [ ] Backups automáticos y prueba de restauración; plan de recuperación ante desastres.
- [ ] Monitoreo: Actuator, Prometheus, Grafana, logs centralizados.

### Fase 10 — Piloto y producción (3 semanas)
- [ ] Despliegue en la nube (AWS/Azure/GCP o VPS) con MySQL administrado.
- [ ] Migración de datos de un colegio piloto.
- [ ] Capacitación de usuarios y manuales.
- [ ] Soporte intensivo, corrección de incidencias.
- [ ] Go-live y plan de soporte/mantenimiento.

---

## 6. Modelo de datos inicial (resumen)

**Núcleo:** `empresa`, `sucursal`, `usuario`, `rol`, `permiso`, `usuario_rol`, `usuario_sucursal`, `auditoria`, `parametro`

**Académico:** `anio_escolar`, `periodo`, `nivel`, `grado`, `seccion`, `aula`, `curso`, `curso_seccion`, `horario`, `matricula`, `asistencia_alumno`, `evaluacion`, `nota`

**Personas:** `persona`, `alumno`, `apoderado`, `alumno_apoderado`, `documento`

**CRM:** `lead`, `lead_etapa`, `interaccion`, `campana`, `tarea`

**Finanzas:** `concepto_pago`, `cuota`, `pago`, `comprobante`, `comprobante_detalle`, `caja`, `movimiento_caja`, `banco`, `proveedor`, `cuenta_pagar`, `plan_cuentas`, `asiento`

**RR. HH.:** `empleado`, `contrato`, `cargo`, `asistencia_empleado`, `planilla`, `planilla_detalle`, `vacacion`, `evaluacion_desempeno`

**SaaS:** `plan`, `suscripcion`, `factura_saas`, `uso_tenant`

**IA:** `prediccion`, `modelo_version`, `conversacion_asistente`

> Todas las tablas de negocio llevan: `empresa_id`, `creado_por`, `creado_en`, `modificado_por`, `modificado_en`, `estado` (borrado lógico).

---

## 7. Equipo sugerido

| Rol | Cantidad |
|-----|----------|
| Líder técnico / arquitecto | 1 |
| Desarrolladores backend Java | 2–3 |
| Desarrollador frontend | 1–2 |
| QA / automatización | 1 |
| DevOps (part-time) | 1 |
| Analista funcional / UX | 1 |
| Especialista en datos / IA (desde Fase 7) | 1 |

---

## 8. Calidad y control

- **Definition of Done:** código revisado (PR), pruebas unitarias e integración, migración Flyway, documentación OpenAPI, sin vulnerabilidades críticas.
- Cobertura mínima objetivo: 70 % en servicios de dominio.
- Sprints de 2 semanas con demo y retrospectiva.
- Entornos: `dev` → `qa` → `staging` → `prod`.

---

## 9. Riesgos y mitigación

| Riesgo | Impacto | Mitigación |
|--------|---------|-----------|
| Fuga de datos entre colegios | Crítico | Filtro de tenant a nivel de ORM, pruebas automáticas, auditoría |
| Alcance demasiado amplio | Alto | Entrega por fases, MVP con Fase 1–3 primero |
| Protección de datos de menores | Alto | Consentimientos, cifrado, política de retención |
| Cambios normativos (facturación, planilla) | Medio | Capa de integración aislada, revisión periódica |
| Rendimiento en picos (matrículas, pagos) | Medio | Caché, índices, pruebas de carga, escalado horizontal |
| Uso indebido de IA | Medio | Supervisión humana, explicabilidad, anonimización |
| Dependencia de proveedores externos | Medio | Interfaces/adaptadores intercambiables |

---

## 10. Hitos clave

| Hito | Semana aprox. |
|------|---------------|
| H1 — Plataforma base con login y multiempresa | 6 |
| H2 — **MVP:** académico + matrícula | 12 |
| H3 — Finanzas operativas | 18 |
| H4 — CRM + RR. HH. | 27 |
| H5 — Portales y comunicaciones | 31 |
| H6 — IA y SaaS completo | 39 |
| H7 — Go-live del colegio piloto | 45 |

---

## 11. Próximos pasos inmediatos

1. Crear la base de datos `premium_erp_colegio` en MySQL (script de la sección 2).
2. Confirmar país y normativa aplicable (facturación y planilla).
3. Definir el frontend (Angular vs React) y la nube de despliegue.
4. Generar el proyecto Spring Boot y la migración `V1__init.sql`.
5. Priorizar el backlog de la Fase 1 y arrancar el primer sprint.
