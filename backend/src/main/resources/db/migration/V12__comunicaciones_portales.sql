-- V12: comunicaciones (comunicados, agenda, mensajeria interna, cola de notificaciones) y portales de apoderados/alumnos.

-- Vinculo usuario <-> apoderado / alumno (acceso a los portales)
ALTER TABLE apoderado ADD COLUMN usuario_id BIGINT NULL,
  ADD UNIQUE KEY uq_apoderado_usuario (usuario_id),
  ADD CONSTRAINT fk_apoderado_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id);
ALTER TABLE alumno ADD COLUMN usuario_id BIGINT NULL,
  ADD UNIQUE KEY uq_alumno_usuario (usuario_id),
  ADD CONSTRAINT fk_alumno_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id);

CREATE TABLE comunicado (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id   BIGINT        NOT NULL,
  titulo       VARCHAR(150)  NOT NULL,
  cuerpo       TEXT          NOT NULL,
  audiencia    VARCHAR(12)   NOT NULL,   -- TODOS | APODERADOS | ALUMNOS | DOCENTES | PERSONAL | NIVEL | GRADO | SECCION
  nivel_id     BIGINT        NULL,
  grado_id     BIGINT        NULL,
  seccion_id   BIGINT        NULL,
  por_correo   TINYINT(1)    NOT NULL DEFAULT 0,
  por_whatsapp TINYINT(1)    NOT NULL DEFAULT 0,
  por_sms      TINYINT(1)    NOT NULL DEFAULT 0,
  estado       VARCHAR(10)   NOT NULL DEFAULT 'BORRADOR',   -- BORRADOR | PUBLICADO | ARCHIVADO
  publicado_en DATETIME(3)   NULL,
  creado_por   BIGINT        NULL,
  creado_en    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY ix_comunicado (empresa_id, estado, publicado_en),
  CONSTRAINT fk_comunicado_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE comunicado_lectura (
  comunicado_id BIGINT      NOT NULL,
  usuario_id    BIGINT      NOT NULL,
  leido_en      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (comunicado_id, usuario_id),
  CONSTRAINT fk_cl_comunicado FOREIGN KEY (comunicado_id) REFERENCES comunicado(id) ON DELETE CASCADE,
  CONSTRAINT fk_cl_usuario    FOREIGN KEY (usuario_id)    REFERENCES usuario(id)
) ENGINE=InnoDB;

CREATE TABLE agenda_evento (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id   BIGINT        NOT NULL,
  titulo       VARCHAR(150)  NOT NULL,
  descripcion  VARCHAR(500)  NULL,
  fecha_inicio DATE          NOT NULL,
  fecha_fin    DATE          NOT NULL,
  hora         TIME          NULL,
  lugar        VARCHAR(120)  NULL,
  audiencia    VARCHAR(12)   NOT NULL DEFAULT 'TODOS',
  nivel_id     BIGINT        NULL,
  grado_id     BIGINT        NULL,
  seccion_id   BIGINT        NULL,
  creado_por   BIGINT        NULL,
  creado_en    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY ix_agenda (empresa_id, fecha_inicio),
  CONSTRAINT ck_agenda_fechas CHECK (fecha_fin >= fecha_inicio),
  CONSTRAINT fk_agenda_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE mensaje (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id    BIGINT       NOT NULL,
  de_usuario_id BIGINT       NOT NULL,
  a_usuario_id  BIGINT       NOT NULL,
  asunto        VARCHAR(150) NOT NULL,
  cuerpo        TEXT         NOT NULL,
  creado_en     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  leido_en      DATETIME(3)  NULL,
  oculto_de     TINYINT(1)   NOT NULL DEFAULT 0,
  oculto_a      TINYINT(1)   NOT NULL DEFAULT 0,
  KEY ix_mensaje_a (a_usuario_id, creado_en),
  KEY ix_mensaje_de (de_usuario_id, creado_en),
  CONSTRAINT fk_mensaje_empresa FOREIGN KEY (empresa_id)    REFERENCES empresa(id),
  CONSTRAINT fk_mensaje_de      FOREIGN KEY (de_usuario_id) REFERENCES usuario(id),
  CONSTRAINT fk_mensaje_a       FOREIGN KEY (a_usuario_id)  REFERENCES usuario(id)
) ENGINE=InnoDB;

-- Cola de notificaciones (correo / WhatsApp / SMS). Idempotente por origen + canal + destino.
CREATE TABLE notificacion (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id  BIGINT        NOT NULL,
  canal       VARCHAR(10)   NOT NULL,   -- EMAIL | WHATSAPP | SMS
  destino     VARCHAR(150)  NOT NULL,
  asunto      VARCHAR(150)  NULL,
  cuerpo      VARCHAR(1000) NOT NULL,
  origen_tipo VARCHAR(20)   NOT NULL,   -- COMUNICADO | CUOTA_VENC
  origen_id   BIGINT        NOT NULL,
  estado      VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',   -- PENDIENTE | ENVIADA | ERROR
  proveedor   VARCHAR(20)   NULL,
  intentos    INT           NOT NULL DEFAULT 0,
  error       VARCHAR(300)  NULL,
  creado_en   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  enviado_en  DATETIME(3)   NULL,
  UNIQUE KEY uq_notificacion (empresa_id, origen_tipo, origen_id, canal, destino),
  KEY ix_notificacion_estado (empresa_id, estado),
  CONSTRAINT fk_notificacion_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

-- Roles de portal
INSERT INTO rol (empresa_id, codigo, nombre, es_sistema) VALUES
 (NULL, 'APODERADO', 'Apoderado (portal de padres)', 1),
 (NULL, 'ALUMNO',    'Alumno (portal de alumnos)',   1);

-- Permisos
INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('comunicaciones.read',   'comunicaciones', 'Ver comunicados, agenda y usar la mensajeria interna'),
 ('comunicaciones.manage', 'comunicaciones', 'Publicar comunicados, agenda y gestionar notificaciones'),
 ('portal.read',           'comunicaciones', 'Portal de apoderados y alumnos (notas, asistencia, deudas)');

-- Leer: todos los roles (incluidos los de portal)
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'comunicaciones.read'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','DIRECTOR','SECRETARIA','DOCENTE','TESORERIA','APODERADO','ALUMNO');
-- Gestionar: administracion
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'comunicaciones.manage'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','DIRECTOR','SECRETARIA');
-- Portal
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'portal.read'
 WHERE r.codigo IN ('APODERADO','ALUMNO');
