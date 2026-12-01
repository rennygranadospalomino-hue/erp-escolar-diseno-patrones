-- V10: contabilidad basica (plan de cuentas, asientos de partida doble) y sus permisos.

CREATE TABLE plan_cuenta (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id        BIGINT       NOT NULL,
  codigo            VARCHAR(20)  NOT NULL,
  nombre            VARCHAR(150) NOT NULL,
  tipo              VARCHAR(10)  NOT NULL,   -- ACTIVO | PASIVO | PATRIMONIO | INGRESO | GASTO
  acepta_movimiento TINYINT(1)   NOT NULL DEFAULT 1,
  activo            TINYINT(1)   NOT NULL DEFAULT 1,
  UNIQUE KEY uq_plan_cuenta (empresa_id, codigo),
  CONSTRAINT fk_pc_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE asiento (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id BIGINT       NOT NULL,
  numero     BIGINT       NOT NULL,
  fecha      DATE         NOT NULL,
  glosa      VARCHAR(250) NOT NULL,
  origen     VARCHAR(12)  NOT NULL DEFAULT 'MANUAL',   -- MANUAL | PAGO | CXP | PAGO_PROV
  origen_id  BIGINT       NULL,
  estado     VARCHAR(8)   NOT NULL DEFAULT 'ACTIVO',   -- ACTIVO | ANULADO
  creado_por BIGINT       NULL,
  creado_en  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_asiento_numero (empresa_id, numero),
  UNIQUE KEY uq_asiento_origen (empresa_id, origen, origen_id),
  KEY ix_asiento_fecha (empresa_id, fecha),
  CONSTRAINT fk_asiento_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE asiento_detalle (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  asiento_id BIGINT       NOT NULL,
  cuenta_id  BIGINT       NOT NULL,
  debe       DECIMAL(14,2) NOT NULL DEFAULT 0,
  haber      DECIMAL(14,2) NOT NULL DEFAULT 0,
  glosa      VARCHAR(200) NULL,
  KEY ix_ad_cuenta (cuenta_id),
  CONSTRAINT ck_ad_montos CHECK (debe >= 0 AND haber >= 0 AND (debe = 0 OR haber = 0)),
  CONSTRAINT fk_ad_asiento FOREIGN KEY (asiento_id) REFERENCES asiento(id) ON DELETE CASCADE,
  CONSTRAINT fk_ad_cuenta  FOREIGN KEY (cuenta_id)  REFERENCES plan_cuenta(id)
) ENGINE=InnoDB;

INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('contabilidad.read',   'contabilidad', 'Ver plan de cuentas, asientos, libros y balances'),
 ('contabilidad.manage', 'contabilidad', 'Gestionar plan de cuentas y asientos');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('contabilidad.read','contabilidad.manage')
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'contabilidad.read'
 WHERE r.codigo IN ('TESORERIA','DIRECTOR');
