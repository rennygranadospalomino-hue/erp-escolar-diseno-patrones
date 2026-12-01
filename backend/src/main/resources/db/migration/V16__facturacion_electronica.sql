-- Facturacion electronica SUNAT (SEE - Del Contribuyente): configuracion por colegio, credenciales cifradas,
-- correlativos y comprobantes (factura 01, boleta 03, nota de credito 07) con su bitacora.

CREATE TABLE fe_config (
  empresa_id              BIGINT        NOT NULL PRIMARY KEY,
  activo                  TINYINT(1)    NOT NULL DEFAULT 0,
  ambiente                VARCHAR(12)   NOT NULL DEFAULT 'BETA',            -- BETA | PRODUCCION
  emitir_automatico       TINYINT(1)    NOT NULL DEFAULT 0,                 -- emitir boleta al registrar cada cobro
  ubigeo                  CHAR(6)       NULL,
  departamento            VARCHAR(60)   NULL,
  provincia               VARCHAR(60)   NULL,
  distrito                VARCHAR(60)   NULL,
  direccion_fiscal        VARCHAR(200)  NULL,
  codigo_establecimiento  CHAR(4)       NOT NULL DEFAULT '0000',
  afectacion              VARCHAR(12)   NOT NULL DEFAULT 'EXONERADO',       -- EXONERADO | GRAVADO (servicios de ensenanza: validar con el contador)
  tasa_igv                DECIMAL(5,2)  NOT NULL DEFAULT 18.00,
  serie_factura           CHAR(4)       NOT NULL DEFAULT 'F001',
  serie_boleta            CHAR(4)       NOT NULL DEFAULT 'B001',
  serie_nc_factura        CHAR(4)       NOT NULL DEFAULT 'FC01',
  serie_nc_boleta         CHAR(4)       NOT NULL DEFAULT 'BC01',
  boleta_identificar_desde DECIMAL(10,2) NOT NULL DEFAULT 700.00,           -- desde este monto la boleta exige documento del cliente
  estado                  VARCHAR(12)   NOT NULL DEFAULT 'INCOMPLETO',      -- INCOMPLETO | OPERATIVO | ERROR
  ultima_validacion       DATETIME(3)   NULL,
  ultima_validacion_ok    TINYINT(1)    NULL,
  ultima_validacion_detalle VARCHAR(300) NULL,
  modificado_en           DATETIME(3)   NULL,
  CONSTRAINT fk_feconfig_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

-- Secretos cifrados (AES-GCM) a nivel de aplicacion; nunca se devuelven por la API
CREATE TABLE fe_credencial (
  empresa_id               BIGINT       NOT NULL PRIMARY KEY,
  usuario_sol              VARCHAR(30)  NULL,
  clave_sol_cifrada        VARCHAR(500) NULL,
  certificado_cifrado      MEDIUMTEXT   NULL,
  certificado_clave_cifrada VARCHAR(500) NULL,
  cert_asunto              VARCHAR(300) NULL,
  cert_serie               VARCHAR(80)  NULL,
  cert_vence               DATE         NULL,
  modificado_en            DATETIME(3)  NULL,
  CONSTRAINT fk_fecred_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE fe_correlativo (
  empresa_id BIGINT   NOT NULL,
  serie      CHAR(4)  NOT NULL,
  ultimo     BIGINT   NOT NULL DEFAULT 0,
  PRIMARY KEY (empresa_id, serie),
  CONSTRAINT fk_fecorr_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE fe_comprobante (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  empresa_id        BIGINT        NOT NULL,
  pago_id           BIGINT        NULL,
  tipo_codigo       CHAR(2)       NOT NULL,                 -- 01 factura | 03 boleta | 07 nota de credito
  serie             CHAR(4)       NOT NULL,
  numero            BIGINT        NOT NULL,
  fecha_emision     DATE          NOT NULL,
  hora_emision      TIME          NOT NULL,
  cliente_tipo_doc  CHAR(1)       NOT NULL,                 -- catalogo 06: 6 RUC, 1 DNI, 4 CE, 7 pasaporte, 0 sin documento
  cliente_nro_doc   VARCHAR(20)   NOT NULL,
  cliente_nombre    VARCHAR(200)  NOT NULL,
  cliente_direccion VARCHAR(200)  NULL,
  moneda            CHAR(3)       NOT NULL DEFAULT 'PEN',
  op_gravada        DECIMAL(12,2) NOT NULL DEFAULT 0,
  op_exonerada      DECIMAL(12,2) NOT NULL DEFAULT 0,
  op_inafecta       DECIMAL(12,2) NOT NULL DEFAULT 0,
  igv               DECIMAL(12,2) NOT NULL DEFAULT 0,
  total             DECIMAL(12,2) NOT NULL,
  items_json        MEDIUMTEXT    NOT NULL,
  ambiente          VARCHAR(12)   NOT NULL,
  estado            VARCHAR(24)   NOT NULL DEFAULT 'BORRADOR',
  -- BORRADOR | ENVIANDO | ACEPTADO | ACEPTADO_OBS | RECHAZADO | ERROR_ENVIO | PENDIENTE_CONFIRMACION | ANULADO | CANCELADO
  afectado_id       BIGINT        NULL,                     -- nota de credito: comprobante que anula
  motivo_nota       CHAR(2)       NULL,
  motivo_texto      VARCHAR(200)  NULL,
  hash_firma        VARCHAR(120)  NULL,
  xml               MEDIUMTEXT    NULL,
  cdr_zip           MEDIUMBLOB    NULL,
  codigo_sunat      VARCHAR(10)   NULL,
  mensaje_sunat     VARCHAR(500)  NULL,
  intentos          INT           NOT NULL DEFAULT 0,
  proximo_intento   DATETIME(3)   NULL,
  aceptado_en       DATETIME(3)   NULL,
  creado_en         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  creado_por        BIGINT        NULL,
  -- un cobro tiene como maximo un comprobante vigente (los rechazados, cancelados o anulados liberan el cobro)
  pago_vigente      BIGINT GENERATED ALWAYS AS (IF(pago_id IS NOT NULL AND tipo_codigo <> '07' AND estado NOT IN ('RECHAZADO','CANCELADO','ANULADO'), pago_id, NULL)) STORED,
  UNIQUE KEY uq_fe_numero (empresa_id, tipo_codigo, serie, numero),
  UNIQUE KEY uq_fe_pago_vigente (pago_vigente),
  KEY ix_fe_estado (empresa_id, estado, proximo_intento),
  KEY ix_fe_fecha (empresa_id, fecha_emision),
  KEY ix_fe_pago (pago_id),
  CONSTRAINT fk_fe_empresa FOREIGN KEY (empresa_id) REFERENCES empresa(id)
) ENGINE=InnoDB;

CREATE TABLE fe_evento (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  comprobante_id BIGINT       NOT NULL,
  empresa_id     BIGINT       NOT NULL,
  fecha          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  tipo           VARCHAR(30)  NOT NULL,
  codigo         VARCHAR(10)  NULL,
  mensaje        VARCHAR(500) NULL,
  KEY ix_feev_comp (comprobante_id, fecha),
  CONSTRAINT fk_feev_comp FOREIGN KEY (comprobante_id) REFERENCES fe_comprobante(id)
) ENGINE=InnoDB;

INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('facturacion.read',      'facturacion', 'Ver comprobantes electronicos y su estado'),
 ('facturacion.emit',      'facturacion', 'Emitir boletas, facturas y notas de credito electronicas'),
 ('facturacion.configure', 'facturacion', 'Configurar la facturacion electronica (credenciales SUNAT, series, ambiente)');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'facturacion.read'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','DIRECTOR','SECRETARIA','TESORERIA');
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'facturacion.emit'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA','SECRETARIA','TESORERIA');
INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'facturacion.configure'
 WHERE r.codigo IN ('SUPERADMIN','ADMIN_EMPRESA');
