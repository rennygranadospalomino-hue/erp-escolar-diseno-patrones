-- V13: IA explicable. Alertas generadas por modelos transparentes (riesgo de desercion/rendimiento y morosidad)
-- con revision humana obligatoria. Las alertas solo informan: nunca ejecutan acciones sobre los alumnos.

CREATE TABLE ia_alerta (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id     BIGINT        NOT NULL,
  tipo           VARCHAR(12)   NOT NULL,   -- RIESGO | MOROSIDAD
  alumno_id      BIGINT        NOT NULL,
  puntaje        INT           NOT NULL,
  nivel          VARCHAR(6)    NOT NULL,   -- MEDIO | ALTO
  factores       VARCHAR(1000) NOT NULL,   -- explicacion: un factor por linea
  accion_sugerida VARCHAR(300) NULL,
  estado         VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',   -- PENDIENTE | REVISADA | DESCARTADA
  nota_revision  VARCHAR(300)  NULL,
  revisado_por   BIGINT        NULL,
  revisado_en    DATETIME(3)   NULL,
  generado_en    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  actualizado_en DATETIME(3)   NULL,
  KEY ix_ia_alerta (empresa_id, estado, tipo),
  KEY ix_ia_alerta_alumno (alumno_id),
  CONSTRAINT ck_ia_alerta_estado CHECK (estado IN ('PENDIENTE','REVISADA','DESCARTADA')),
  CONSTRAINT fk_ia_alerta_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id),
  CONSTRAINT fk_ia_alerta_alumno  FOREIGN KEY (alumno_id)  REFERENCES alumno(id)
) ENGINE=InnoDB;

INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('ia.read',      'ia', 'Ver riesgo academico, morosidad prevista, scoring de admision y resumenes'),
 ('ia.manage',    'ia', 'Generar y revisar alertas de IA'),
 ('ia.asistente', 'ia', 'Usar el asistente virtual');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('ia.read','ia.manage')
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','DIRECTOR');
-- Secretaria: solo lectura (admision y morosidad)
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'ia.read' WHERE r.codigo IN ('SECRETARIA','TESORERIA');
-- Asistente: todos los roles
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'ia.asistente'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','DIRECTOR','SECRETARIA','TESORERIA','DOCENTE','APODERADO','ALUMNO');
