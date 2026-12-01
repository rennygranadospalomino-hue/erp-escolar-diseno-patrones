-- V1: Núcleo multiempresa / multisucursal, seguridad (RBAC) y auditoría.
-- Convención: tablas de negocio con empresa_id, auditoría de fila y borrado lógico (activo).

CREATE TABLE empresa (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  ruc             VARCHAR(20)  NOT NULL,
  razon_social    VARCHAR(200) NOT NULL,
  nombre_comercial VARCHAR(200) NULL,
  direccion       VARCHAR(300) NULL,
  telefono        VARCHAR(30)  NULL,
  email           VARCHAR(150) NULL,
  logo_url        VARCHAR(300) NULL,
  moneda          CHAR(3)      NOT NULL DEFAULT 'PEN',
  zona_horaria    VARCHAR(60)  NOT NULL DEFAULT 'America/Lima',
  activo          TINYINT(1)   NOT NULL DEFAULT 1,
  creado_en       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en   DATETIME(3)  NULL,
  UNIQUE KEY uq_empresa_ruc (ruc)
) ENGINE=InnoDB;

CREATE TABLE sucursal (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id   BIGINT       NOT NULL,
  codigo       VARCHAR(20)  NOT NULL,
  nombre       VARCHAR(150) NOT NULL,
  direccion    VARCHAR(300) NULL,
  telefono     VARCHAR(30)  NULL,
  es_principal TINYINT(1)   NOT NULL DEFAULT 0,
  activo       TINYINT(1)   NOT NULL DEFAULT 1,
  creado_en    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en DATETIME(3) NULL,
  UNIQUE KEY uq_sucursal_codigo (empresa_id, codigo),
  CONSTRAINT fk_sucursal_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE permiso (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  codigo      VARCHAR(80)  NOT NULL,
  modulo      VARCHAR(40)  NOT NULL,
  descripcion VARCHAR(200) NOT NULL,
  UNIQUE KEY uq_permiso_codigo (codigo)
) ENGINE=InnoDB;

-- empresa_id NULL = rol del sistema (disponible para todas las empresas)
CREATE TABLE rol (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id  BIGINT       NULL,
  codigo      VARCHAR(50)  NOT NULL,
  nombre      VARCHAR(100) NOT NULL,
  es_sistema  TINYINT(1)   NOT NULL DEFAULT 0,
  activo      TINYINT(1)   NOT NULL DEFAULT 1,
  UNIQUE KEY uq_rol_codigo (empresa_id, codigo),
  CONSTRAINT fk_rol_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE rol_permiso (
  rol_id     BIGINT NOT NULL,
  permiso_id BIGINT NOT NULL,
  PRIMARY KEY (rol_id, permiso_id),
  CONSTRAINT fk_rp_rol     FOREIGN KEY (rol_id)     REFERENCES rol(id),
  CONSTRAINT fk_rp_permiso FOREIGN KEY (permiso_id) REFERENCES permiso(id)
) ENGINE=InnoDB;

-- empresa_id NULL = superadministrador de la plataforma SaaS
CREATE TABLE usuario (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id     BIGINT       NULL,
  username       VARCHAR(60)  NOT NULL,
  email          VARCHAR(150) NOT NULL,
  password_hash  VARCHAR(100) NOT NULL,
  nombres        VARCHAR(120) NOT NULL,
  apellidos      VARCHAR(120) NOT NULL,
  activo         TINYINT(1)   NOT NULL DEFAULT 1,
  intentos_fallidos INT       NOT NULL DEFAULT 0,
  bloqueado_hasta DATETIME(3) NULL,
  ultimo_acceso  DATETIME(3)  NULL,
  creado_en      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en  DATETIME(3)  NULL,
  UNIQUE KEY uq_usuario_username (username),
  UNIQUE KEY uq_usuario_email (email),
  KEY ix_usuario_empresa (empresa_id),
  CONSTRAINT fk_usuario_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE usuario_rol (
  usuario_id BIGINT NOT NULL,
  rol_id     BIGINT NOT NULL,
  PRIMARY KEY (usuario_id, rol_id),
  CONSTRAINT fk_ur_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id),
  CONSTRAINT fk_ur_rol     FOREIGN KEY (rol_id)     REFERENCES rol(id)
) ENGINE=InnoDB;

CREATE TABLE usuario_sucursal (
  usuario_id  BIGINT NOT NULL,
  sucursal_id BIGINT NOT NULL,
  PRIMARY KEY (usuario_id, sucursal_id),
  CONSTRAINT fk_us_usuario  FOREIGN KEY (usuario_id)  REFERENCES usuario(id),
  CONSTRAINT fk_us_sucursal FOREIGN KEY (sucursal_id) REFERENCES sucursal(id)
) ENGINE=InnoDB;

CREATE TABLE refresh_token (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  usuario_id BIGINT       NOT NULL,
  token_hash CHAR(64)     NOT NULL,
  expira_en  DATETIME(3)  NOT NULL,
  revocado   TINYINT(1)   NOT NULL DEFAULT 0,
  creado_en  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_refresh_hash (token_hash),
  CONSTRAINT fk_rt_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id)
) ENGINE=InnoDB;

CREATE TABLE auditoria (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id  BIGINT       NULL,
  usuario_id  BIGINT       NULL,
  accion      VARCHAR(40)  NOT NULL,
  entidad     VARCHAR(80)  NOT NULL,
  entidad_id  VARCHAR(40)  NULL,
  detalle     JSON         NULL,
  ip          VARCHAR(45)  NULL,
  fecha       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY ix_auditoria_empresa_fecha (empresa_id, fecha),
  KEY ix_auditoria_entidad (entidad, entidad_id)
) ENGINE=InnoDB;

-- Permisos iniciales del núcleo
INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('empresas.read',     'core', 'Ver empresas'),
 ('empresas.manage',   'core', 'Crear y editar empresas'),
 ('sucursales.read',   'core', 'Ver sucursales'),
 ('sucursales.manage', 'core', 'Crear y editar sucursales'),
 ('usuarios.read',     'core', 'Ver usuarios'),
 ('usuarios.manage',   'core', 'Crear y editar usuarios'),
 ('roles.manage',      'core', 'Gestionar roles y permisos'),
 ('auditoria.read',    'core', 'Consultar auditoría');

-- Roles del sistema
INSERT INTO rol (empresa_id, codigo, nombre, es_sistema) VALUES
 (NULL, 'SUPERADMIN',   'Superadministrador de plataforma', 1),
 (NULL, 'ADMIN_EMPRESA','Administrador de empresa',         1),
 (NULL, 'DIRECTOR',     'Director',                         1),
 (NULL, 'SECRETARIA',   'Secretaría',                       1),
 (NULL, 'DOCENTE',      'Docente',                          1),
 (NULL, 'TESORERIA',    'Tesorería',                        1);

-- SUPERADMIN y ADMIN_EMPRESA reciben todos los permisos del núcleo
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r CROSS JOIN permiso p
WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA');
