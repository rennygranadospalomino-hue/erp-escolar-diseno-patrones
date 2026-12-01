# Migración de datos del colegio piloto

Objetivo: cargar al sistema los datos vigentes del colegio con el mínimo de errores y poder demostrar que **lo cargado coincide con lo que tenía**.

## Principios
1. **Ensayar primero** en un servidor de prueba con una copia de los datos. Solo cuando el ensayo salga limpio se repite en producción.
2. **Todo se valida antes de guardar** (la importación tiene el modo "Solo validar").
3. El colegio **firma la conformidad** con los conteos finales (sección 6).
4. Congelar cambios en el sistema anterior desde el corte hasta el go-live, o anotar los movimientos para cargarlos después.

## 1. Información que se pide al colegio
| Dato | Formato aceptable | Observaciones |
|---|---|---|
| Alumnos activos | Excel con la plantilla del sistema | Documento, nombres, apellidos, fecha de nacimiento, sexo; teléfono y dirección opcionales |
| Apoderados | Mismas filas del alumno (columnas `apoderado_*`) | El apoderado de varios hermanos se reutiliza por su documento |
| Estructura académica | Niveles, grados, secciones, vacantes, turnos | Plantilla Perú precargada (Inicial/Primaria/Secundaria); ajustar secciones y vacantes |
| Año escolar y periodos | Fechas | Bimestres o trimestres |
| Docentes y cursos | Lista | Para asignaciones y horarios |
| Conceptos y precios | Matrícula, pensión, otros | Con el cronograma de vencimientos |
| **Deudas pendientes** | Alumno + concepto + mes + saldo | Lo que cada familia debe al día de corte |
| Personal | Lista | Solo si se usará RR. HH. |

No cargar historial antiguo (notas y pagos de años pasados) salvo que sea indispensable: aumenta el riesgo sin aportar al día a día. Conservar el sistema antiguo en solo lectura como consulta.

## 2. Orden de carga
1. Colegio, administrador y usuarios del personal (roles: Director, Secretaría, Tesorería, Docente).
2. Sede(s), año escolar (activarlo), periodos.
3. Plantilla Perú de niveles y grados; **secciones** del año con capacidad y turno.
4. Cursos y asignación a secciones; docentes asignados; horarios.
5. **Alumnos y apoderados** → *Alumnos → Importar Excel*.
6. **Matrículas** del año (por sección).
7. **Conceptos de cobro** y generación de cuotas (*Finanzas → Generar cuotas*).
8. **Saldos iniciales**: ver sección 4.
9. Cuentas de acceso de familias (portal) cuando se decida abrir el portal.

## 3. Importar alumnos y apoderados
1. *Alumnos → Importar Excel → Descargar plantilla*. Columnas:
   `tipo_doc, nro_doc, nombres, apellido_paterno, apellido_materno, fecha_nacimiento, sexo, direccion, email, telefono, apoderado_tipo_doc, apoderado_nro_doc, apoderado_nombres, apoderado_apellido_paterno, apoderado_apellido_materno, apoderado_telefono, apoderado_email, parentesco`
2. Reglas: DNI de 8 dígitos; sexo `M` o `F`; fecha `AAAA-MM-DD` o `DD/MM/AAAA`; parentesco `PADRE, MADRE, TUTOR, ABUELO, TIO, HERMANO, OTRO` (vacío = OTRO). Si el apoderado ya existe (mismo documento) se reutiliza. El apoderado queda como **principal y responsable de pago**.
3. Máximo 2 000 filas por archivo; separar en lotes si hay más.
4. Subir con **"Solo validar"** marcado → corregir el Excel según la lista de errores (fila y problema) → repetir hasta cero errores → desmarcar y procesar.
5. Los documentos que ya existen se omiten, así que **repetir la carga es seguro**.

## 4. Deudas iniciales (cuotas pendientes)
Dos caminos:
- **Recomendado:** generar las cuotas del año con los conceptos reales (*Finanzas → Generar cuotas*) y registrar como **pagos** lo que cada familia ya abonó (cobranza con fecha pasada o anulando/ajustando según corresponda). El estado de cuenta resultante debe coincidir con el del sistema anterior.
- Alternativa: si solo importa el saldo, crear un concepto "Saldo anterior" y generar una cuota única por alumno con el monto adeudado.

Cualquiera sea el camino, **cuadrar por alumno** contra la lista del colegio antes de firmar.

## 5. Datos de prueba vs. reales
Los scripts `crear_demo*.ps1` y `probar_fase*.ps1` **no se ejecutan en producción** (crean colegios y alumnos de prueba). Hacerlos en el servidor de ensayo.

## 6. Verificación y conformidad
Ejecutar en MySQL (o pedir el reporte equivalente en *Reportes*) y comparar con los totales que entrega el colegio:
```sql
SET @e = (SELECT id FROM empresa WHERE ruc = 'RUC_DEL_COLEGIO');
SELECT 'alumnos'      AS dato, COUNT(*) AS total FROM alumno      WHERE empresa_id = @e AND estado = 'ACTIVO'
UNION ALL SELECT 'apoderados',  COUNT(*) FROM apoderado  WHERE empresa_id = @e
UNION ALL SELECT 'alumnos sin apoderado', COUNT(*) FROM alumno a WHERE a.empresa_id = @e
          AND NOT EXISTS (SELECT 1 FROM alumno_apoderado x WHERE x.alumno_id = a.id)
UNION ALL SELECT 'matriculados', COUNT(*) FROM matricula  WHERE empresa_id = @e AND estado = 'MATRICULADO'
UNION ALL SELECT 'cuotas',       COUNT(*) FROM cuota      WHERE empresa_id = @e
UNION ALL SELECT 'deuda total S/', ROUND(COALESCE(SUM(monto - descuento - monto_pagado),0),2) FROM cuota
          WHERE empresa_id = @e AND estado IN ('PENDIENTE','PARCIAL');
```
Tabla de conformidad (firmada por el colegio):
| Dato | Sistema anterior | Nuevo sistema | ¿Coincide? |
|---|---|---|---|
| Alumnos activos | | | |
| Matriculados por grado | | | |
| Deuda total vencida | | | |
| 10 alumnos al azar (estado de cuenta) | | | |

## 7. Plan de reversa
Antes de cargar en producción: respaldo (`deploy/respaldo.sh`). Si la carga sale mal, `deploy/restaurar.sh` devuelve el estado anterior y se repite con el Excel corregido.
