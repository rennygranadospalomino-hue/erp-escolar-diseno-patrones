-- V2: ajuste de permisos. El administrador de una empresa NO gestiona otras empresas.
INSERT INTO permiso (codigo, modulo, descripcion) VALUES
 ('empresa.editar', 'core', 'Editar los datos de la propia empresa');

DELETE rp FROM rol_permiso rp
  JOIN rol r     ON r.id = rp.rol_id
  JOIN permiso p ON p.id = rp.permiso_id
 WHERE r.codigo = 'ADMIN_EMPRESA' AND p.codigo IN ('empresas.read', 'empresas.manage');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'empresa.editar'
 WHERE r.codigo IN ('ADMIN_EMPRESA');

INSERT INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo IN ('sucursales.read', 'usuarios.read')
 WHERE r.codigo = 'DIRECTOR';
