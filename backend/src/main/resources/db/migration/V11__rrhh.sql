-- V11: recursos humanos (cargos, empleados, contratos, asistencia, ausencias, planilla).

CREATE TABLE rrhh_config (
  empresa_id   BIGINT        NOT NULL PRIMARY KEY,
  rmv          DECIMAL(10,2) NOT NULL DEFAULT 1130,   -- remuneracion minima vital (base de la asignacion familiar)
  asig_fam_pct DECIMAL(5,2)  NOT NULL DEFAULT 10,
  essalud_pct  DECIMAL(5,2)  NOT NULL DEFAULT 9,
  CONSTRAINT fk_rhc_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE cargo (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id BIGINT       NOT NULL,
  nombre     VARCHAR(100) NOT NULL,
  activo     TINYINT(1)   NOT NULL DEFAULT 1,
  UNIQUE KEY uq_cargo (empresa_id, nombre),
  CONSTRAINT fk_cargo_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE empleado (
  id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id          BIGINT       NOT NULL,
  usuario_id          BIGINT       NULL,
  tipo_doc            VARCHAR(12)  NOT NULL,
  nro_doc             VARCHAR(20)  NOT NULL,
  nombres             VARCHAR(120) NOT NULL,
  apellido_paterno    VARCHAR(80)  NOT NULL,
  apellido_materno    VARCHAR(80)  NULL,
  email               VARCHAR(150) NULL,
  telefono            VARCHAR(30)  NULL,
  cargo_id            BIGINT       NULL,
  tipo_personal       VARCHAR(14)  NOT NULL DEFAULT 'ADMINISTRATIVO',   -- DOCENTE | ADMINISTRATIVO | APOYO
  fecha_ingreso       DATE         NOT NULL,
  sistema_pension     VARCHAR(10)  NOT NULL DEFAULT 'ONP',              -- ONP | AFP | NINGUNO
  tasa_pension        DECIMAL(5,2) NOT NULL DEFAULT 13,
  asignacion_familiar TINYINT(1)   NOT NULL DEFAULT 0,
  estado              VARCHAR(8)   NOT NULL DEFAULT 'ACTIVO',           -- ACTIVO | CESADO
  fecha_cese          DATE         NULL,
  creado_en           DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_empleado_doc (empresa_id, tipo_doc, nro_doc),
  KEY ix_empleado_estado (empresa_id, estado),
  CONSTRAINT fk_emp_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id),
  CONSTRAINT fk_emp_cargo   FOREIGN KEY (cargo_id)   REFERENCES cargo(id),
  CONSTRAINT fk_emp_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id)
) ENGINE=InnoDB;

CREATE TABLE contrato (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id   BIGINT        NOT NULL,
  empleado_id  BIGINT        NOT NULL,
  tipo         VARCHAR(12)   NOT NULL,   -- INDEFINIDO | PLAZO_FIJO | PART_TIME | LOCACION
  fecha_inicio DATE          NOT NULL,
  fecha_fin    DATE          NULL,
  remuneracion DECIMAL(10,2) NOT NULL,
  estado       VARCHAR(10)   NOT NULL DEFAULT 'VIGENTE',   -- VIGENTE | FINALIZADO
  -- un solo contrato vigente por empleado (la columna es NULL cuando esta finalizado)
  empleado_vigente BIGINT GENERATED ALWAYS AS (IF(estado = 'VIGENTE', empleado_id, NULL)) STORED,
  UNIQUE KEY uq_contrato_vigente (empleado_vigente),
  KEY ix_contrato_emp (empleado_id),
  CONSTRAINT ck_contrato_rem CHECK (remuneracion > 0),
  CONSTRAINT fk_con_empresa  FOREIGN KEY (empresa_id)  REFERENCES empresa(id),
  CONSTRAINT fk_con_empleado FOREIGN KEY (empleado_id) REFERENCES empleado(id)
) ENGINE=InnoDB;

