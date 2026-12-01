/* Premium ERP Colegio - interfaz web (sin dependencias). Habla con /api/v1 */
'use strict';
const API = '/api/v1';
const S = { user: null, empresaId: null, anios: [], anioId: null };
const mem = {};
const store = {
  get(k) { try { return localStorage.getItem(k); } catch (e) { return mem[k] || null; } },
  set(k, v) { try { localStorage.setItem(k, v); } catch (e) { mem[k] = v; } },
  del(k) { try { localStorage.removeItem(k); } catch (e) { delete mem[k]; } }
};

/* ---------- utilidades ---------- */
const $ = (s, r = document) => r.querySelector(s);
const h = v => String(v ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = v => 'S/ ' + Number(v || 0).toLocaleString('es-PE', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const fdate = v => v ? String(v).slice(0, 10).split('-').reverse().join('/') : '';
const can = p => !!S.user && (S.user.permisos || []).includes(p);
const isSuper = () => S.user && S.user.empresaId == null;
const tag = (txt, cls) => `<span class="tag ${cls || ''}">${h(txt)}</span>`;
const estTag = e => tag(e, { ACTIVO: 'ok', MATRICULADO: 'ok', PAGADA: 'ok', ABIERTA: 'info', PARCIAL: 'warn', PENDIENTE: 'info', ANULADA: 'bad', ANULADO: 'bad', RETIRADO: 'bad', INACTIVO: 'bad' }[e] || '');
function toast(msg, kind) {
  const t = document.createElement('div'); t.className = 'toast ' + (kind || ''); t.textContent = msg;
  $('#toasts').append(t); setTimeout(() => t.remove(), 4200);
}

/* ---------- API ---------- */
let refreshing = null;
async function refresh() {
  const rt = store.get('rt'); if (!rt) return false;
  refreshing = refreshing || fetch(API + '/auth/refresh', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ refreshToken: rt }) })
    .then(r => r.ok ? r.json() : null).then(d => { if (d) { store.set('at', d.accessToken); store.set('rt', d.refreshToken); return true; } return false; })
    .catch(() => false).finally(() => { refreshing = null; });
  return refreshing;
}
async function api(method, path, body, retry = true) {
  let url = API + path;
  if (isSuper() && S.empresaId && !path.startsWith('/empresas') && !path.startsWith('/auth')) url += (url.includes('?') ? '&' : '?') + 'empresaId=' + S.empresaId;
  const headers = { 'Content-Type': 'application/json' };
  const at = store.get('at'); if (at) headers.Authorization = 'Bearer ' + at;
  let r;
  try { r = await fetch(url, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) }); }
  catch (e) { throw { status: 0, message: 'No se pudo conectar con el servidor' }; }
  if (r.status === 401 && retry && path !== '/auth/login' && await refresh()) return api(method, path, body, false);
  if (r.status === 401 && path !== '/auth/login') { if (soporteActivo()) { salirSoporte(true); throw { status: 401, message: 'La sesion de soporte termino' }; } logout(true); throw { status: 401, message: 'Sesion expirada' }; }
  const txt = await r.text(); let data = null; try { data = txt ? JSON.parse(txt) : null; } catch (e) { data = txt; }
  if (!r.ok) {
    let m = (data && (data.mensaje || data.message)) || 'Error ' + r.status;
    const det = data && (data.detalle || data.errors);
    if (det && typeof det === 'object') m += ': ' + Object.entries(det).map(([k, v]) => k + ' ' + v).join(', ');
    if (r.status === 402 && !path.startsWith('/suscripcion')) planCambio();
    throw { status: r.status, message: m };
  }
  return data;
}
const get = p => api('GET', p), post = (p, b) => api('POST', p, b ?? {});
const fail = e => toast(e.message || 'Error', 'bad');

/* descarga y subida de archivos (PDF, Excel) con el token de sesion */
async function reqArchivo(method, path, form) {
  let url = API + path;
  if (isSuper() && S.empresaId) url += (url.includes('?') ? '&' : '?') + 'empresaId=' + S.empresaId;
  const headers = {}; const at = store.get('at'); if (at) headers.Authorization = 'Bearer ' + at;
  let r;
  try { r = await fetch(url, { method, headers, body: form }); } catch (e) { throw { status: 0, message: 'No se pudo conectar con el servidor' }; }
  if (!r.ok) { let m = 'Error ' + r.status; try { const d = await r.json(); m = d.mensaje || d.message || m; } catch (e) { /* sin cuerpo */ } throw { status: r.status, message: m }; }
  return r;
}
async function descargar(path, nombre) {
  const b = await (await reqArchivo('GET', path)).blob(), u = URL.createObjectURL(b);
  if (b.type === 'application/pdf') window.open(u, '_blank');
  else { const a = document.createElement('a'); a.href = u; a.download = nombre; document.body.appendChild(a); a.click(); a.remove(); }
  setTimeout(() => URL.revokeObjectURL(u), 60000);
}
const subir = async (path, form) => (await reqArchivo('POST', path, form)).json();

/* ---------- sesion ---------- */
async function login(username, password) {
  const d = await api('POST', '/auth/login', { username, password });
  store.set('at', d.accessToken); store.set('rt', d.refreshToken); S.user = d.user;
}
function logout(silent) {
  const rt = store.get('rt');
  if (rt && !silent) fetch(API + '/auth/logout', { method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + store.get('at') }, body: JSON.stringify({ refreshToken: rt }) }).catch(() => {});
  store.del('at'); store.del('rt'); store.del('sop'); S.user = null; S.empresaId = null; S.plan = null; location.hash = ''; renderLogin();
}

/* ---------- modal ---------- */
function modal(title, bodyHtml, { wide = false, onMount } = {}) {
  const root = $('#modal-root');
  root.innerHTML = `<div class="ov"><div class="modal ${wide ? 'wide' : ''}"><div class="bar"><h2>${h(title)}</h2><span class="sp"></span><button class="btn sm" data-x>Cerrar</button></div><div id="mbody">${bodyHtml}</div></div></div>`;
  const close = () => { root.innerHTML = ''; };
  root.querySelector('[data-x]').onclick = close;
  root.querySelector('.ov').addEventListener('mousedown', e => { if (e.target.classList.contains('ov')) close(); });
  if (onMount) onMount($('#mbody'), close);
  return close;
}
const showErr = (b, e) => { const x = b.querySelector('#fe'); x.textContent = e.message; x.classList.remove('hide'); };

