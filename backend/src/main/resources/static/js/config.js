/* Configuracion del colegio: usuarios, anio y periodos, secciones, cursos y docentes, sedes. Usa utilidades globales de app.js. */
'use strict';
const TURNOS_ESC = { MANANA: 'Manana', TARDE: 'Tarde', NOCHE: 'Noche' };

async function vConfig(v) {
  $('#topr').innerHTML = '';
  const tabsDef = [
    ['usuarios', 'Usuarios', can('usuarios.read')],
    ['anio', 'Anio y periodos', can('academico.read')],
    ['secciones', 'Secciones', can('academico.read')],
    ['cursos', 'Cursos y docentes', can('academico.read')],
    ['sedes', 'Sedes', can('sucursales.read')]
  ].filter(t => t[2]);
  if (!tabsDef.length) { v.innerHTML = '<div class="empty">No tienes permisos de configuracion</div>'; return; }
  let tab = tabsDef[0][0];
  v.innerHTML = `<div class="card"><div class="bar">${tabsDef.map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}</div></div><div id="cont" style="margin-top:14px"></div>`;
  const panels = { usuarios: cUsuarios, anio: cAnio, secciones: cSecciones, cursos: cCursos, sedes: cSedes };
  const pintar = async () => {
    v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab));
    try { await panels[tab](pintar); } catch (e) { $('#cont').innerHTML = '<div class="empty">' + h(e.message || 'No se pudo cargar') + '</div>'; }
  };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar(); });
  pintar();
}

/* envia un formulario de modal: convierte, llama y recarga */
function envia(m, close, fn, ok, recarga) {
  m.querySelector('#ff').onsubmit = async ev => {
    ev.preventDefault();
    try { await fn(Object.fromEntries(new FormData(ev.target)), ev.target); close(); if (ok) toast(ok, 'ok'); await recarga(); } catch (e) { showErr(m, e); }
  };
}

