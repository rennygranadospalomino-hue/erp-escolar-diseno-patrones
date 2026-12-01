-- V7: CRM y admision (leads, embudo, seguimiento, tareas) y sus permisos.

CREATE TABLE crm_lead (
  id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id          BIGINT       NOT NULL,
  codigo              VARCHAR(12)  NULL,
  apoderado_nombres   VARCHAR(120) NOT NULL,
  apoderado_apellidos VARCHAR(120) NULL,
  telefono            VARCHAR(30)  NULL,
  email               VARCHAR(150) NULL,
  alumno_nombres      VARCHAR(120) NOT NULL,
  alumno_apellidos    VARCHAR(160) NULL,
  grado_id            BIGINT       NULL,
  canal               VARCHAR(20)  NOT NULL DEFAULT 'OTRO',
  etapa               VARCHAR(15)  NOT NULL DEFAULT 'NUEVO',   -- NUEVO | CONTACTADO | VISITA | ENTREVISTA | VACANTE
  estado              VARCHAR(10)  NOT NULL DEFAULT 'ABIERTO', -- ABIERTO | GANADO | PERDIDO
  motivo_perdida      VARCHAR(200) NULL,
  asesor_usuario_id   BIGINT       NULL,
  observaciones       VARCHAR(500) NULL,
  alumno_id           BIGINT       NULL,
  creado_en           DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  modificado_en       DATETIME(3)  NULL,
  cerrado_en          DATETIME(3)  NULL,
  KEY ix_lead_estado (empresa_id, estado, etapa),
  KEY ix_lead_asesor (asesor_usuario_id),
  CONSTRAINT ck_lead_estado CHECK (estado IN ('ABIERTO','GANADO','PERDIDO')),
  CONSTRAINT fk_lead_empresa FOREIGN KEY (empresa_id)        REFERENCES empresa(id),
  CONSTRAINT fk_lead_grado   FOREIGN KEY (grado_id)          REFERENCES grado(id),
  CONSTRAINT fk_lead_asesor  FOREIGN KEY (asesor_usuario_id) REFERENCES usuario(id),
  CONSTRAINT fk_lead_alumno  FOREIGN KEY (alumno_id)         REFERENCES alumno(id)
) ENGINE=InnoDB;

CREATE TABLE lead_interaccion (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id BIGINT       NOT NULL,
  lead_id    BIGINT       NOT NULL,
  tipo       VARCHAR(15)  NOT NULL,   -- LLAMADA | WHATSAPP | CORREO | VISITA | ENTREVISTA | NOTA
  detalle    VARCHAR(500) NOT NULL,
  usuario_id BIGINT       NULL,
  fecha      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY ix_li_lead (lead_id, fecha),
  CONSTRAINT fk_li_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id),
  CONSTRAINT fk_li_lead    FOREIGN KEY (lead_id)    REFERENCES crm_lead(id),
  CONSTRAINT fk_li_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id)
) ENGINE=InnoDB;

CREATE TABLE lead_tarea (
  id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id          BIGINT       NOT NULL,
  lead_id             BIGINT       NOT NULL,
  titulo              VARCHAR(150) NOT NULL,
  vence               DATE         NULL,
  hecha               TINYINT(1)   NOT NULL DEFAULT 0,
  asignado_usuario_id BIGINT       NULL,
  creado_en           DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  completada_en       DATETIME(3)  NULL,
  KEY ix_lt_lead (lead_id, hecha),
  KEY ix_lt_asignado (asignado_usuario_id, hecha, vence),
  CONSTRAINT fk_lt_empresa  FOREIGN KEY (empresa_id)          REFERENCES empresa(id),
  CONSTRAINT fk_lt_lead     FOREIGN KEY (lead_id)             REFERENCES crm_lead(id),
  CONSTRAINT fk_lt_asignado FOREIGN KEY (asignado_usuario_id) REFERENCES usuario(id)
) ENGINE=InnoDB;

INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('crm.read',   'crm', 'Ver prospectos, embudo y seguimiento de admision'),
 ('crm.manage', 'crm', 'Gestionar prospectos, tareas y convertirlos en alumnos');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('crm.read','crm.manage')
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','SECRETARIA');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'crm.read'
 WHERE r.codigo = 'DIRECTOR';
