-- V14: SaaS - planes, limites, funciones por plan, suscripciones, facturacion recurrente y marca por colegio.
-- Los precios de los planes son valores iniciales de ejemplo: ajustarlos desde la tabla `plan` antes de vender.

CREATE TABLE plan (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  codigo         VARCHAR(30)   NOT NULL,
  nombre         VARCHAR(80)   NOT NULL,
  descripcion    VARCHAR(300)  NULL,
  precio_mensual DECIMAL(10,2) NOT NULL DEFAULT 0,
  max_alumnos    INT NULL,   -- NULL = sin limite
  max_sedes      INT NULL,
  max_usuarios   INT NULL,
  orden          INT NOT NULL DEFAULT 0,
  activo         TINYINT(1) NOT NULL DEFAULT 1,
  UNIQUE KEY uq_plan_codigo (codigo)
) ENGINE=InnoDB;

-- Modulos (ACADEMICO, FINANZAS, ADMISION, CONTABILIDAD, RRHH, COMUNICACIONES, IA) y funciones (MARCA_BLANCA, SUBDOMINIO)
CREATE TABLE plan_funcion (
  plan_id BIGINT      NOT NULL,
  funcion VARCHAR(40) NOT NULL,
  PRIMARY KEY (plan_id, funcion),
  CONSTRAINT fk_plan_funcion_plan FOREIGN KEY (plan_id) REFERENCES plan(id)
) ENGINE=InnoDB;

CREATE TABLE suscripcion (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id        BIGINT        NOT NULL,
  plan_id           BIGINT        NOT NULL,
  estado            VARCHAR(12)   NOT NULL DEFAULT 'TRIAL',
  ciclo             VARCHAR(8)    NOT NULL DEFAULT 'MENSUAL',
  precio            DECIMAL(10,2) NOT NULL DEFAULT 0,
  inicio            DATE          NOT NULL,
  fin_prueba        DATE          NULL,
  proximo_cobro     DATE          NULL,   -- NULL = sin cobro recurrente (cortesia)
  motivo_suspension VARCHAR(200)  NULL,
  suspendida_en     DATETIME(3)   NULL,
  creado_en         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en     DATETIME(3)   NULL,
  UNIQUE KEY uq_suscripcion_empresa (empresa_id),
  CONSTRAINT ck_suscripcion_estado CHECK (estado IN ('TRIAL','ACTIVA','SUSPENDIDA','CANCELADA')),
  CONSTRAINT ck_suscripcion_ciclo  CHECK (ciclo IN ('MENSUAL','ANUAL')),
  CONSTRAINT fk_suscripcion_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id),
  CONSTRAINT fk_suscripcion_plan    FOREIGN KEY (plan_id)    REFERENCES plan(id)
) ENGINE=InnoDB;

CREATE TABLE suscripcion_factura (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id    BIGINT        NOT NULL,
  suscripcion_id BIGINT       NOT NULL,
  plan_id       BIGINT        NOT NULL,
  periodo_desde DATE          NOT NULL,
  periodo_hasta DATE          NOT NULL,
  monto         DECIMAL(10,2) NOT NULL,
  estado        VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',
  vence         DATE          NOT NULL,
  pagada_en     DATETIME(3)   NULL,
  medio         VARCHAR(20)   NULL,
  referencia    VARCHAR(100)  NULL,
  creado_en     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_sfactura_periodo (suscripcion_id, periodo_desde),
  KEY ix_sfactura_empresa (empresa_id, estado),
  CONSTRAINT ck_sfactura_estado CHECK (estado IN ('PENDIENTE','PAGADA','ANULADA')),
  CONSTRAINT fk_sfactura_empresa FOREIGN KEY (empresa_id)     REFERENCES empresa(id),
  CONSTRAINT fk_sfactura_susc    FOREIGN KEY (suscripcion_id) REFERENCES suscripcion(id),
  CONSTRAINT fk_sfactura_plan    FOREIGN KEY (plan_id)        REFERENCES plan(id)
) ENGINE=InnoDB;

-- Marca blanca basica y subdominio por colegio
ALTER TABLE empresa
  ADD COLUMN subdominio     VARCHAR(40) NULL,
  ADD COLUMN color_primario VARCHAR(7)  NULL,
  ADD COLUMN nombre_app     VARCHAR(80) NULL,
  ADD UNIQUE KEY uq_empresa_subdominio (subdominio);

INSERT INTO plan (codigo, nombre, descripcion, precio_mensual, max_alumnos, max_sedes, max_usuarios, orden) VALUES
 ('BASICO',     'Basico',     'Academico y finanzas para un colegio pequeno', 99.00, 300, 1, 15, 1),
 ('PRO',        'Pro',        'Todos los modulos para colegios en crecimiento', 249.00, 2000, 5, 100, 2),
 ('ENTERPRISE', 'Enterprise', 'Sin limites, marca blanca y subdominio propio', 599.00, NULL, NULL, NULL, 3);

INSERT INTO plan_funcion (plan_id, funcion)
SELECT p.id, f.funcion FROM plan p JOIN (
  SELECT 'BASICO' c, 'ACADEMICO' funcion UNION ALL SELECT 'BASICO', 'FINANZAS'
  UNION ALL SELECT 'PRO', 'ACADEMICO' UNION ALL SELECT 'PRO', 'FINANZAS' UNION ALL SELECT 'PRO', 'ADMISION'
  UNION ALL SELECT 'PRO', 'CONTABILIDAD' UNION ALL SELECT 'PRO', 'RRHH' UNION ALL SELECT 'PRO', 'COMUNICACIONES' UNION ALL SELECT 'PRO', 'IA'
  UNION ALL SELECT 'ENTERPRISE', 'ACADEMICO' UNION ALL SELECT 'ENTERPRISE', 'FINANZAS' UNION ALL SELECT 'ENTERPRISE', 'ADMISION'
  UNION ALL SELECT 'ENTERPRISE', 'CONTABILIDAD' UNION ALL SELECT 'ENTERPRISE', 'RRHH' UNION ALL SELECT 'ENTERPRISE', 'COMUNICACIONES'
  UNION ALL SELECT 'ENTERPRISE', 'IA' UNION ALL SELECT 'ENTERPRISE', 'MARCA_BLANCA' UNION ALL SELECT 'ENTERPRISE', 'SUBDOMINIO'
) f ON f.c = p.codigo;

-- Colegios que ya existian: suscripcion ACTIVA sin limites ni cobro (cortesia), para no cortarles el servicio
INSERT INTO suscripcion (empresa_id, plan_id, estado, ciclo, precio, inicio, proximo_cobro)
SELECT e.id, (SELECT id FROM plan WHERE codigo = 'ENTERPRISE'), 'ACTIVA', 'MENSUAL', 0, CURRENT_DATE, NULL FROM empresa e;

INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('saas.manage',      'saas', 'Gestionar planes, suscripciones, facturas y metricas de la plataforma'),
 ('suscripcion.read', 'saas', 'Ver el plan, el uso y las facturas del propio colegio');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'saas.manage' WHERE r.codigo = 'SUPERADMIN';
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'suscripcion.read' WHERE r.codigo IN ('ADMIN_EMPRESA','DIRECTOR');