/* ---------------- usuarios ---------------- */
async function cUsuarios(recarga) {
  const maneja = can('usuarios.manage');
  const [us, roles] = await Promise.all([get('/usuarios'), get('/roles').catch(() => [])]);
  const nomRol = c => (roles.find(r => r.codigo === c) || {}).nombre || c;
  const checks = sel => `<div class="full"><b>Roles</b><div style="display:flex;flex-wrap:wrap;gap:12px;margin-top:6px">${roles.map(r => `<label style="display:flex;gap:6px;align-items:center"><input type="checkbox" name="rol" value="${h(r.codigo)}" ${sel.includes(r.codigo) ? 'checked' : ''}> ${h(r.nombre)}</label>`).join('')}</div></div>`;
  const rolesDe = f => Array.from(f.querySelectorAll('input[name=rol]:checked')).map(x => x.value);
  $('#cont').innerHTML = `<div class="card"><div class="hd"><div><h2>Usuarios del colegio</h2><p>Personal y cuentas de familias. Cada persona debe tener su propio usuario.</p></div>${maneja ? '<button class="btn pri" id="nu">+ Nuevo usuario</button>' : ''}</div>
    <div class="tw"><table><tr><th>Usuario</th><th>Nombre</th><th>Correo</th><th>Roles</th><th>Ultimo acceso</th><th>Estado</th><th></th></tr>
    ${us.map(u => `<tr><td><b>${h(u.username)}</b></td><td>${h(u.nombres)} ${h(u.apellidos)}</td><td>${h(u.email)}</td><td>${(u.roles || []).map(r => `<span class="tag info">${h(nomRol(r))}</span>`).join(' ')}</td>
    <td>${u.ultimoAcceso ? fdate(u.ultimoAcceso) : '<span class="muted">nunca</span>'}</td><td>${estTag(u.activo ? 'ACTIVO' : 'INACTIVO')}</td>
    <td class="r">${maneja ? `<button class="btn sm" data-e="${u.id}">Editar</button> <button class="btn sm" data-k="${u.id}">Clave</button> <button class="btn sm" data-a="${u.id}" data-v="${!u.activo}">${u.activo ? 'Desactivar' : 'Activar'}</button>` : ''}</td></tr>`).join('')}</table></div></div>`;
  if (!maneja) return;
  $('#nu').onclick = () => modal('Nuevo usuario', formBase(`<label>Usuario<input name="username" required minlength="3" maxlength="60" autocomplete="off"></label>
    <label>Correo<input name="email" type="email" required></label><label>Nombres<input name="nombres" required></label><label>Apellidos<input name="apellidos" required></label>
    <label class="full">Contrasena temporal (minimo 8 caracteres)<input name="password" type="text" required minlength="8" maxlength="72" autocomplete="off"></label>${checks([])}`, 'Crear usuario'), {
    onMount: (m, close) => envia(m, close, (o, f) => { const r = rolesDe(f); if (!r.length) throw { message: 'Elija al menos un rol' };
      return post('/usuarios', { username: o.username.trim(), email: o.email.trim(), password: o.password, nombres: o.nombres.trim(), apellidos: o.apellidos.trim(), roles: r }); }, 'Usuario creado', recarga) });
  $('#cont').querySelectorAll('[data-e]').forEach(b => b.onclick = () => {
    const u = us.find(x => x.id === Number(b.dataset.e));
    modal('Editar ' + u.username, formBase(`<label>Correo<input name="email" type="email" required value="${h(u.email)}"></label><label>Nombres<input name="nombres" required value="${h(u.nombres)}"></label>
      <label>Apellidos<input name="apellidos" required value="${h(u.apellidos)}"></label>${checks(u.roles || [])}`, 'Guardar'), {
      onMount: (m, close) => envia(m, close, (o, f) => { const r = rolesDe(f); if (!r.length) throw { message: 'Elija al menos un rol' };
        return api('PUT', '/usuarios/' + u.id, { email: o.email.trim(), nombres: o.nombres.trim(), apellidos: o.apellidos.trim(), roles: r, sucursalIds: u.sucursalIds || [] }); }, 'Usuario actualizado', recarga) });
  });
  $('#cont').querySelectorAll('[data-k]').forEach(b => b.onclick = () => {
    const u = us.find(x => x.id === Number(b.dataset.k));
    modal('Restablecer clave de ' + u.username, formBase('<label class="full">Nueva contrasena (minimo 8 caracteres)<input name="password" type="text" required minlength="8" maxlength="72" autocomplete="off"></label><p class="muted full">Entregue la clave a la persona y pidale que la cambie al ingresar.</p>', 'Restablecer'), {
      onMount: (m, close) => envia(m, close, o => post('/usuarios/' + u.id + '/reset-password', { password: o.password }), 'Clave restablecida', recarga) });
  });
  $('#cont').querySelectorAll('[data-a]').forEach(b => b.onclick = async () => {
    try { await api('PATCH', `/usuarios/${b.dataset.a}/activo?valor=${b.dataset.v}`); toast('Usuario actualizado', 'ok'); recarga(); } catch (e) { fail(e); }
  });
}

