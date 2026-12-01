-- Tesoreria y secretaria necesitan listar las sedes para abrir caja.
INSERT IGNORE INTO rol_permiso (rol_id, permiso_id)
SELECT r.id, p.id FROM rol r JOIN permiso p ON p.codigo = 'sucursales.read'
 WHERE r.codigo IN ('TESORERIA','SECRETARIA');