CREATE TABLE asistencia_empleado (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id  BIGINT       NOT NULL,
  empleado_id BIGINT       NOT NULL,
  fecha       DATE         NOT NULL,
  estado      VARCHAR(12)  NOT NULL,   -- ASISTIO | FALTA | TARDANZA | PERMISO | VACACIONES
  hora_entrada TIME        NULL,
  hora_salida  TIME        NULL,
  observacion VARCHAR(200) NULL,
  registrado_por BIGINT    NULL,
  UNIQUE KEY uq_asist_emp (empleado_id, fecha),
  KEY ix_asist_emp_fecha (empresa_id, fecha),
  CONSTRAINT fk_ae_empresa  FOREIGN KEY (empresa_id)  REFERENCES empresa(id),
  CONSTRAINT fk_ae_empleado FOREIGN KEY (empleado_id) REFERENCES empleado(id)
) ENGINE=InnoDB;

CREATE TABLE ausencia (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id    BIGINT       NOT NULL,
  empleado_id   BIGINT       NOT NULL,
  tipo          VARCHAR(12)  NOT NULL,   -- VACACIONES | LICENCIA | PERMISO
  fecha_inicio  DATE         NOT NULL,
  fecha_fin     DATE         NOT NULL,
  dias          INT          NOT NULL,
  motivo        VARCHAR(200) NULL,
  estado        VARCHAR(10)  NOT NULL DEFAULT 'SOLICITADA',   -- SOLICITADA | APROBADA | RECHAZADA
  resuelto_por  BIGINT       NULL,
  resuelto_en   DATETIME(3)  NULL,
  creado_en     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY ix_ausencia_emp (empleado_id, estado),
  CONSTRAINT ck_ausencia_fechas CHECK (fecha_fin >= fecha_inicio),
  CONSTRAINT fk_aus_empresa  FOREIGN KEY (empresa_id)  REFERENCES empresa(id),
  CONSTRAINT fk_aus_empleado FOREIGN KEY (empleado_id) REFERENCES empleado(id)
) ENGINE=InnoDB;

CREATE TABLE planilla (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id      BIGINT        NOT NULL,
  periodo         CHAR(7)       NOT NULL,   -- AAAA-MM
  estado          VARCHAR(10)   NOT NULL DEFAULT 'BORRADOR',   -- BORRADOR | CERRADA
  total_bruto     DECIMAL(12,2) NOT NULL DEFAULT 0,
  total_descuentos DECIMAL(12,2) NOT NULL DEFAULT 0,
  total_neto      DECIMAL(12,2) NOT NULL DEFAULT 0,
  total_essalud   DECIMAL(12,2) NOT NULL DEFAULT 0,
  empleados       INT           NOT NULL DEFAULT 0,
  creado_en       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_planilla (empresa_id, periodo),
  CONSTRAINT fk_pl_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE planilla_detalle (
  id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
  planilla_id         BIGINT        NOT NULL,
  empleado_id         BIGINT        NOT NULL,
  remuneracion        DECIMAL(10,2) NOT NULL,
  asignacion_familiar DECIMAL(10,2) NOT NULL DEFAULT 0,
  faltas              INT           NOT NULL DEFAULT 0,
  descuento_faltas    DECIMAL(10,2) NOT NULL DEFAULT 0,
  bruto               DECIMAL(10,2) NOT NULL,
  descuento_pension   DECIMAL(10,2) NOT NULL DEFAULT 0,
  neto                DECIMAL(10,2) NOT NULL,
  essalud             DECIMAL(10,2) NOT NULL DEFAULT 0,
  UNIQUE KEY uq_pd (planilla_id, empleado_id),
  CONSTRAINT fk_pd2_planilla FOREIGN KEY (planilla_id) REFERENCES planilla(id) ON DELETE CASCADE,
  CONSTRAINT fk_pd2_empleado FOREIGN KEY (empleado_id) REFERENCES empleado(id)
) ENGINE=InnoDB;

INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('rrhh.read',   'rrhh', 'Ver personal, contratos, asistencia y planillas'),
 ('rrhh.manage', 'rrhh', 'Gestionar personal, contratos, asistencia, ausencias y planillas');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('rrhh.read','rrhh.manage')
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA');
