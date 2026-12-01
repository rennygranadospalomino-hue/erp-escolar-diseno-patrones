-- V5: finanzas (conceptos de cobro, cuotas), cobranza (pagos con recibo) y caja.

CREATE TABLE concepto_pago (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id    BIGINT        NOT NULL,
  codigo        VARCHAR(20)   NOT NULL,
  nombre        VARCHAR(100)  NOT NULL,
  tipo          VARCHAR(12)   NOT NULL DEFAULT 'OTRO',   -- MATRICULA | PENSION | OTRO
  monto_defecto DECIMAL(10,2) NOT NULL DEFAULT 0,
  activo        TINYINT(1)    NOT NULL DEFAULT 1,
  UNIQUE KEY uq_concepto (empresa_id, codigo),
  CONSTRAINT fk_concepto_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE cuota (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id        BIGINT        NOT NULL,
  matricula_id      BIGINT        NOT NULL,
  alumno_id         BIGINT        NOT NULL,
  concepto_id       BIGINT        NOT NULL,
  nro               INT           NOT NULL DEFAULT 1,
  descripcion       VARCHAR(150)  NOT NULL,
  fecha_vencimiento DATE          NOT NULL,
  monto             DECIMAL(10,2) NOT NULL,
  descuento         DECIMAL(10,2) NOT NULL DEFAULT 0,
  motivo_descuento  VARCHAR(200)  NULL,
  monto_pagado      DECIMAL(10,2) NOT NULL DEFAULT 0,
  estado            VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',  -- PENDIENTE | PARCIAL | PAGADA | ANULADA
  creado_en         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_cuota (matricula_id, concepto_id, nro),
  KEY ix_cuota_alumno (alumno_id, estado),
  KEY ix_cuota_venc (empresa_id, estado, fecha_vencimiento),
  CONSTRAINT ck_cuota_montos CHECK (monto >= 0 AND descuento >= 0 AND descuento <= monto AND monto_pagado >= 0),
  CONSTRAINT fk_cuota_empresa   FOREIGN KEY (empresa_id)   REFERENCES empresa(id),
  CONSTRAINT fk_cuota_matricula FOREIGN KEY (matricula_id) REFERENCES matricula(id),
  CONSTRAINT fk_cuota_alumno    FOREIGN KEY (alumno_id)    REFERENCES alumno(id),
  CONSTRAINT fk_cuota_concepto  FOREIGN KEY (concepto_id)  REFERENCES concepto_pago(id)
) ENGINE=InnoDB;

CREATE TABLE caja (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id     BIGINT        NOT NULL,
  sucursal_id    BIGINT        NOT NULL,
  usuario_id     BIGINT        NOT NULL,
  apertura       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  monto_inicial  DECIMAL(10,2) NOT NULL DEFAULT 0,
  cierre         DATETIME(3)   NULL,
  monto_esperado DECIMAL(10,2) NULL,
  monto_contado  DECIMAL(10,2) NULL,
  diferencia     DECIMAL(10,2) NULL,
  estado         VARCHAR(10)   NOT NULL DEFAULT 'ABIERTA',   -- ABIERTA | CERRADA
  -- una sola caja abierta por usuario (la columna es NULL cuando esta cerrada)
  usuario_abierta BIGINT GENERATED ALWAYS AS (IF(estado = 'ABIERTA', usuario_id, NULL)) STORED,
  UNIQUE KEY uq_caja_abierta (usuario_abierta),
  KEY ix_caja_empresa (empresa_id, estado),
  CONSTRAINT fk_caja_empresa  FOREIGN KEY (empresa_id)  REFERENCES empresa(id),
  CONSTRAINT fk_caja_sucursal FOREIGN KEY (sucursal_id) REFERENCES sucursal(id),
  CONSTRAINT fk_caja_usuario  FOREIGN KEY (usuario_id)  REFERENCES usuario(id)
) ENGINE=InnoDB;

CREATE TABLE correlativo (
  empresa_id BIGINT      NOT NULL,
  tipo       VARCHAR(20) NOT NULL,
  ultimo     BIGINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (empresa_id, tipo),
  CONSTRAINT fk_correlativo_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE pago (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id        BIGINT        NOT NULL,
  alumno_id         BIGINT        NOT NULL,
  caja_id           BIGINT        NULL,
  sucursal_id       BIGINT        NULL,
  numero            VARCHAR(20)   NOT NULL,
  fecha             DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  medio             VARCHAR(15)   NOT NULL,   -- EFECTIVO | TARJETA | YAPE | PLIN | TRANSFERENCIA | DEPOSITO
  referencia        VARCHAR(60)   NULL,
  monto_total       DECIMAL(10,2) NOT NULL,
  estado            VARCHAR(10)   NOT NULL DEFAULT 'ACTIVO',   -- ACTIVO | ANULADO
  motivo_anulacion  VARCHAR(200)  NULL,
  anulado_por       BIGINT        NULL,
  anulado_en        DATETIME(3)   NULL,
  registrado_por    BIGINT        NULL,
  UNIQUE KEY uq_pago_numero (empresa_id, numero),
  KEY ix_pago_alumno (alumno_id),
  KEY ix_pago_fecha (empresa_id, fecha),
  KEY ix_pago_caja (caja_id),
  CONSTRAINT fk_pago_empresa  FOREIGN KEY (empresa_id)  REFERENCES empresa(id),
  CONSTRAINT fk_pago_alumno   FOREIGN KEY (alumno_id)   REFERENCES alumno(id),
  CONSTRAINT fk_pago_caja     FOREIGN KEY (caja_id)     REFERENCES caja(id),
  CONSTRAINT fk_pago_sucursal FOREIGN KEY (sucursal_id) REFERENCES sucursal(id)
) ENGINE=InnoDB;

CREATE TABLE pago_detalle (
  id       BIGINT AUTO_INCREMENT PRIMARY KEY,
  pago_id  BIGINT        NOT NULL,
  cuota_id BIGINT        NOT NULL,
  monto    DECIMAL(10,2) NOT NULL,
  CONSTRAINT ck_pago_det CHECK (monto > 0),
  CONSTRAINT fk_pd_pago  FOREIGN KEY (pago_id)  REFERENCES pago(id),
  CONSTRAINT fk_pd_cuota FOREIGN KEY (cuota_id) REFERENCES cuota(id)
) ENGINE=InnoDB;

-- Permisos
INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('finanzas.read',   'finanzas', 'Ver cuotas, estados de cuenta, pagos y morosidad'),
 ('finanzas.manage', 'finanzas', 'Gestionar conceptos, generar cuotas, descuentos y anulaciones'),
 ('caja.manage',     'finanzas', 'Cobrar y operar la caja');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('finanzas.read','finanzas.manage','caja.manage')
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','TESORERIA');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('finanzas.read','caja.manage')
 WHERE r.codigo = 'SECRETARIA';

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'finanzas.read'
 WHERE r.codigo = 'DIRECTOR';

-- Tesoreria tambien necesita ver alumnos y matriculas para cobrar
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('alumnos.read','matricula.read','academico.read')
 WHERE r.codigo = 'TESORERIA';
