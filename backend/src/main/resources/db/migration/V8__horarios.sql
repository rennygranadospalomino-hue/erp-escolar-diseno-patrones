-- V8: horarios de clase por curso/seccion (dia y franja horaria).

CREATE TABLE horario (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id       BIGINT      NOT NULL,
  curso_seccion_id BIGINT      NOT NULL,
  dia_semana       TINYINT     NOT NULL,   -- 1 = lunes ... 7 = domingo
  hora_inicio      TIME        NOT NULL,
  hora_fin         TIME        NOT NULL,
  aula             VARCHAR(40) NULL,
  KEY ix_horario_cs (curso_seccion_id, dia_semana),
  KEY ix_horario_empresa (empresa_id),
  CONSTRAINT ck_horario_dia  CHECK (dia_semana BETWEEN 1 AND 7),
  CONSTRAINT ck_horario_hora CHECK (hora_fin > hora_inicio),
  CONSTRAINT fk_horario_empresa FOREIGN KEY (empresa_id)       REFERENCES empresa(id),
  CONSTRAINT fk_horario_cs      FOREIGN KEY (curso_seccion_id) REFERENCES curso_seccion(id) ON DELETE CASCADE
) ENGINE=InnoDB;