/* ---------- tema ---------- */
function applyTheme(t) { document.documentElement.dataset.theme = t; store.set('tema', t); }
applyTheme(store.get('tema') || 'light');
const toggleTheme = () => { applyTheme(document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark'); const b = $('#themebtn'); if (b) b.innerHTML = icon(document.documentElement.dataset.theme === 'dark' ? 'sun' : 'moon'); if (S.user) route(); };

/* ---------- login ---------- */
function renderLogin() {
  const feats = [['users', 'Alumnos y matricula', 'Fichas, vacantes y control de deuda'], ['wallet', 'Pensiones y cobranza', 'Cuotas, recibos y caja diaria'], ['trend', 'Indicadores en vivo', 'Morosidad, recaudo y ocupacion']];
  $('#app').innerHTML = `
  <div class="login">
    <div class="login-art">
      <div class="orb o1"></div><div class="orb o2"></div>
      <div class="la-top"><img src="/favicon.svg" alt=""><span>Premium ERP</span></div>
      <div class="la-mid">
        <h1>Toda tu institucion educativa, <span>en un solo lugar</span></h1>
        <p>Gestiona matriculas, pensiones y caja con informacion clara y al instante, desde cualquier sede.</p>
        <div class="la-feats">${feats.map(f => `<div class="feat"><div class="chip">${icon(f[0], 20)}</div><div><b>${f[1]}</b><span>${f[2]}</span></div></div>`).join('')}</div>
      </div>
      <div class="la-foot">Premium ERP Colegio &middot; Multiempresa y multisucursal</div>
    </div>
    <div class="login-box">
      <button class="iconbtn login-theme" id="themebtn" title="Cambiar tema" type="button">${icon(document.documentElement.dataset.theme === 'dark' ? 'sun' : 'moon')}</button>
      <form id="f">
        <div class="welcome"><h1>Bienvenido</h1><p class="muted">Ingresa con tu usuario del colegio para continuar</p></div>
        <div id="e" class="err hide"></div>
        <label>Usuario<div class="field">${icon('user')}<input name="u" autocomplete="username" required autofocus placeholder="usuario"></div></label>
        <label>Contrasena<div class="field">${icon('lock')}<input name="p" id="pw" type="password" autocomplete="current-password" required placeholder="contrasena"><button class="peek" id="peek" type="button" title="Mostrar u ocultar">${icon('eye')}</button></div></label>
        <button class="btn pri big" id="b">Ingresar</button>
        <p class="muted" style="text-align:center;margin-top:14px">Tu colegio aun no usa Premium ERP? <a href="#" id="reg">Prueba gratis</a></p>
      </form>
    </div>
  </div>`;
  $('#themebtn').onclick = toggleTheme;
  $('#reg').onclick = ev => { ev.preventDefault(); abrirRegistro(); };
  aplicarMarca().then(m => { if (m && $('.welcome h1')) { $('.welcome h1').textContent = m.nombreApp || m.nombre || 'Bienvenido'; if (m.logoUrl && /^https?:/.test(m.logoUrl)) { const i = $('.la-top img'); if (i) i.src = m.logoUrl; } const sp = $('.la-top span'); if (sp && (m.nombreApp || m.nombre)) sp.textContent = m.nombreApp || m.nombre; } });
  $('#peek').onclick = () => { const p = $('#pw'), v = p.type === 'password'; p.type = v ? 'text' : 'password'; $('#peek').innerHTML = icon(v ? 'eyeoff' : 'eye'); };
  $('#f').onsubmit = async ev => {
    ev.preventDefault(); const f = ev.target, b = $('#b'); b.disabled = true; b.textContent = 'Ingresando...'; $('#e').classList.add('hide');
    try { await login(f.u.value.trim(), f.p.value); await start(); }
    catch (e) { $('#e').textContent = e.message; $('#e').classList.remove('hide'); b.disabled = false; b.textContent = 'Ingresar'; }
  };
}

/* ---------- shell y rutas ---------- */
const ROUTES = [
  { id: 'panel', t: 'Panel', g: 'Principal', ic: 'grid', show: () => true, fn: vPanel },
  { id: 'tablero', t: 'Tablero', g: 'Principal', ic: 'trend', sub: 'Indicadores clave de tu rol', show: () => can('reportes.read') || can('asistencia.read'), fn: vTablero },
  { id: 'alumnos', t: 'Alumnos', g: 'Academico', ic: 'users', sub: 'Fichas, apoderados y estado de cuenta', show: () => can('alumnos.read'), fn: vAlumnos },
  { id: 'matricula', mod: 'ACADEMICO', t: 'Matricula', g: 'Academico', ic: 'clip', sub: 'Matriculas del anio y vacantes por seccion', show: () => can('matricula.read'), fn: vMatricula },
  { id: 'asistencia', mod: 'ACADEMICO', t: 'Asistencia', g: 'Academico', ic: 'cal', sub: 'Registro diario por seccion', show: () => can('asistencia.read'), fn: vAsistencia },
  { id: 'notas', mod: 'ACADEMICO', t: 'Notas', g: 'Academico', ic: 'book', sub: 'Registro de notas por curso y periodo, libretas', show: () => can('notas.read'), fn: vNotas },
  { id: 'horarios', mod: 'ACADEMICO', t: 'Horarios', g: 'Academico', ic: 'cal', sub: 'Horario de clases por seccion y docente', show: () => can('academico.read'), fn: vHorarios },
  { id: 'reportes', t: 'Reportes', g: 'Principal', ic: 'clip', sub: 'Exporta a Excel o PDF y programa envios', show: () => can('reportes.read'), fn: vReportes },
  { id: 'admision', mod: 'ADMISION', t: 'Admision', g: 'Admision', ic: 'funnel', sub: 'Prospectos, seguimiento y conversion a matricula', show: () => can('crm.read'), fn: vAdmision },
  { id: 'finanzas', mod: 'FINANZAS', t: 'Finanzas', g: 'Finanzas', ic: 'wallet', sub: 'Morosidad, conceptos y generacion de cuotas', show: () => can('finanzas.read'), fn: vFinanzas },
  { id: 'caja', mod: 'FINANZAS', t: 'Caja y cobranza', g: 'Finanzas', ic: 'till', sub: 'Apertura, cobros, recibos y cierre', show: () => can('caja.manage'), fn: vCaja },
  { id: 'facturacion', mod: 'FINANZAS', t: 'Facturacion SUNAT', g: 'Finanzas', ic: 'wallet', sub: 'Boletas, facturas y notas de credito electronicas', show: () => can('facturacion.read'), fn: vFacturacion },
  { id: 'compras', mod: 'CONTABILIDAD', t: 'Compras', g: 'Finanzas', ic: 'wallet', sub: 'Proveedores y cuentas por pagar', show: () => can('finanzas.read'), fn: vCompras },
  { id: 'bancos', mod: 'FINANZAS', t: 'Bancos', g: 'Finanzas', ic: 'building', sub: 'Cuentas bancarias y conciliacion', show: () => can('finanzas.read'), fn: vBancos },
  { id: 'contabilidad', mod: 'CONTABILIDAD', t: 'Contabilidad', g: 'Finanzas', ic: 'book', sub: 'Libro diario, mayor, balance y resultados', show: () => can('contabilidad.read'), fn: vContabilidad },
  { id: 'personal', mod: 'RRHH', t: 'Personal', g: 'Recursos humanos', ic: 'users', sub: 'Empleados, asistencia, ausencias y planilla', show: () => can('rrhh.read'), fn: vPersonal },
  { id: 'portal', mod: 'COMUNICACIONES', t: 'Mi portal', g: 'Familia', ic: 'cap', sub: 'Notas, asistencia, deudas y horario', show: () => can('portal.read'), fn: vPortal },
  { id: 'comunicaciones', mod: 'COMUNICACIONES', t: 'Comunicaciones', g: 'Comunicaciones', ic: 'book', sub: 'Comunicados, agenda y mensajes', show: () => can('comunicaciones.read'), fn: vComunicaciones },
  { id: 'analitica', mod: 'IA', t: 'Analitica IA', g: 'Inteligencia artificial', ic: 'trend', sub: 'Alertas explicables de riesgo, morosidad y admision', show: () => can('ia.read'), fn: vAnalitica },
  { id: 'asistente', mod: 'IA', t: 'Asistente', g: 'Inteligencia artificial', ic: 'user', sub: 'Consultas rapidas sobre tus datos', show: () => can('ia.asistente'), fn: vAsistente },
  { id: 'cuenta', t: 'Mi cuenta', g: 'Principal', ic: 'user', sub: 'Cambiar mi contrasena', show: () => true, fn: vCuenta },
  { id: 'config', t: 'Configuracion', g: 'Administracion', ic: 'building', sub: 'Usuarios, anio escolar, secciones, cursos y sedes', show: () => can('usuarios.read') || can('academico.manage') || can('sucursales.manage'), fn: vConfig },
  { id: 'suscripcion', t: 'Mi plan', g: 'Administracion', ic: 'wallet', sub: 'Plan, uso, facturas y marca del colegio', show: () => !isSuper() && (can('suscripcion.read') || bloqueado()), fn: vSuscripcion },
  { id: 'saas', saas: true, t: 'Tablero', g: 'Consola SaaS', ic: 'grid', sub: 'Resumen de la plataforma, alertas y metricas', show: () => isSuper() && can('saas.manage'), fn: vSaas },
  { id: 'saas-colegios', saas: true, t: 'Colegios', g: 'Consola SaaS', ic: 'building', sub: 'Colegios clientes de la plataforma', show: () => isSuper() && can('saas.manage'), fn: vSaasColegios },
  { id: 'saas-colegio', saas: true, parent: 'saas-colegios', hide: true, t: 'Ficha del colegio', g: 'Consola SaaS', ic: 'building', sub: 'Suscripcion, uso, facturas y soporte', show: () => isSuper() && can('saas.manage'), fn: vSaasColegio },
  { id: 'saas-suscripciones', saas: true, t: 'Suscripciones', g: 'Consola SaaS', ic: 'clip', sub: 'Estado y renovacion de cada colegio', show: () => isSuper() && can('saas.manage'), fn: vSaasSuscripciones },
  { id: 'saas-facturacion', saas: true, t: 'Facturacion SaaS', g: 'Consola SaaS', ic: 'wallet', sub: 'Cobros del servicio a los colegios', show: () => isSuper() && can('saas.manage'), fn: vSaasFacturacion },
  { id: 'saas-planes', saas: true, t: 'Planes', g: 'Consola SaaS', ic: 'coins', sub: 'Precios, limites y modulos de cada plan', show: () => isSuper() && can('saas.manage'), fn: vSaasPlanes },
  { id: 'saas-auditoria', saas: true, t: 'Auditoria', g: 'Plataforma', ic: 'eye', sub: 'Bitacora de acciones de todos los colegios', show: () => isSuper() && can('saas.manage'), fn: vSaasAuditoria },
  { id: 'saas-sistema', saas: true, t: 'Sistema', g: 'Plataforma', ic: 'lock', sub: 'Estado del servicio, base de datos y facturacion electronica', show: () => isSuper() && can('saas.manage'), fn: vSaasSistema }
];
const visible = r => isSuper() ? ((!!r.saas || r.id === 'cuenta') && r.show()) : (!r.saas && (bloqueado() ? r.id === 'suscripcion' : (r.show() && modOk(r.mod))));
async function planCambio() {
  const antes = bloqueado(); await cargarPlan();
  if (S.user && $('#shell') && antes !== bloqueado()) { renderShell(); location.hash = bloqueado() ? '#/suscripcion' : '#/panel'; route(); }
}
async function start() {
  if (!S.user) { try { S.user = await get('/auth/me'); } catch (e) { return renderLogin(); } }
  if (!S.user) return renderLogin();
  if (isSuper()) S.empresaId = null;
  await cargarPlan();
  if (bloqueado()) location.hash = '#/suscripcion';
  renderShell(); route();
}
function bannerSoporte() {
  const sp = soporteActivo(); if (!sp) return '';
  return `<div class="sop-bar"><span>${icon('alert', 16)} <b>Modo soporte:</b> estas dentro de <b>${h(sp.colegio)}</b> como ${h(sp.usuario)}. Todo lo que hagas queda en la auditoria.</span><button class="btn sm" id="salirsop">Salir del colegio</button></div>`;
}
function renderShell() {
  const ORD = { 'Consola SaaS': 0, 'Plataforma': 1, 'Principal': 2 };
  const u = S.user, items = ROUTES.filter(visible).sort((x, y) => isSuper() ? (ORD[x.g] ?? 9) - (ORD[y.g] ?? 9) : 0), dark = document.documentElement.dataset.theme === 'dark';
  const ini = ((u.nombres || '?')[0] + ((u.apellidos || '')[0] || '')).toUpperCase();
  let nav = '', last = '';
  items.filter(r => !r.hide).forEach(r => { if (r.g !== last) { nav += `<div class="grp">${h(r.g)}</div>`; last = r.g; } nav += `<a href="#/${r.id}" data-r="${r.id}" title="${h(r.t)}">${icon(r.ic, 19)}<span>${h(r.t)}</span></a>`; });
  $('#app').innerHTML = `<div class="shell ${store.get('mini') === '1' ? 'mini' : ''} ${isSuper() ? 'saas' : ''}" id="shell">
    <aside class="side"><div class="brand"><img src="/favicon.svg" alt=""><span>${isSuper() ? 'Consola SaaS' : 'Premium ERP'}</span><button class="collapse" id="collapse" title="Contraer menu">${icon('left', 16)}</button></div>
      <nav class="nav">${nav}</nav>
      <div class="who"><div class="av">${h(ini)}</div><div class="meta"><b>${h(u.nombres)} ${h(u.apellidos || '')}</b><small>${h((u.roles || []).join(', '))}</small></div>
        <div class="acts"><button id="out" title="Cerrar sesion">${icon('logout', 17)}</button></div></div></aside>
    <section class="main">${bannerSoporte()}<div class="top"><button class="iconbtn" id="burger" title="Menu">${icon('menu')}</button>
      <div class="ttl"><h1 id="title"></h1><small id="sub"></small></div><span class="sp"></span><div class="bar" id="topr"></div>
      <button class="iconbtn" id="themebtn" title="Cambiar tema">${icon(dark ? 'sun' : 'moon')}</button></div>
      <div class="content" id="view"></div></section></div>`;
  $('#out').onclick = () => logout();
  const ss = $('#salirsop'); if (ss) ss.onclick = () => salirSoporte();
  $('#themebtn').onclick = toggleTheme;
  $('#collapse').onclick = () => { const s = $('#shell'); s.classList.toggle('mini'); store.set('mini', s.classList.contains('mini') ? '1' : '0'); $('#collapse').innerHTML = icon(s.classList.contains('mini') ? 'right' : 'left', 16); };
  $('#burger').onclick = () => $('#shell').classList.toggle('nav-open');
  $('.main').onclick = () => $('#shell').classList.remove('nav-open');
}
async function route() {
  if (!S.user || !$('#view')) return;
  $('#shell').classList.remove('nav-open');
  const id = (location.hash.replace('#/', '') || (isSuper() ? 'saas' : 'panel')).split('?')[0];
  const r = ROUTES.find(x => x.id === id && visible(x)) || ROUTES.find(visible) || ROUTES[0];
  document.querySelectorAll('.nav a').forEach(a => a.classList.toggle('on', a.dataset.r === (r.parent || r.id)));
  $('#title').textContent = r.t;
  $('#sub').textContent = r.sub || new Date().toLocaleDateString('es-PE', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  $('#topr').innerHTML = '';
  $('#view').innerHTML = '<div class="spin">Cargando...</div>';
  try { if (!isSuper()) await cargarAnios(); await r.fn($('#view')); } catch (e) { if (e.status !== 401) $('#view').innerHTML = `<div class="err">${h(e.message)}</div>`; }
}
window.addEventListener('hashchange', route);
async function cargarAnios() {
  if (!can('academico.read')) return;
  S.anios = await get('/academico/anios');
  if (!S.anios.find(a => a.id === S.anioId)) { const a = S.anios.find(x => x.estado === 'ACTIVO') || S.anios[0]; S.anioId = a ? a.id : null; }
}
const anioSelect = () => `<select id="anio" title="Anio escolar">${S.anios.map(a => `<option value="${a.id}" ${a.id === S.anioId ? 'selected' : ''}>${h(a.nombre)}${a.estado === 'ACTIVO' ? ' (activo)' : ''}</option>`).join('')}</select>`;
const bindAnio = () => { const s = $('#anio'); if (s) s.onchange = e => { S.anioId = Number(e.target.value); route(); }; };

/* ---------- panel (dashboard) ---------- */
const MESES = ['Ene', 'Feb', 'Mar', 'Abr', 'May', 'Jun', 'Jul', 'Ago', 'Sep', 'Oct', 'Nov', 'Dic'];
const MESES_L = ['Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio', 'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre'];
const MEDIOS = { EFECTIVO: 'Efectivo', YAPE: 'Yape', PLIN: 'Plin', TRANSFERENCIA: 'Transferencia', TARJETA: 'Tarjeta', DEPOSITO: 'Deposito' };
async function vPanel(v) {
  $('#topr').innerHTML = S.anios.length ? anioSelect() : ''; bindAnio();
  const q = async (ok, f) => { if (!ok) return null; try { return await f(); } catch (e) { return null; } };
  const fin = can('finanzas.read'), anio = S.anioId;
  const [als, mats, mor, caja, vac, cuotas, pagos] = await Promise.all([
    q(can('alumnos.read'), () => get('/alumnos?estado=ACTIVO&limite=1000')),
    q(can('matricula.read') && anio, () => get('/matriculas?estado=MATRICULADO&anioId=' + anio)),
    q(fin, () => get('/finanzas/morosidad')),
    q(can('caja.manage'), () => get('/cobranza/caja/actual')),
    q(can('matricula.read') && anio, () => get('/matriculas/vacantes?anioId=' + anio)),
    q(fin && anio, () => get('/finanzas/cuotas?anioId=' + anio)),
    q(fin, () => get('/cobranza/pagos?estado=ACTIVO&limite=500'))]);

  /* calculos */
  const hoy = new Date(); hoy.setHours(0, 0, 0, 0);
  const dias = f => { const [y, m, d] = String(f).slice(0, 10).split('-').map(Number); return Math.floor((hoy - new Date(y, m - 1, d)) / 864e5); };
  const act = (cuotas || []).filter(c => c.estado !== 'ANULADA');
  const cobrado = act.reduce((s, c) => s + Number(c.montoPagado), 0);
  const saldoPend = act.filter(c => c.estado === 'PENDIENTE' || c.estado === 'PARCIAL');
  const vencido = saldoPend.filter(c => c.vencida).reduce((s, c) => s + Number(c.saldo), 0);
  const porVencer = saldoPend.filter(c => !c.vencida).reduce((s, c) => s + Number(c.saldo), 0);
  const facturado = cobrado + vencido + porVencer;
  const pctCobro = facturado ? Math.round(100 * cobrado / facturado) : 0;
  const cap = (vac || []).reduce((s, x) => s + x.capacidad, 0), ocup = (vac || []).reduce((s, x) => s + x.matriculados, 0);
  const deuda = (mor || []).reduce((s, m) => s + Number(m.deudaVencida), 0);

  const k = (ic, l, n, s, c) => `<div class="card kpi ${c || ''}"><div class="chip">${icon(ic, 22)}</div><div><div class="l">${l}</div><div class="n">${n}</div><div class="s">${s}</div></div></div>`;
  const hr = hoy.getHours(), saludo = hr < 12 ? 'Buenos dias' : hr < 19 ? 'Buenas tardes' : 'Buenas noches';
  const acciones = [can('alumnos.manage') ? '<a class="btn pri" href="#/alumnos">' + icon('plus', 16) + 'Nuevo alumno</a>' : '', can('matricula.manage') ? '<a class="btn wh" href="#/matricula">' + icon('clip', 16) + 'Matricular</a>' : '', can('caja.manage') ? '<a class="btn ol" href="#/caja">' + icon('till', 16) + 'Cobrar</a>' : ''].join('');
  const modulos = [['alumnos.read', 'Alumnos'], ['matricula.read', 'Matricula'], ['asistencia.read', 'Asistencia'], ['notas.read', 'Notas'], ['finanzas.read', 'Finanzas'], ['caja.manage', 'Caja']].filter(m => can(m[0])).map(m => m[1]);
  let colegio = ''; try { const em = await get('/empresas/mi-empresa'); colegio = (em && (em.razonSocial || em.nombre)) || ''; } catch (e) { /* sin nombre */ }
  const marcaApp = (S.plan && S.plan.nombreApp) || '';
  const fecha = hoy.toLocaleDateString('es-PE', { weekday: 'long', day: 'numeric', month: 'long' });
  let html = `<div class="hero hero2"><div class="hero-txt"><span class="hero-tag">${icon('cap', 14)} Sistema ERP para colegios</span>
    <h2>${h(marcaApp || 'Colegio ERP Cloud')}</h2>
    <p class="hero-d">Administra alumnos, matriculas, asistencia, notas y cobranza${colegio ? ' de ' + h(colegio) : ''} desde un solo lugar.</p>
    ${modulos.length ? `<div class="hero-chips">${modulos.map(m => `<span>${icon('check', 12)} ${h(m)}</span>`).join('')}</div>` : ''}
    <p class="hero-hi">${saludo}, <b>${h(S.user.nombres)}</b>. ${fecha}${fin && mor ? ` &middot; ${mor.length ? mor.length + ' alumnos con deuda vencida' : 'sin morosidad'}` : ''}</p>
    <div class="acts">${acciones}</div></div><div class="hero-art">${heroArt()}</div></div>`;
  const hoyS = hoy.getFullYear() + '-' + String(hoy.getMonth() + 1).padStart(2, '0') + '-' + String(hoy.getDate()).padStart(2, '0');
  const pagosHoy = (pagos || []).filter(p => String(p.fecha).slice(0, 10) === hoyS);
  const totalHoy = pagosHoy.reduce((s2, p) => s2 + Number(p.montoTotal), 0);
  const tarjetas = [];
  if (mats || als) tarjetas.push(kpi2('blue', 'users', 'Alumnos matriculados', mats ? mats.length : als.length, vac ? (cap ? Math.round(100 * ocup / cap) : 0) + '%' : String(als ? als.length : ''), vac ? 'de ocupacion de vacantes' : 'alumnos activos'));
  if (cuotas) tarjetas.push(kpi2('green', 'coins', 'Recaudado del anio', money(cobrado), pctCobro + '%', 'de lo facturado'));
  if (pagos) tarjetas.push(kpi2('amber', 'till', 'Cobrado hoy', money(totalHoy), String(pagosHoy.length), 'recibos hoy' + (can('caja.manage') ? ' - caja ' + (caja ? 'abierta' : 'cerrada') : '')));
  if (mor) tarjetas.push(kpi2('red', 'alert', 'Deuda vencida', money(deuda), String(mor.length), mor.length === 1 ? 'alumno moroso' : 'alumnos morosos'));
  if (als && tarjetas.length < 4 && !fin) tarjetas.push(kpi2('green', 'cap', 'Alumnos activos', als.length, String(mats ? mats.length : ''), 'matriculados este anio'));
  html += `<div class="kpis">${tarjetas.slice(0, 4).join('')}</div>`;

  if (cuotas) {
    const porMes = {}; act.forEach(c => { const k2 = String(c.fechaVencimiento).slice(0, 7); (porMes[k2] = porMes[k2] || { c: 0, p: 0 }); porMes[k2].c += Number(c.montoPagado); if (c.estado === 'PENDIENTE' || c.estado === 'PARCIAL') porMes[k2].p += Number(c.saldo); });
    const meses = Object.keys(porMes).sort();
    const S1 = 'var(--s1)', S2 = 'var(--s2)', S3 = 'var(--s3)';
    html += `<div class="row2"><div class="card"><div class="hd"><div><h2>Cobranza por mes de vencimiento</h2><p>Lo cobrado y lo que falta cobrar de cada mes del anio</p></div></div>
      ${meses.length ? chartStacked(meses.map(m => { const [y, mm] = m.split('-'); return { label: MESES[Number(mm) - 1], full: MESES_L[Number(mm) - 1] + ' ' + y, v: [porMes[m].c, porMes[m].p] }; }), [{ name: 'Cobrado', color: S1 }, { name: 'Por cobrar', color: S2 }]) : '<div class="empty">Genera cuotas para ver la cobranza</div>'}</div>
      <div class="card"><div class="hd"><div><h2>Estado de la cartera</h2><p>Total facturado del anio: ${money(facturado)}</p></div></div>
      ${chartDonut([{ name: 'Cobrado', value: cobrado, color: S1 }, { name: 'Vencido', value: vencido, color: S2 }, { name: 'Por vencer', value: porVencer, color: S3 }], { big: pctCobro + '%', sub: 'cobrado' })}</div></div>`;
  }
  html += '<div class="row3">';
  if (vac) html += `<div class="card"><div class="hd"><div><h2>Ocupacion por seccion</h2><p>Matriculados sobre la capacidad</p></div></div>${chartHBars(vac.map(x => ({ label: x.grado + ' ' + x.seccion, sub: x.nivel, value: x.matriculados, max: x.capacidad, text: x.matriculados + '/' + x.capacidad, tip: tipRows(x.nivel + ' - ' + x.grado + ' ' + x.seccion, [{ k: 'Matriculados', v: x.matriculados, c: 'var(--s1)' }, { k: 'Capacidad', v: x.capacidad }, { k: 'Disponibles', v: x.disponibles }]) })))}</div>`;
  if (cuotas) {
    const tr = [['1 a 30 dias', 1, 30, 'var(--q1)'], ['31 a 60 dias', 31, 60, 'var(--q2)'], ['61 a 90 dias', 61, 90, 'var(--q3)'], ['Mas de 90 dias', 91, 1e9, 'var(--q4)']];
    const venc = saldoPend.filter(c => c.vencida);
    const rows = tr.map(t => { const s = venc.filter(c => { const d = dias(c.fechaVencimiento); return d >= t[1] && d <= t[2]; }); const m = s.reduce((a, c) => a + Number(c.saldo), 0); return { label: t[0], value: m, text: money(m), color: t[3], tip: tipRows(t[0], [{ k: 'Deuda', v: money(m), c: t[3] }, { k: 'Cuotas', v: s.length }]) }; });
    html += `<div class="card"><div class="hd"><div><h2>Antiguedad de la deuda</h2><p>Deuda vencida segun dias de atraso</p></div></div>${venc.length ? chartHBars(rows) : '<div class="empty">Sin deuda vencida</div>'}</div>`;
  }
  if (pagos) {
    const por = {}; pagos.forEach(p => { por[p.medio] = (por[p.medio] || { m: 0, n: 0 }); por[p.medio].m += Number(p.montoTotal); por[p.medio].n++; });
    const rows = Object.entries(por).sort((a, b) => b[1].m - a[1].m).map(([k2, x]) => ({ label: MEDIOS[k2] || k2, value: x.m, text: money(x.m), tip: tipRows(MEDIOS[k2] || k2, [{ k: 'Cobrado', v: money(x.m), c: 'var(--s1)' }, { k: 'Recibos', v: x.n }]) }));
    html += `<div class="card"><div class="hd"><div><h2>Ingresos por medio de pago</h2><p>${pagos.length} recibos vigentes</p></div></div>${chartHBars(rows)}</div>`;
  }
  html += '</div>';
  if (mor && mor.length) html += `<div class="card"><div class="hd"><div><h2>Mayores deudas vencidas</h2><p>Alumnos con mayor monto pendiente de pago</p></div><span style="flex:1"></span>${can('finanzas.read') ? '<a class="btn sm" href="#/finanzas">Ver morosidad</a>' : ''}</div><div class="tw"><table><tr><th>Alumno</th><th>Apoderado</th><th class="r">Cuotas</th><th class="r">Atraso (dias)</th><th class="r">Deuda</th></tr>
    ${mor.slice(0, 5).map(m => `<tr><td><b>${h(m.alumno)}</b></td><td>${h(m.apoderado || '-')}</td><td class="r">${m.cuotasVencidas}</td><td class="r">${m.diasMaxAtraso}</td><td class="r"><b>${money(m.deudaVencida)}</b></td></tr>`).join('')}</table></div></div>`;
  v.innerHTML = html;
}

/* ---------- alumnos ---------- */
async function vAlumnos(v) {
  $('#topr').innerHTML = can('alumnos.manage') ? '<button class="btn" id="importar">Importar Excel</button> <button class="btn pri" id="nuevo">+ Nuevo alumno</button>' : '';
  v.innerHTML = `<div class="card"><div class="bar"><input id="q" placeholder="Buscar por nombre, DNI o codigo..." style="min-width:280px">
    <select id="est"><option value="">Todos</option><option value="ACTIVO" selected>Activos</option><option value="RETIRADO">Retirados</option><option value="EGRESADO">Egresados</option></select></div>
    <div id="lst" class="tw" style="margin-top:12px"></div></div>`;
  const load = async () => {
    const l = await get('/alumnos?limite=300&estado=' + $('#est').value + '&q=' + encodeURIComponent($('#q').value.trim()));
    $('#lst').innerHTML = l.length ? `<table><tr><th>Codigo</th><th>Documento</th><th>Alumno</th><th>Nacimiento</th><th>Telefono</th><th>Estado</th><th></th></tr>
      ${l.map(a => `<tr><td>${h(a.codigo)}</td><td>${h(a.tipoDoc)} ${h(a.nroDoc)}</td><td><b>${h(a.apellidoPaterno)} ${h(a.apellidoMaterno || '')}</b>, ${h(a.nombres)}</td><td>${fdate(a.fechaNacimiento)}</td><td>${h(a.telefono || '')}</td><td>${estTag(a.estado)}</td><td class="r"><button class="btn sm" data-id="${a.id}">Ver ficha</button></td></tr>`).join('')}</table>` : '<div class="empty">No hay alumnos con ese criterio</div>';
    $('#lst').querySelectorAll('[data-id]').forEach(b => b.onclick = () => fichaAlumno(Number(b.dataset.id)).catch(fail));
  };
  let t; $('#q').oninput = () => { clearTimeout(t); t = setTimeout(() => load().catch(fail), 300); }; $('#est').onchange = () => load().catch(fail);
  if ($('#nuevo')) $('#nuevo').onclick = () => formAlumno(load);
  if ($('#importar')) $('#importar').onclick = () => formImportar(load);
  await load();
}
function formImportar(after) {
  modal('Importar alumnos desde Excel', `<p class="muted">Suba un archivo .xlsx con las columnas de la plantilla. Los documentos que ya existen se omiten. Si completa las columnas del apoderado, tambien se crea y se vincula como apoderado principal.</p>
    <div class="bar"><button class="btn" id="pl" type="button">Descargar plantilla</button></div>
    <form id="fi"><div class="form"><label class="full">Archivo (.xlsx)<input type="file" name="archivo" accept=".xlsx" required></label>
    <label class="full"><span><input type="checkbox" name="sv" checked> Solo validar (no guardar nada)</span></label></div>
    <div id="fe" class="err hide"></div><div id="rs"></div>
    <div class="bar"><span class="sp"></span><button class="btn pri" id="go">Procesar</button></div></form>`, { onMount: b => {
    b.querySelector('#pl').onclick = () => descargar('/alumnos/importar/plantilla', 'plantilla-alumnos.xlsx').catch(fail);
    b.querySelector('#fi').onsubmit = async ev => {
      ev.preventDefault(); const f = ev.target, fd = new FormData(); fd.append('archivo', f.archivo.files[0]);
      const sv = f.sv.checked, go = b.querySelector('#go'); go.disabled = true;
      try {
        const r = await subir('/alumnos/importar?soloValidar=' + sv, fd);
        b.querySelector('#rs').innerHTML = `<div class="card"><b>${sv ? 'Validacion' : 'Importacion'}:</b> ${r.filas} filas, ${r.creados} ${sv ? 'validas' : 'creadas'}, ${r.omitidos} ya existian, ${r.apoderadosVinculados || 0} con apoderado, ${r.errores.length} con error
          ${r.errores.length ? '<div class="tw"><table><tr><th>Fila</th><th>Problema</th></tr>' + r.errores.map(x => `<tr><td>${x.fila}</td><td>${h(x.mensaje)}</td></tr>`).join('') + '</table></div>' : ''}</div>`;
        if (!sv && r.creados) { toast(r.creados + ' alumnos importados'); after(); }
      } catch (e) { showErr(b, e); } finally { go.disabled = false; }
    };
  } });
}
function formAlumno(after) {
  modal('Nuevo alumno', `<form id="fa"><div class="form">
    <label>Tipo doc.<select name="tipoDoc"><option>DNI</option><option>CE</option><option>PASAPORTE</option><option>PTP</option><option>OTRO</option></select></label>
    <label>Nro. documento<input name="nroDoc" required maxlength="20"></label>
    <label>Nombres<input name="nombres" required></label><label>Apellido paterno<input name="apellidoPaterno" required></label>
    <label>Apellido materno<input name="apellidoMaterno"></label><label>Fecha de nacimiento<input name="fechaNacimiento" type="date" required></label>
    <label>Sexo<select name="sexo"><option value="M">Masculino</option><option value="F">Femenino</option></select></label>
    <label>Telefono<input name="telefono"></label><label>Correo<input name="email" type="email"></label><label>Direccion<input name="direccion"></label></div>
    <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Guardar</button></div></form>`, {
    onMount: (b, close) => b.querySelector('#fa').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); Object.keys(o).forEach(k => { if (o[k] === '') delete o[k]; });
      try { await post('/alumnos', o); close(); toast('Alumno registrado', 'ok'); after(); } catch (e) { showErr(b, e); }
    }
  });
}
async function fichaAlumno(id) {
  const [d, ec, ms] = await Promise.all([get('/alumnos/' + id), can('finanzas.read') ? get('/finanzas/estado-cuenta/' + id).catch(() => null) : null, can('matricula.read') ? get('/matriculas?alumnoId=' + id).catch(() => []) : []]);
  const a = d.alumno;
  modal(`${a.apellidoPaterno} ${a.apellidoMaterno || ''}, ${a.nombres}`, `
    <div class="grid g2"><div><h3>Datos</h3><div class="muted">Codigo</div><b>${h(a.codigo)}</b> ${estTag(a.estado)}
      <div class="muted" style="margin-top:8px">Documento</div>${h(a.tipoDoc)} ${h(a.nroDoc)}
      <div class="muted" style="margin-top:8px">Nacimiento</div>${fdate(a.fechaNacimiento)} &middot; ${a.sexo === 'F' ? 'Femenino' : 'Masculino'}
      <div class="muted" style="margin-top:8px">Contacto</div>${h(a.telefono || '-')} &middot; ${h(a.email || '-')}</div>
    <div><h3>Apoderados</h3>${d.apoderados.length ? d.apoderados.map(p => `<div style="margin-bottom:8px"><b>${h(p.nombres)} ${h(p.apellidoPaterno)}</b> ${p.esPrincipal ? tag('principal', 'info') : ''}<br><span class="muted">${h(p.parentesco)} &middot; ${h(p.telefono || 'sin telefono')}</span></div>`).join('') : '<span class="muted">Sin apoderados registrados</span>'}</div></div>
    <div><h3>Matriculas</h3>${ms.length ? `<table><tr><th>Anio</th><th>Nivel / grado</th><th>Seccion</th><th>Estado</th></tr>${ms.map(m => `<tr><td>${m.anio}</td><td>${h(m.nivel)} - ${h(m.grado)}</td><td>${h(m.seccion)}</td><td>${estTag(m.estado)}</td></tr>`).join('')}</table>` : '<span class="muted">Sin matriculas</span>'}</div>
    ${ec ? `<div><h3>Estado de cuenta</h3><div class="bar" style="margin-bottom:8px">${tag('Pagado ' + money(ec.totalPagado), 'ok')}${tag('Pendiente ' + money(ec.totalPendiente), 'info')}${Number(ec.totalVencido) ? tag('Vencido ' + money(ec.totalVencido), 'bad') : ''}</div>${tablaCuotas(ec.cuotas)}</div>` : ''}`, { wide: true });
}
const tablaCuotas = cs => cs.length ? `<div class="tw"><table><tr><th>Concepto</th><th>Vence</th><th class="r">Monto</th><th class="r">Desc.</th><th class="r">Pagado</th><th class="r">Saldo</th><th>Estado</th></tr>
  ${cs.map(c => `<tr><td>${h(c.descripcion)}</td><td>${fdate(c.fechaVencimiento)} ${c.vencida ? tag('vencida', 'bad') : ''}</td><td class="r">${money(c.monto)}</td><td class="r">${money(c.descuento)}</td><td class="r">${money(c.montoPagado)}</td><td class="r"><b>${money(c.saldo)}</b></td><td>${estTag(c.estado)}</td></tr>`).join('')}</table></div>` : '<span class="muted">Sin cuotas generadas</span>';

/* ---------- matricula ---------- */
async function vMatricula(v) {
  $('#topr').innerHTML = anioSelect() + (can('matricula.manage') ? '<button class="btn pri" id="nuevo">+ Matricular</button>' : ''); bindAnio();
  if (!S.anioId) { v.innerHTML = '<div class="empty card">No hay anio escolar creado.</div>'; return; }
  const [ms, vac] = await Promise.all([get('/matriculas?anioId=' + S.anioId), get('/matriculas/vacantes?anioId=' + S.anioId)]);
  v.innerHTML = `<div class="grid g4">${vac.map(x => `<div class="card kpi ${x.disponibles ? '' : 'bad'}"><div class="l">${h(x.grado)} ${h(x.nivel)} &middot; ${h(x.seccion)}</div><div class="n">${x.matriculados}/${x.capacidad}</div><span class="muted">${x.disponibles} vacantes</span></div>`).join('')}</div>
    <div class="card"><h2>Matriculas del anio (${ms.length})</h2>${ms.length ? `<div class="tw"><table><tr><th>Fecha</th><th>Codigo</th><th>Alumno</th><th>Nivel / grado</th><th>Seccion</th><th>Sede</th><th>Estado</th></tr>
    ${ms.map(m => `<tr><td>${fdate(m.fecha)}</td><td>${h(m.alumnoCodigo)}</td><td><b>${h(m.alumno)}</b></td><td>${h(m.nivel)} - ${h(m.grado)}</td><td>${h(m.seccion)}</td><td>${h(m.sucursal)}</td><td>${estTag(m.estado)}</td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay matriculas</div>'}</div>`;
  if ($('#nuevo')) $('#nuevo').onclick = () => formMatricula(vac);
}
function formMatricula(vac) {
  const libres = vac.filter(x => x.disponibles > 0);
  modal('Nueva matricula', `<form id="fm" style="display:grid;gap:12px">
    <label>Buscar alumno<input id="qa" placeholder="Nombre, DNI o codigo..."></label>
    <label>Alumno<select name="alumnoId" id="sa" required><option value="">Escriba para buscar</option></select></label>
    <label>Seccion (con vacantes)<select name="seccionId" required>${libres.map(x => `<option value="${x.seccionId}">${h(x.nivel)} - ${h(x.grado)} ${h(x.seccion)} (${x.disponibles} vacantes)</option>`).join('')}</select></label>
    <label>Observaciones<input name="observaciones"></label>
    <div id="fe" class="err hide"></div><div id="deu" class="hide"></div>
    <div class="bar"><span class="sp"></span><button class="btn pri">Matricular</button></div></form>`, {
    onMount: (b, close) => {
      let t; b.querySelector('#qa').oninput = e => { clearTimeout(t); t = setTimeout(async () => {
        const l = await get('/alumnos?estado=ACTIVO&limite=30&q=' + encodeURIComponent(e.target.value.trim())).catch(() => []);
        b.querySelector('#sa').innerHTML = l.map(a => `<option value="${a.id}">${h(a.codigo)} - ${h(a.apellidoPaterno)} ${h(a.apellidoMaterno || '')}, ${h(a.nombres)}</option>`).join('') || '<option value="">Sin resultados</option>';
      }, 300); };
      let ignorar = false;
      b.querySelector('#fm').onsubmit = async ev => {
        ev.preventDefault(); const f = ev.target;
        try { await post('/matriculas', { anioEscolarId: S.anioId, alumnoId: Number(f.alumnoId.value), seccionId: Number(f.seccionId.value), observaciones: f.observaciones.value || null, ignorarDeuda: ignorar }); close(); toast('Matricula registrada', 'ok'); route(); }
        catch (e) {
          showErr(b, e);
          if (e.status === 409 && /deuda/i.test(e.message) && can('finanzas.manage')) {
            const d = b.querySelector('#deu'); d.classList.remove('hide');
            d.innerHTML = '<label style="grid-template-columns:auto 1fr;align-items:center"><input type="checkbox" id="ig"> Matricular de todas formas (queda registrado en auditoria)</label>';
            b.querySelector('#ig').onchange = c => { ignorar = c.target.checked; };
          }
        }
      };
    }
  });
}

/* ---------- finanzas ---------- */
async function vFinanzas(v) {
  $('#topr').innerHTML = anioSelect() + '<button class="btn" id="mora">Mora</button> ' + (can('finanzas.manage') ? '<button class="btn pri" id="gen">Generar cuotas</button>' : ''); bindAnio();
  $('#mora').onclick = () => modalMora().catch(fail);
  const [mor, con] = await Promise.all([get('/finanzas/morosidad'), get('/finanzas/conceptos')]);
  const deuda = mor.reduce((s, m) => s + Number(m.deudaVencida), 0);
  v.innerHTML = `<div class="grid g4"><div class="card kpi ${mor.length ? 'bad' : 'ok'}"><div class="l">Alumnos morosos</div><div class="n">${mor.length}</div></div>
    <div class="card kpi ${deuda ? 'bad' : 'ok'}"><div class="l">Deuda vencida</div><div class="n">${money(deuda)}</div></div></div>
    <div class="card"><h2>Morosidad</h2>${mor.length ? `<div class="tw"><table><tr><th>Codigo</th><th>Alumno</th><th>Apoderado</th><th>Telefono</th><th class="r">Cuotas</th><th class="r">Atraso (dias)</th><th class="r">Deuda</th><th></th></tr>
    ${mor.map(m => `<tr><td>${h(m.codigo)}</td><td><b>${h(m.alumno)}</b></td><td>${h(m.apoderado || '-')}</td><td>${h(m.telefono || '-')}</td><td class="r">${m.cuotasVencidas}</td><td class="r">${m.diasMaxAtraso}</td><td class="r"><b>${money(m.deudaVencida)}</b></td><td class="r"><button class="btn sm" data-id="${m.alumnoId}">Estado de cuenta</button></td></tr>`).join('')}</table></div>` : '<div class="empty">Sin morosos.</div>'}</div>
    <div class="card"><div class="bar"><h2 style="margin:0">Conceptos de pago</h2><span class="sp"></span>${can('finanzas.manage') ? '<button class="btn sm" id="nc">+ Concepto</button>' : ''}</div>
    ${con.length ? `<table><tr><th>Codigo</th><th>Nombre</th><th>Tipo</th><th class="r">Monto por defecto</th><th>Estado</th></tr>${con.map(c => `<tr><td>${h(c.codigo)}</td><td>${h(c.nombre)}</td><td>${h(c.tipo)}</td><td class="r">${money(c.montoDefecto)}</td><td>${estTag(c.activo ? 'ACTIVO' : 'INACTIVO')}</td></tr>`).join('')}</table>` : '<div class="empty">Cree conceptos como Matricula o Pension para generar cuotas</div>'}</div>`;
  v.querySelectorAll('[data-id]').forEach(b => b.onclick = () => fichaAlumno(Number(b.dataset.id)).catch(fail));
  if ($('#nc')) $('#nc').onclick = () => modal('Nuevo concepto', `<form id="fc"><div class="form"><label>Codigo<input name="codigo" required maxlength="20"></label><label>Nombre<input name="nombre" required></label>
    <label>Tipo<select name="tipo"><option>MATRICULA</option><option>PENSION</option><option>OTRO</option></select></label><label>Monto por defecto<input name="montoDefecto" type="number" step="0.01" min="0" value="0" required></label></div>
    <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Guardar</button></div></form>`, { onMount: (b, close) => b.querySelector('#fc').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.montoDefecto = Number(o.montoDefecto);
      try { await post('/finanzas/conceptos', o); close(); toast('Concepto creado', 'ok'); route(); } catch (e) { showErr(b, e); } } });
  if ($('#gen')) $('#gen').onclick = () => modal('Generar cuotas del anio', `<form id="fg"><div class="form"><label>Concepto<select name="conceptoId">${con.filter(c => c.activo).map(c => `<option value="${c.id}">${h(c.nombre)} (${money(c.montoDefecto)})</option>`).join('')}</select></label>
    <label>Cantidad de cuotas<input name="cantidad" type="number" min="1" max="12" value="1"></label><label>Primer vencimiento<input name="primerVencimiento" type="date" required></label></div>
    <p class="muted">Se crea una cuota por cada alumno matriculado. Repetir la accion no duplica.</p><div id="fe" class="err hide"></div><div class="bar" style="margin-top:10px"><span class="sp"></span><button class="btn pri">Generar</button></div></form>`, { onMount: (b, close) => b.querySelector('#fg').onsubmit = async ev => {
      ev.preventDefault(); const f = ev.target;
      try { const r = await post('/finanzas/cuotas/generar', { anioEscolarId: S.anioId, conceptoId: Number(f.conceptoId.value), cantidad: Number(f.cantidad.value), primerVencimiento: f.primerVencimiento.value }); close(); toast(`${r.creadas} cuotas creadas, ${r.omitidas} ya existian`, 'ok'); route(); }
      catch (e) { showErr(b, e); } } });
}

/* ---------- caja y cobranza ---------- */
async function vCaja(v) {
  let caja = null; try { caja = await get('/cobranza/caja/actual'); } catch (e) { if (e.status !== 404) throw e; }
  const sucs = caja ? [] : await get('/sucursales').catch(() => []);
  const pagos = can('finanzas.read') ? await get('/cobranza/pagos?limite=30').catch(() => []) : [];
  v.innerHTML = `<div class="card">${caja ? `<div class="bar"><div><h2 style="margin:0">Caja abierta ${estTag('ABIERTA')}</h2><span class="muted">${h(caja.sucursal)} &middot; desde ${fdate(caja.apertura)} ${String(caja.apertura).slice(11, 16)}</span></div><span class="sp"></span>
      <div><div class="muted">Monto inicial</div><b>${money(caja.montoInicial)}</b></div><div><div class="muted">Efectivo cobrado</div><b>${money(caja.cobradoEfectivo)}</b></div><div><div class="muted">Otros medios</div><b>${money(caja.cobradoOtros)}</b></div>
      <button class="btn pri" id="cob">Cobrar</button><button class="btn bad" id="cer">Cerrar caja</button></div>`
    : `<h2>Abrir caja</h2><form id="fo" class="bar"><label>Sede<select name="s">${sucs.map(s => `<option value="${s.id}">${h(s.nombre)}</option>`).join('')}</select></label><label>Monto inicial<input name="m" type="number" step="0.01" min="0" value="0"></label><button class="btn pri" style="align-self:end">Abrir caja</button></form>
      <p class="muted">Para cobrar en efectivo debe tener la caja abierta. Con Yape, transferencia o tarjeta puede cobrar sin caja.</p><div style="margin-top:8px"><button class="btn" id="cob">Cobrar (sin caja)</button></div>`}</div>
    <div class="card"><h2>Ultimos pagos</h2>${pagos.length ? `<div class="tw"><table><tr><th>Recibo</th><th>Fecha</th><th>Alumno</th><th>Medio</th><th class="r">Monto</th><th>Estado</th><th></th></tr>
    ${pagos.map(p => `<tr><td><b>${h(p.numero)}</b></td><td>${fdate(p.fecha)} ${String(p.fecha).slice(11, 16)}</td><td>${h(p.alumno)}</td><td>${h(p.medio)}${p.referencia ? ' <span class="muted">' + h(p.referencia) + '</span>' : ''}</td><td class="r">${money(p.montoTotal)}</td><td>${estTag(p.estado)}</td>
    <td class="r">${p.estado === 'ACTIVO' && can('finanzas.manage') ? `<button class="btn sm bad" data-an="${p.id}">Anular</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay cobros</div>'}</div>`;
  if ($('#fo')) $('#fo').onsubmit = async ev => { ev.preventDefault(); const f = ev.target; try { await post('/cobranza/caja/abrir', { sucursalId: Number(f.s.value), montoInicial: Number(f.m.value) }); toast('Caja abierta', 'ok'); route(); } catch (e) { fail(e); } };
  if ($('#cob')) $('#cob').onclick = () => formCobro();
  if ($('#cer')) $('#cer').onclick = () => modal('Cerrar caja', `<form id="fz"><p>Esperado en efectivo: <b>${money(Number(caja.montoInicial) + Number(caja.cobradoEfectivo))}</b></p><label>Efectivo contado<input name="m" type="number" step="0.01" min="0" required autofocus></label><div id="fe" class="err hide" style="margin-top:10px"></div><div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn pri">Cerrar caja</button></div></form>`,
    { onMount: (b, close) => b.querySelector('#fz').onsubmit = async ev => { ev.preventDefault(); try { const r = await post('/cobranza/caja/cerrar', { montoContado: Number(ev.target.m.value) }); close(); const d = Number(r.diferencia); toast(d === 0 ? 'Caja cuadrada' : 'Caja cerrada con diferencia de ' + money(d), d === 0 ? 'ok' : 'bad'); route(); } catch (e) { showErr(b, e); } } });
  v.querySelectorAll('[data-an]').forEach(b => b.onclick = () => modal('Anular pago', `<form id="fn"><label>Motivo<input name="m" required maxlength="200" autofocus></label><div id="fe" class="err hide" style="margin-top:10px"></div><div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn bad">Anular pago</button></div></form>`,
    { onMount: (bd, close) => bd.querySelector('#fn').onsubmit = async ev => { ev.preventDefault(); try { await post('/cobranza/pagos/' + b.dataset.an + '/anular', { motivo: ev.target.m.value }); close(); toast('Pago anulado', 'ok'); route(); } catch (e) { showErr(bd, e); } } }));
}
function formCobro() {
  modal('Registrar cobro', '<div style="display:grid;gap:12px"><label>Buscar alumno<input id="qa" placeholder="Nombre, DNI o codigo..." autofocus></label><div id="res"></div><div id="det"></div></div>', { wide: true, onMount: (b, close) => {
    let t; b.querySelector('#qa').oninput = e => { clearTimeout(t); t = setTimeout(async () => {
      const q = e.target.value.trim(); if (q.length < 2) { b.querySelector('#res').innerHTML = ''; return; }
      const l = await get('/alumnos?estado=ACTIVO&limite=8&q=' + encodeURIComponent(q)).catch(() => []);
      b.querySelector('#res').innerHTML = l.map(a => `<button class="btn sm" style="margin:0 6px 6px 0" data-a="${a.id}">${h(a.codigo)} &middot; ${h(a.apellidoPaterno)}, ${h(a.nombres)}</button>`).join('') || '<span class="muted">Sin resultados</span>';
      b.querySelectorAll('[data-a]').forEach(x => x.onclick = () => cargarCobro(b, close, Number(x.dataset.a)));
    }, 300); };
  } });
}
async function cargarCobro(b, close, alumnoId) {
  const ec = await get('/finanzas/estado-cuenta/' + alumnoId).catch(e => { fail(e); return null; }); if (!ec) return;
  const pend = ec.cuotas.filter(c => c.estado === 'PENDIENTE' || c.estado === 'PARCIAL');
  b.querySelector('#res').innerHTML = `<div class="note"><b>${h(ec.alumno.nombre)}</b> &middot; pendiente ${money(ec.totalPendiente)}${Number(ec.totalVencido) ? ' &middot; <b>vencido ' + money(ec.totalVencido) + '</b>' : ''}</div>`;
  if (!pend.length) { b.querySelector('#det').innerHTML = '<div class="empty">No tiene cuotas pendientes</div>'; return; }
  b.querySelector('#det').innerHTML = `<div class="tw"><table><tr><th></th><th>Concepto</th><th>Vence</th><th class="r">Saldo</th><th class="r">A pagar</th></tr>
    ${pend.map(c => `<tr><td><input type="checkbox" data-c="${c.id}" ${c.vencida ? 'checked' : ''}></td><td>${h(c.descripcion)}</td><td>${fdate(c.fechaVencimiento)} ${c.vencida ? tag('vencida', 'bad') : ''}</td><td class="r">${money(c.saldo)}</td><td class="r"><input type="number" step="0.01" min="0.01" max="${c.saldo}" value="${c.saldo}" data-m="${c.id}" style="width:110px;text-align:right"></td></tr>`).join('')}</table></div>
    <div class="form" style="margin-top:12px"><label>Medio de pago<select id="medio"><option value="EFECTIVO">Efectivo</option><option>YAPE</option><option>PLIN</option><option>TRANSFERENCIA</option><option>TARJETA</option><option>DEPOSITO</option></select></label><label>Referencia / operacion<input id="ref" maxlength="60"></label></div>
    <div id="fe" class="err hide" style="margin-top:10px"></div><div class="bar" style="margin-top:12px"><b id="tot"></b><span class="sp"></span><button class="btn pri" id="pay">Registrar cobro</button></div>`;
  const tot = () => { let s = 0; b.querySelectorAll('[data-c]:checked').forEach(c => { s += Number(b.querySelector(`[data-m="${c.dataset.c}"]`).value || 0); }); b.querySelector('#tot').textContent = 'Total: ' + money(s); };
  b.querySelectorAll('[data-c],[data-m]').forEach(x => { x.oninput = tot; x.onchange = tot; }); tot();
  b.querySelector('#pay').onclick = async () => {
    const items = [...b.querySelectorAll('[data-c]:checked')].map(c => ({ cuotaId: Number(c.dataset.c), monto: Number(b.querySelector(`[data-m="${c.dataset.c}"]`).value) }));
    if (!items.length) { showErr(b, { message: 'Seleccione al menos una cuota' }); return; }
    try {
      const r = await post('/cobranza/pagos', { alumnoId, medio: b.querySelector('#medio').value, referencia: b.querySelector('#ref').value || null, items });
      close(); modal('Cobro registrado', `<div style="text-align:center;padding:8px"><div class="tag ok">Recibo</div><h1 style="margin:8px 0">${h(r.pago.numero)}</h1><div class="muted">${h(r.pago.alumno)}</div><div style="font-size:28px;font-weight:700;margin:10px 0">${money(r.pago.montoTotal)}</div>
        <div class="tw"><table>${r.detalle.map(d => `<tr><td>${h(d.descripcion)}</td><td class="r">${money(d.monto)}</td></tr>`).join('')}</table></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn" onclick="window.print()">Imprimir</button></div></div>`);
      route();
    } catch (e) { showErr(b, e); }
  };
}

/* ---------- colegios (superadmin) ---------- */
async function vEmpresas(v) {
  const l = await get('/empresas');
  v.innerHTML = `<div class="note">Como superadministrador elige el colegio con el que quieres trabajar. Luego usa el resto del menu.</div>
    <div class="card"><table><tr><th>RUC</th><th>Razon social</th><th>Estado</th><th></th></tr>${l.map(e => `<tr><td>${h(e.ruc)}</td><td><b>${h(e.razonSocial)}</b></td><td>${estTag(e.activo ? 'ACTIVO' : 'INACTIVO')}</td>
    <td class="r"><button class="btn sm ${S.empresaId === e.id ? 'pri' : ''}" data-e="${e.id}">${S.empresaId === e.id ? 'Seleccionado' : 'Trabajar con este colegio'}</button></td></tr>`).join('')}</table></div>`;
  v.querySelectorAll('[data-e]').forEach(b => b.onclick = () => { S.empresaId = Number(b.dataset.e); store.set('eid', S.empresaId); toast('Colegio seleccionado', 'ok'); if (location.hash === '#/panel') route(); else location.hash = '#/panel'; });
}

/* ---------- inicio ---------- */
if (store.get('at')) start(); else renderLogin();
