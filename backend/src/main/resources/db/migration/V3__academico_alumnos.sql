-- V3: base académica (años, niveles, grados, secciones, cursos) y alumnos / apoderados.

CREATE TABLE anio_escolar (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id    BIGINT       NOT NULL,
  anio          SMALLINT     NOT NULL,
  nombre        VARCHAR(80)  NOT NULL,
  fecha_inicio  DATE         NOT NULL,
  fecha_fin     DATE         NOT NULL,
  estado        VARCHAR(12)  NOT NULL DEFAULT 'PLANIFICADO',  -- PLANIFICADO | ACTIVO | CERRADO
  creado_en     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en DATETIME(3)  NULL,
  UNIQUE KEY uq_anio (empresa_id, anio),
  CONSTRAINT fk_anio_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE nivel (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id BIGINT      NOT NULL,
  codigo     VARCHAR(20) NOT NULL,
  nombre     VARCHAR(80) NOT NULL,
  orden      INT         NOT NULL DEFAULT 0,
  activo     TINYINT(1)  NOT NULL DEFAULT 1,
  UNIQUE KEY uq_nivel (empresa_id, codigo),
  CONSTRAINT fk_nivel_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE grado (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id BIGINT      NOT NULL,
  nivel_id   BIGINT      NOT NULL,
  nombre     VARCHAR(80) NOT NULL,
  orden      INT         NOT NULL DEFAULT 0,
  activo     TINYINT(1)  NOT NULL DEFAULT 1,
  UNIQUE KEY uq_grado (nivel_id, nombre),
  CONSTRAINT fk_grado_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id),
  CONSTRAINT fk_grado_nivel   FOREIGN KEY (nivel_id)   REFERENCES nivel(id)
) ENGINE=InnoDB;

CREATE TABLE seccion (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id      BIGINT      NOT NULL,
  anio_escolar_id BIGINT      NOT NULL,
  sucursal_id     BIGINT      NOT NULL,
  grado_id        BIGINT      NOT NULL,
  nombre          VARCHAR(20) NOT NULL,
  capacidad       INT         NOT NULL DEFAULT 30,
  turno           VARCHAR(12) NOT NULL DEFAULT 'MANANA',   -- MANANA | TARDE | NOCHE
  activo          TINYINT(1)  NOT NULL DEFAULT 1,
  UNIQUE KEY uq_seccion (anio_escolar_id, sucursal_id, grado_id, nombre),
  CONSTRAINT fk_seccion_empresa  FOREIGN KEY (empresa_id)      REFERENCES empresa(id),
  CONSTRAINT fk_seccion_anio     FOREIGN KEY (anio_escolar_id) REFERENCES anio_escolar(id),
  CONSTRAINT fk_seccion_sucursal FOREIGN KEY (sucursal_id)     REFERENCES sucursal(id),
  CONSTRAINT fk_seccion_grado    FOREIGN KEY (grado_id)        REFERENCES grado(id)
) ENGINE=InnoDB;

CREATE TABLE curso (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id BIGINT       NOT NULL,
  codigo     VARCHAR(20)  NOT NULL,
  nombre     VARCHAR(120) NOT NULL,
  activo     TINYINT(1)   NOT NULL DEFAULT 1,
  UNIQUE KEY uq_curso (empresa_id, codigo),
  CONSTRAINT fk_curso_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE alumno (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id       BIGINT       NOT NULL,
  codigo           VARCHAR(20)  NULL,
  tipo_doc         VARCHAR(12)  NOT NULL,                 -- DNI | CE | PASAPORTE | PTP | OTRO
  nro_doc          VARCHAR(20)  NOT NULL,
  nombres          VARCHAR(120) NOT NULL,
  apellido_paterno VARCHAR(80)  NOT NULL,
  apellido_materno VARCHAR(80)  NULL,
  fecha_nacimiento DATE         NOT NULL,
  sexo             CHAR(1)      NOT NULL,                 -- M | F
  direccion        VARCHAR(300) NULL,
  email            VARCHAR(150) NULL,
  telefono         VARCHAR(30)  NULL,
  estado           VARCHAR(12)  NOT NULL DEFAULT 'ACTIVO', -- ACTIVO | RETIRADO | EGRESADO | INACTIVO
  creado_en        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en    DATETIME(3)  NULL,
  UNIQUE KEY uq_alumno_doc (empresa_id, tipo_doc, nro_doc),
  UNIQUE KEY uq_alumno_codigo (empresa_id, codigo),
  KEY ix_alumno_nombre (empresa_id, apellido_paterno, nombres),
  CONSTRAINT fk_alumno_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE apoderado (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id       BIGINT       NOT NULL,
  tipo_doc         VARCHAR(12)  NOT NULL,
  nro_doc          VARCHAR(20)  NOT NULL,
  nombres          VARCHAR(120) NOT NULL,
  apellido_paterno VARCHAR(80)  NOT NULL,
  apellido_materno VARCHAR(80)  NULL,
  telefono         VARCHAR(30)  NULL,
  email            VARCHAR(150) NULL,
  direccion        VARCHAR(300) NULL,
  ocupacion        VARCHAR(120) NULL,
  activo           TINYINT(1)   NOT NULL DEFAULT 1,
  creado_en        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en    DATETIME(3)  NULL,
  UNIQUE KEY uq_apoderado_doc (empresa_id, tipo_doc, nro_doc),
  KEY ix_apoderado_nombre (empresa_id, apellido_paterno, nombres),
  CONSTRAINT fk_apoderado_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE alumno_apoderado (
  alumno_id           BIGINT      NOT NULL,
  apoderado_id        BIGINT      NOT NULL,
  parentesco          VARCHAR(20) NOT NULL,   -- PADRE | MADRE | TUTOR | ABUELO | TIO | HERMANO | OTRO
  es_principal        TINYINT(1)  NOT NULL DEFAULT 0,
  es_responsable_pago TINYINT(1)  NOT NULL DEFAULT 0,
  PRIMARY KEY (alumno_id, apoderado_id),
  CONSTRAINT fk_aa_alumno    FOREIGN KEY (alumno_id)    REFERENCES alumno(id),
  CONSTRAINT fk_aa_apoderado FOREIGN KEY (apoderado_id) REFERENCES apoderado(id)
) ENGINE=InnoDB;

-- Permisos
INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('academico.read',   'academico', 'Ver años, niveles, grados, secciones y cursos'),
 ('academico.manage', 'academico', 'Gestionar años, niveles, grados, secciones y cursos'),
 ('alumnos.read',     'alumnos',   'Ver alumnos y apoderados'),
 ('alumnos.manage',   'alumnos',   'Gestionar alumnos y apoderados');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('academico.read','academico.manage','alumnos.read','alumnos.manage')
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','SECRETARIA');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('academico.read','alumnos.read')
 WHERE r.codigo IN ('DIRECTOR','DOCENTE');
