-- V15: reportes (catalogo propio en codigo), reportes programados con historial de ejecuciones e indices de rendimiento.

CREATE TABLE reporte_programado (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id        BIGINT       NOT NULL,
  reporte           VARCHAR(30)  NOT NULL,
  formato           VARCHAR(4)   NOT NULL DEFAULT 'XLSX',
  frecuencia        VARCHAR(8)   NOT NULL,          -- DIARIA | SEMANAL | MENSUAL
  dia               INT          NULL,              -- SEMANAL: 1 (lunes) a 7; MENSUAL: 1 a 28
  dias_atras        INT          NOT NULL DEFAULT 30, -- rango movil para reportes con fechas
  activo            TINYINT(1)   NOT NULL DEFAULT 1,
  ultima_ejecucion  DATE         NULL,
  creado_por        BIGINT       NULL,
  creado_en         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY ix_repprog_empresa (empresa_id, activo),
  CONSTRAINT ck_repprog_formato    CHECK (formato IN ('XLSX','PDF')),
  CONSTRAINT ck_repprog_frecuencia CHECK (frecuencia IN ('DIARIA','SEMANAL','MENSUAL')),
  CONSTRAINT fk_repprog_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE reporte_ejecucion (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id    BIGINT       NOT NULL,
  programado_id BIGINT       NULL,
  reporte       VARCHAR(30)  NOT NULL,
  nombre        VARCHAR(150) NOT NULL,
  formato       VARCHAR(4)   NOT NULL,
  filas         INT          NOT NULL DEFAULT 0,
  generado_en   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  contenido     LONGBLOB     NOT NULL,
  KEY ix_repejec_empresa (empresa_id, generado_en),
  KEY ix_repejec_prog (programado_id, generado_en),
  CONSTRAINT fk_repejec_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('reportes.read',   'reportes', 'Ver y exportar reportes (segun el permiso de cada reporte) y el tablero de direccion'),
 ('reportes.manage', 'reportes', 'Programar reportes y consultar su historial');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'reportes.read'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','DIRECTOR','SECRETARIA','TESORERIA');
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'reportes.manage'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','DIRECTOR');

-- Indices para los filtros mas frecuentes (matriculas por anio y estado, alumnos por estado, notas por curso y periodo, usuarios activos, facturas SaaS)
CREATE INDEX ix_matricula_anio_estado ON matricula (empresa_id, anio_escolar_id, estado);
CREATE INDEX ix_alumno_estado         ON alumno (empresa_id, estado);
CREATE INDEX ix_nota_curso_periodo    ON nota (curso_seccion_id, periodo_id);
CREATE INDEX ix_usuario_activo        ON usuario (empresa_id, activo);
CREATE INDEX ix_sfactura_estado_vence ON suscripcion_factura (estado, vence);
