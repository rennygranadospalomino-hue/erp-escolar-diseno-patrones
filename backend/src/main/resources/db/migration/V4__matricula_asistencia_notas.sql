-- V4: matrícula, periodos de evaluación, asignación de cursos a secciones, asistencia y notas.

CREATE TABLE matricula (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id      BIGINT       NOT NULL,
  anio_escolar_id BIGINT       NOT NULL,
  alumno_id       BIGINT       NOT NULL,
  seccion_id      BIGINT       NOT NULL,
  fecha           DATE         NOT NULL,
  estado          VARCHAR(12)  NOT NULL DEFAULT 'MATRICULADO',  -- MATRICULADO | RETIRADO | TRASLADADO
  observaciones   VARCHAR(300) NULL,
  creado_en       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en   DATETIME(3)  NULL,
  UNIQUE KEY uq_matricula_alumno_anio (anio_escolar_id, alumno_id),
  KEY ix_matricula_seccion (seccion_id, estado),
  CONSTRAINT fk_matricula_empresa FOREIGN KEY (empresa_id)      REFERENCES empresa(id),
  CONSTRAINT fk_matricula_anio    FOREIGN KEY (anio_escolar_id) REFERENCES anio_escolar(id),
  CONSTRAINT fk_matricula_alumno  FOREIGN KEY (alumno_id)       REFERENCES alumno(id),
  CONSTRAINT fk_matricula_seccion FOREIGN KEY (seccion_id)      REFERENCES seccion(id)
) ENGINE=InnoDB;

CREATE TABLE periodo (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id      BIGINT      NOT NULL,
  anio_escolar_id BIGINT      NOT NULL,
  nombre          VARCHAR(40) NOT NULL,
  orden           INT         NOT NULL,
  fecha_inicio    DATE        NOT NULL,
  fecha_fin       DATE        NOT NULL,
  estado          VARCHAR(10) NOT NULL DEFAULT 'ABIERTO',   -- ABIERTO | CERRADO
  UNIQUE KEY uq_periodo (anio_escolar_id, orden),
  CONSTRAINT fk_periodo_empresa FOREIGN KEY (empresa_id)      REFERENCES empresa(id),
  CONSTRAINT fk_periodo_anio    FOREIGN KEY (anio_escolar_id) REFERENCES anio_escolar(id)
) ENGINE=InnoDB;

-- Curso dictado en una sección (y su docente, que por ahora es un usuario con rol DOCENTE)
CREATE TABLE curso_seccion (
  id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id         BIGINT NOT NULL,
  seccion_id         BIGINT NOT NULL,
  curso_id           BIGINT NOT NULL,
  docente_usuario_id BIGINT NULL,
  UNIQUE KEY uq_curso_seccion (seccion_id, curso_id),
  KEY ix_cs_docente (docente_usuario_id),
  CONSTRAINT fk_cs_empresa FOREIGN KEY (empresa_id)         REFERENCES empresa(id),
  CONSTRAINT fk_cs_seccion FOREIGN KEY (seccion_id)         REFERENCES seccion(id),
  CONSTRAINT fk_cs_curso   FOREIGN KEY (curso_id)           REFERENCES curso(id),
  CONSTRAINT fk_cs_docente FOREIGN KEY (docente_usuario_id) REFERENCES usuario(id)
) ENGINE=InnoDB;

CREATE TABLE asistencia (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id     BIGINT       NOT NULL,
  matricula_id   BIGINT       NOT NULL,
  fecha          DATE         NOT NULL,
  estado         VARCHAR(12)  NOT NULL,   -- ASISTIO | FALTA | TARDANZA | JUSTIFICADO
  observacion    VARCHAR(200) NULL,
  registrado_por BIGINT       NULL,
  registrado_en  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_asistencia (matricula_id, fecha),
  KEY ix_asistencia_fecha (empresa_id, fecha),
  CONSTRAINT fk_asistencia_empresa   FOREIGN KEY (empresa_id)   REFERENCES empresa(id),
  CONSTRAINT fk_asistencia_matricula FOREIGN KEY (matricula_id) REFERENCES matricula(id)
) ENGINE=InnoDB;

-- Nota del periodo por curso (escala vigesimal 0-20)
CREATE TABLE nota (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id       BIGINT       NOT NULL,
  matricula_id     BIGINT       NOT NULL,
  curso_seccion_id BIGINT       NOT NULL,
  periodo_id       BIGINT       NOT NULL,
  nota             DECIMAL(4,2) NOT NULL,
  registrado_por   BIGINT       NULL,
  registrado_en    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en    DATETIME(3)  NULL,
  UNIQUE KEY uq_nota (matricula_id, curso_seccion_id, periodo_id),
  CONSTRAINT ck_nota_rango CHECK (nota BETWEEN 0 AND 20),
  CONSTRAINT fk_nota_empresa   FOREIGN KEY (empresa_id)       REFERENCES empresa(id),
  CONSTRAINT fk_nota_matricula FOREIGN KEY (matricula_id)     REFERENCES matricula(id),
  CONSTRAINT fk_nota_cs        FOREIGN KEY (curso_seccion_id) REFERENCES curso_seccion(id),
  CONSTRAINT fk_nota_periodo   FOREIGN KEY (periodo_id)       REFERENCES periodo(id)
) ENGINE=InnoDB;

-- Permisos
INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('matricula.read',   'matricula',  'Ver matriculas y vacantes'),
 ('matricula.manage', 'matricula',  'Matricular, retirar y trasladar alumnos'),
 ('asistencia.read',  'asistencia', 'Ver asistencia'),
 ('asistencia.manage','asistencia', 'Registrar asistencia'),
 ('notas.read',       'notas',      'Ver notas y libretas'),
 ('notas.manage',     'notas',      'Registrar notas');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p
  ON p.codigo IN ('matricula.read','matricula.manage','asistencia.read','asistencia.manage','notas.read','notas.manage')
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p
  ON p.codigo IN ('matricula.read','matricula.manage','asistencia.read','notas.read')
 WHERE r.codigo = 'SECRETARIA';

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p
  ON p.codigo IN ('matricula.read','asistencia.read','notas.read')
 WHERE r.codigo = 'DIRECTOR';

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p
  ON p.codigo IN ('matricula.read','asistencia.read','asistencia.manage','notas.read','notas.manage')
 WHERE r.codigo = 'DOCENTE';
