-- V9: mora e intereses, proveedores y cuentas por pagar, bancos y conciliacion.

CREATE TABLE mora_config (
  empresa_id  BIGINT       NOT NULL PRIMARY KEY,
  tasa_diaria DECIMAL(7,4) NOT NULL DEFAULT 0,   -- porcentaje por dia de atraso (0.1000 = 0.1 % diario)
  dias_gracia INT          NOT NULL DEFAULT 0,
  activo      TINYINT(1)   NOT NULL DEFAULT 0,
  CONSTRAINT fk_mora_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE proveedor (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id   BIGINT       NOT NULL,
  tipo_doc     VARCHAR(12)  NOT NULL DEFAULT 'RUC',
  nro_doc      VARCHAR(20)  NOT NULL,
  razon_social VARCHAR(200) NOT NULL,
  contacto     VARCHAR(120) NULL,
  telefono     VARCHAR(30)  NULL,
  email        VARCHAR(150) NULL,
  direccion    VARCHAR(300) NULL,
  activo       TINYINT(1)   NOT NULL DEFAULT 1,
  creado_en    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_proveedor_doc (empresa_id, tipo_doc, nro_doc),
  CONSTRAINT fk_proveedor_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE banco_cuenta (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id    BIGINT        NOT NULL,
  banco         VARCHAR(60)   NOT NULL,
  numero        VARCHAR(40)   NOT NULL,
  moneda        CHAR(3)       NOT NULL DEFAULT 'PEN',
  saldo_inicial DECIMAL(12,2) NOT NULL DEFAULT 0,
  activo        TINYINT(1)    NOT NULL DEFAULT 1,
  UNIQUE KEY uq_banco_cuenta (empresa_id, banco, numero),
  CONSTRAINT fk_bc_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE banco_movimiento (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id      BIGINT        NOT NULL,
  banco_cuenta_id BIGINT        NOT NULL,
  fecha           DATE          NOT NULL,
  tipo            VARCHAR(8)    NOT NULL,   -- INGRESO | EGRESO
  monto           DECIMAL(12,2) NOT NULL,
  descripcion     VARCHAR(200)  NOT NULL,
  referencia      VARCHAR(60)   NULL,
  conciliado      TINYINT(1)    NOT NULL DEFAULT 0,
  origen          VARCHAR(20)   NOT NULL DEFAULT 'MANUAL',   -- MANUAL | PAGO_PROVEEDOR
  origen_id       BIGINT        NULL,
  creado_por      BIGINT        NULL,
  creado_en       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY ix_bm_cuenta (banco_cuenta_id, fecha),
  CONSTRAINT ck_bm_monto CHECK (monto > 0),
  CONSTRAINT fk_bm_empresa FOREIGN KEY (empresa_id)      REFERENCES empresa(id),
  CONSTRAINT fk_bm_cuenta  FOREIGN KEY (banco_cuenta_id) REFERENCES banco_cuenta(id)
) ENGINE=InnoDB;

CREATE TABLE cuenta_pagar (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id        BIGINT        NOT NULL,
  proveedor_id      BIGINT        NOT NULL,
  documento         VARCHAR(40)   NOT NULL,
  descripcion       VARCHAR(200)  NOT NULL,
  fecha_emision     DATE          NOT NULL,
  fecha_vencimiento DATE          NOT NULL,
  monto             DECIMAL(12,2) NOT NULL,
  monto_pagado      DECIMAL(12,2) NOT NULL DEFAULT 0,
  estado            VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',   -- PENDIENTE | PARCIAL | PAGADA | ANULADA
  creado_en         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_cp_documento (empresa_id, proveedor_id, documento),
  KEY ix_cp_estado (empresa_id, estado, fecha_vencimiento),
  CONSTRAINT ck_cp_montos CHECK (monto > 0 AND monto_pagado >= 0 AND monto_pagado <= monto),
  CONSTRAINT fk_cp_empresa   FOREIGN KEY (empresa_id)   REFERENCES empresa(id),
  CONSTRAINT fk_cp_proveedor FOREIGN KEY (proveedor_id) REFERENCES proveedor(id)
) ENGINE=InnoDB;

CREATE TABLE pago_proveedor (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id       BIGINT        NOT NULL,
  cuenta_pagar_id  BIGINT        NOT NULL,
  fecha            DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  monto            DECIMAL(12,2) NOT NULL,
  medio            VARCHAR(15)   NOT NULL,
  referencia       VARCHAR(60)   NULL,
  banco_cuenta_id  BIGINT        NULL,
  registrado_por   BIGINT        NULL,
  CONSTRAINT ck_pp_monto CHECK (monto > 0),
  CONSTRAINT fk_pp_empresa FOREIGN KEY (empresa_id)      REFERENCES empresa(id),
  CONSTRAINT fk_pp_cp      FOREIGN KEY (cuenta_pagar_id) REFERENCES cuenta_pagar(id),
  CONSTRAINT fk_pp_banco   FOREIGN KEY (banco_cuenta_id) REFERENCES banco_cuenta(id)
) ENGINE=InnoDB;