/* ---------------- anio y periodos ---------------- */
async function cAnio(recarga) {
  const maneja = can('academico.manage');
  await cargarAnios();
  const anios = S.anios;
  const periodos = S.anioId ? await get('/academico/periodos?anioId=' + S.anioId).catch(() => []) : [];
  const aSel = anios.find(a => a.id === S.anioId);
  $('#cont').innerHTML = `<div class="card"><div class="hd"><div><h2>Anios escolares</h2><p>Solo un anio puede estar activo; activar uno cierra el anterior.</p></div>${maneja ? '<button class="btn pri" id="na">+ Nuevo anio</button>' : ''}</div>
    ${anios.length ? `<div class="tw"><table><tr><th>Anio</th><th>Nombre</th><th>Inicio</th><th>Fin</th><th>Estado</th><th></th></tr>${anios.map(a => `<tr><td>${a.anio}</td><td>${h(a.nombre)}</td><td>${fdate(a.fechaInicio)}</td><td>${fdate(a.fechaFin)}</td><td>${estTag(a.estado)}</td>
    <td class="r">${maneja ? `${a.estado !== 'ACTIVO' ? `<button class="btn sm" data-av="ACTIVO" data-id="${a.id}">Activar</button>` : `<button class="btn sm" data-av="CERRADO" data-id="${a.id}">Cerrar anio</button>`}` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay anios escolares: cree el primero</div>'}</div>
    <div class="card" style="margin-top:14px"><div class="hd"><div><h2>Periodos de ${aSel ? h(aSel.nombre) : 'el anio'}</h2><p>Bimestres o trimestres. Un periodo cerrado ya no admite notas.</p></div>${maneja && aSel ? '<button class="btn pri" id="np">+ Nuevo periodo</button>' : ''}</div>
    ${periodos.length ? `<div class="tw"><table><tr><th>#</th><th>Periodo</th><th>Inicio</th><th>Fin</th><th>Estado</th><th></th></tr>${periodos.map(p => `<tr><td>${p.orden}</td><td>${h(p.nombre)}</td><td>${fdate(p.fechaInicio)}</td><td>${fdate(p.fechaFin)}</td><td>${estTag(p.estado === 'ABIERTO' ? 'ACTIVO' : 'INACTIVO')} ${h(p.estado)}</td>
    <td class="r">${maneja ? `<button class="btn sm" data-pe="${p.estado === 'ABIERTO' ? 'CERRADO' : 'ABIERTO'}" data-id="${p.id}">${p.estado === 'ABIERTO' ? 'Cerrar' : 'Reabrir'}</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin periodos en este anio</div>'}</div>`;
  if (!maneja) return;
  $('#na').onclick = () => modal('Nuevo anio escolar', formBase(`<label>Anio<input name="anio" type="number" min="2000" max="2100" required value="${new Date().getFullYear() + 1}"></label><label>Nombre<input name="nombre" required value="Anio ${new Date().getFullYear() + 1}"></label>
    <label>Inicio de clases<input name="fechaInicio" type="date" required></label><label>Fin de clases<input name="fechaFin" type="date" required></label>`, 'Crear'), {
    onMount: (m, close) => envia(m, close, o => post('/academico/anios', { anio: Number(o.anio), nombre: o.nombre.trim(), fechaInicio: o.fechaInicio, fechaFin: o.fechaFin }), 'Anio creado', recarga) });
  $('#cont').querySelectorAll('[data-av]').forEach(b => b.onclick = async () => {
    if (!confirm(b.dataset.av === 'ACTIVO' ? 'Activar este anio cerrara el anio activo actual. Continuar?' : 'Cerrar el anio? Ya no se podran matricular alumnos en el.')) return;
    try { await api('PATCH', `/academico/anios/${b.dataset.id}/estado?valor=${b.dataset.av}`); toast('Anio actualizado', 'ok'); await cargarAnios(); recarga(); } catch (e) { fail(e); }
  });
  if ($('#np')) $('#np').onclick = () => modal('Nuevo periodo', formBase(`<label>Nombre<input name="nombre" required placeholder="Bimestre 1"></label><label>Orden<input name="orden" type="number" min="1" max="12" required value="${periodos.length + 1}"></label>
    <label>Inicio<input name="fechaInicio" type="date" required></label><label>Fin<input name="fechaFin" type="date" required></label>`, 'Crear'), {
    onMount: (m, close) => envia(m, close, o => post('/academico/periodos', { anioEscolarId: S.anioId, nombre: o.nombre.trim(), orden: Number(o.orden), fechaInicio: o.fechaInicio, fechaFin: o.fechaFin }), 'Periodo creado', recarga) });
  $('#cont').querySelectorAll('[data-pe]').forEach(b => b.onclick = async () => {
    try { await api('PATCH', `/academico/periodos/${b.dataset.id}/estado?valor=${b.dataset.pe}`); toast('Periodo actualizado', 'ok'); recarga(); } catch (e) { fail(e); }
  });
}

/* ---------------- secciones ---------------- */
async function cSecciones(recarga) {
  const maneja = can('academico.manage');
  if (!S.anioId) { $('#cont').innerHTML = '<div class="empty">Primero cree un anio escolar en la pestana "Anio y periodos"</div>'; return; }
  const [secs, grados, sedes] = await Promise.all([get('/academico/secciones?anioId=' + S.anioId), get('/academico/grados'), get('/sucursales').catch(() => [])]);
  $('#cont').innerHTML = `<div class="card"><div class="hd"><div><h2>Secciones del anio</h2><p>Cada seccion tiene su capacidad de vacantes y su turno.</p></div>
    <div>${maneja && !grados.length ? '<button class="btn" id="pl">Cargar niveles y grados del Peru</button> ' : ''}${maneja && grados.length ? '<button class="btn pri" id="ns">+ Nueva seccion</button>' : ''}</div></div>
    ${secs.length ? `<div class="tw"><table><tr><th>Nivel</th><th>Grado</th><th>Seccion</th><th>Sede</th><th>Turno</th><th class="r">Capacidad</th><th>Estado</th><th></th></tr>${secs.map(s => `<tr><td>${h(s.nivel)}</td><td>${h(s.grado)}</td><td><b>${h(s.nombre)}</b></td><td>${h(s.sucursal)}</td><td>${h(TURNOS_ESC[s.turno] || s.turno)}</td><td class="r">${s.capacidad}</td><td>${estTag(s.activo ? 'ACTIVO' : 'INACTIVO')}</td>
    <td class="r">${maneja ? `<button class="btn sm" data-e="${s.id}">Editar</button> <button class="btn sm" data-a="${s.id}" data-v="${!s.activo}">${s.activo ? 'Desactivar' : 'Activar'}</button>` : ''}</td></tr>`).join('')}</table></div>` : `<div class="empty">${grados.length ? 'Aun no hay secciones en este anio' : 'Cargue primero los niveles y grados'}</div>`}</div>`;
  if (!maneja) return;
  if ($('#pl')) $('#pl').onclick = async () => { try { await post('/academico/plantilla-peru'); toast('Niveles y grados cargados', 'ok'); recarga(); } catch (e) { fail(e); } };
  const turnos = Object.entries(TURNOS_ESC).map(([k, t]) => `<option value="${k}">${t}</option>`).join('');
  if ($('#ns')) $('#ns').onclick = () => modal('Nueva seccion', formBase(`<label>Grado<select name="gradoId">${grados.filter(g => g.activo).map(g => `<option value="${g.id}">${h(g.nivel)} - ${h(g.nombre)}</option>`).join('')}</select></label>
    <label>Seccion<input name="nombre" required maxlength="20" placeholder="A"></label><label>Sede<select name="sucursalId">${sedes.filter(x => x.activo).map(x => `<option value="${x.id}">${h(x.nombre)}</option>`).join('')}</select></label>
    <label>Turno<select name="turno">${turnos}</select></label><label>Capacidad (vacantes)<input name="capacidad" type="number" min="1" max="200" required value="30"></label>`, 'Crear'), {
    onMount: (m, close) => envia(m, close, o => post('/academico/secciones', { anioEscolarId: S.anioId, gradoId: Number(o.gradoId), sucursalId: Number(o.sucursalId), nombre: o.nombre.trim(), capacidad: Number(o.capacidad), turno: o.turno }), 'Seccion creada', recarga) });
  $('#cont').querySelectorAll('[data-e]').forEach(b => b.onclick = () => {
    const s = secs.find(x => x.id === Number(b.dataset.e));
    modal(`Editar ${s.grado} ${s.nombre}`, formBase(`<label>Turno<select name="turno">${turnos.replace(`value="${s.turno}"`, `value="${s.turno}" selected`)}</select></label><label>Capacidad<input name="capacidad" type="number" min="1" max="200" required value="${s.capacidad}"></label>`, 'Guardar'), {
      onMount: (m, close) => envia(m, close, o => api('PUT', '/academico/secciones/' + s.id, { capacidad: Number(o.capacidad), turno: o.turno }), 'Seccion actualizada', recarga) });
  });
  $('#cont').querySelectorAll('[data-a]').forEach(b => b.onclick = async () => {
    try { await api('PATCH', `/academico/secciones/${b.dataset.a}/activo?valor=${b.dataset.v}`); toast('Seccion actualizada', 'ok'); recarga(); } catch (e) { fail(e); }
  });
}

/* ---------------- cursos y docentes ---------------- */
async function cCursos(recarga) {
  const maneja = can('academico.manage');
  const [cursos, secs, usuarios] = await Promise.all([get('/academico/cursos'), S.anioId ? get('/academico/secciones?anioId=' + S.anioId) : [], can('usuarios.read') ? get('/usuarios').catch(() => []) : []]);
  const docentes = usuarios.filter(u => u.activo && (u.roles || []).includes('DOCENTE'));
  const secId = Number(sessionStorage.getItem('cfgSec')) || (secs[0] && secs[0].id) || null;
  const asigs = secId ? await get('/academico/asignaciones?seccionId=' + secId) : [];
  const optDoc = sel => `<option value="">(sin docente)</option>${docentes.map(d => `<option value="${d.id}" ${d.id === sel ? 'selected' : ''}>${h(d.apellidos)}, ${h(d.nombres)}</option>`).join('')}`;
  $('#cont').innerHTML = `<div class="row2"><div class="card"><div class="hd"><div><h2>Cursos del colegio</h2><p>Catalogo de areas y cursos.</p></div>${maneja ? '<button class="btn pri" id="nc">+ Nuevo curso</button>' : ''}</div>
    ${cursos.length ? `<div class="tw"><table><tr><th>Codigo</th><th>Curso</th><th>Estado</th><th></th></tr>${cursos.map(c => `<tr><td>${h(c.codigo)}</td><td>${h(c.nombre)}</td><td>${estTag(c.activo ? 'ACTIVO' : 'INACTIVO')}</td><td class="r">${maneja ? `<button class="btn sm" data-ca="${c.id}" data-v="${!c.activo}">${c.activo ? 'Desactivar' : 'Activar'}</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay cursos</div>'}</div>
    <div class="card"><div class="hd"><div><h2>Cursos por seccion y docente</h2><p>Asigne que cursos se dictan en cada seccion y quien los dicta.</p></div></div>
    ${secs.length ? `<div class="bar"><label>Seccion<select id="sc">${secs.map(s => `<option value="${s.id}" ${s.id === secId ? 'selected' : ''}>${h(s.nivel)} ${h(s.grado)} "${h(s.nombre)}"</option>`).join('')}</select></label><span class="sp"></span>${maneja ? '<button class="btn pri" id="na">+ Asignar curso</button>' : ''}</div>
    ${asigs.length ? `<div class="tw"><table><tr><th>Curso</th><th>Docente</th><th></th></tr>${asigs.map(a => `<tr><td>${h(a.curso)}</td><td>${maneja ? `<select data-d="${a.id}">${optDoc(a.docenteUsuarioId)}</select>` : h(a.docente || '-')}</td><td class="r">${maneja ? `<button class="btn sm bad" data-x="${a.id}">Quitar</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Esta seccion aun no tiene cursos asignados</div>'}` : '<div class="empty">Cree secciones primero</div>'}</div></div>`;
  if (!maneja) return;
  $('#nc').onclick = () => modal('Nuevo curso', formBase('<label>Codigo<input name="codigo" required maxlength="20" placeholder="MAT"></label><label>Nombre<input name="nombre" required maxlength="120" placeholder="Matematica"></label>', 'Crear'), {
    onMount: (m, close) => envia(m, close, o => post('/academico/cursos', { codigo: o.codigo.trim().toUpperCase(), nombre: o.nombre.trim() }), 'Curso creado', recarga) });
  $('#cont').querySelectorAll('[data-ca]').forEach(b => b.onclick = async () => { try { await api('PATCH', `/academico/cursos/${b.dataset.ca}/activo?valor=${b.dataset.v}`); recarga(); } catch (e) { fail(e); } });
  if ($('#sc')) $('#sc').onchange = e => { sessionStorage.setItem('cfgSec', e.target.value); recarga(); };
  if ($('#na')) $('#na').onclick = () => modal('Asignar curso', formBase(`<label class="full">Curso<select name="cursoId">${cursos.filter(c => c.activo).map(c => `<option value="${c.id}">${h(c.nombre)}</option>`).join('')}</select></label>
    <label class="full">Docente<select name="docente">${optDoc(null)}</select></label>`, 'Asignar'), {
    onMount: (m, close) => envia(m, close, o => post('/academico/asignaciones', { seccionId: secId, cursoId: Number(o.cursoId), docenteUsuarioId: o.docente ? Number(o.docente) : null }), 'Curso asignado', recarga) });
  $('#cont').querySelectorAll('[data-d]').forEach(s => s.onchange = async () => { try { await api('PUT', `/academico/asignaciones/${s.dataset.d}/docente`, { docenteUsuarioId: s.value ? Number(s.value) : null }); toast('Docente actualizado', 'ok'); } catch (e) { fail(e); } });
  $('#cont').querySelectorAll('[data-x]').forEach(b => b.onclick = async () => { if (!confirm('Quitar este curso de la seccion?')) return; try { await api('DELETE', '/academico/asignaciones/' + b.dataset.x); recarga(); } catch (e) { fail(e); } });
}

/* ---------------- sedes ---------------- */
async function cSedes(recarga) {
  const maneja = can('sucursales.manage');
  const l = await get('/sucursales');
  $('#cont').innerHTML = `<div class="card"><div class="hd"><div><h2>Sedes</h2><p>Locales del colegio. El numero de sedes depende de tu plan.</p></div>${maneja ? '<button class="btn pri" id="ns">+ Nueva sede</button>' : ''}</div>
    <div class="tw"><table><tr><th>Codigo</th><th>Nombre</th><th>Direccion</th><th>Telefono</th><th>Estado</th><th></th></tr>${l.map(s => `<tr><td>${h(s.codigo)}</td><td><b>${h(s.nombre)}</b> ${s.esPrincipal ? '<span class="tag info">Principal</span>' : ''}</td><td>${h(s.direccion || '')}</td><td>${h(s.telefono || '')}</td><td>${estTag(s.activo ? 'ACTIVO' : 'INACTIVO')}</td>
    <td class="r">${maneja ? `<button class="btn sm" data-e="${s.id}">Editar</button> <button class="btn sm" data-a="${s.id}" data-v="${!s.activo}">${s.activo ? 'Desactivar' : 'Activar'}</button>` : ''}</td></tr>`).join('')}</table></div></div>`;
  if (!maneja) return;
  const campos = s => `<label>Nombre<input name="nombre" required maxlength="150" value="${h(s ? s.nombre : '')}"></label><label>Telefono<input name="telefono" maxlength="30" value="${h(s ? s.telefono || '' : '')}"></label>
    <label class="full">Direccion<input name="direccion" maxlength="300" value="${h(s ? s.direccion || '' : '')}"></label><label class="full"><span><input type="checkbox" name="esPrincipal" ${s && s.esPrincipal ? 'checked' : ''}> Sede principal</span></label>`;
  $('#ns').onclick = () => modal('Nueva sede', formBase(`<label>Codigo<input name="codigo" required maxlength="20" placeholder="SEDE2"></label>${campos(null)}`, 'Crear'), {
    onMount: (m, close) => envia(m, close, o => post('/sucursales', { codigo: o.codigo.trim().toUpperCase(), nombre: o.nombre.trim(), direccion: o.direccion, telefono: o.telefono, esPrincipal: !!o.esPrincipal }), 'Sede creada', recarga) });
  $('#cont').querySelectorAll('[data-e]').forEach(b => b.onclick = () => {
    const s = l.find(x => x.id === Number(b.dataset.e));
    modal('Editar sede', formBase(campos(s), 'Guardar'), { onMount: (m, close) => envia(m, close, o => api('PUT', '/sucursales/' + s.id, { nombre: o.nombre.trim(), direccion: o.direccion, telefono: o.telefono, esPrincipal: !!o.esPrincipal }), 'Sede actualizada', recarga) });
  });
  $('#cont').querySelectorAll('[data-a]').forEach(b => b.onclick = async () => { try { await api('PATCH', `/sucursales/${b.dataset.a}/activo?valor=${b.dataset.v}`); recarga(); } catch (e) { fail(e); } });
}

/* ---------------- mi cuenta: cambiar la propia contrasena ---------------- */
async function vCuenta(v) {
  $('#topr').innerHTML = '';
  v.innerHTML = `<div class="card" style="max-width:560px"><div class="hd"><div><h2>Mi cuenta</h2><p>${h(S.user.nombres)} ${h(S.user.apellidos || '')} &middot; usuario <b>${h(S.user.username)}</b></p></div></div>
    <form id="fc"><div class="form"><label class="full">Contrasena actual<input name="actual" type="password" required autocomplete="current-password"></label>
    <label class="full">Contrasena nueva (minimo 8 caracteres)<input name="nueva" type="password" required minlength="8" maxlength="72" autocomplete="new-password"></label>
    <label class="full">Repita la contrasena nueva<input name="repite" type="password" required minlength="8" maxlength="72" autocomplete="new-password"></label></div>
    <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Cambiar contrasena</button></div></form></div>`;
  v.querySelector('#fc').onsubmit = async ev => {
    ev.preventDefault();
    const o = Object.fromEntries(new FormData(ev.target));
    try {
      if (o.nueva !== o.repite) throw { message: 'Las contrasenas nuevas no coinciden' };
      if (o.nueva === o.actual) throw { message: 'La contrasena nueva debe ser distinta de la actual' };
      await post('/auth/cambiar-password', { actual: o.actual, nueva: o.nueva });
      toast('Contrasena cambiada. Ingrese de nuevo.', 'ok');
      setTimeout(() => logout(), 1200);
    } catch (e) { showErr(v, e); }
  };
}
