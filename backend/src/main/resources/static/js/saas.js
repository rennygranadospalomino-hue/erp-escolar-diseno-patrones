/* SaaS: mi plan (colegio), panel de plataforma (superadmin), registro autoservicio y marca por subdominio. Usa utilidades globales de app.js. */
'use strict';
const MODULOS_NOMBRE = { ACADEMICO: 'Academico', FINANZAS: 'Finanzas y cobranza', ADMISION: 'Admision (CRM)', CONTABILIDAD: 'Contabilidad y compras', RRHH: 'Personal y planilla', COMUNICACIONES: 'Comunicaciones y portales', IA: 'Inteligencia artificial', MARCA_BLANCA: 'Marca blanca', SUBDOMINIO: 'Subdominio propio' };
const estSusc = e => tag(e, { ACTIVA: 'ok', TRIAL: 'info', SUSPENDIDA: 'bad', CANCELADA: 'bad', PAGADA: 'ok', PENDIENTE: 'warn', ANULADA: '' }[e] || '');
const lim = v => v == null ? 'Sin limite' : v;

/* ---- plan del colegio: menus segun modulos y bloqueo por suspension ---- */
async function cargarPlan() {
  S.plan = null;
  if (!S.user || isSuper()) return;
  try { S.plan = await get('/suscripcion/mi'); } catch (e) { S.plan = null; }
}
const modOk = f => !f || isSuper() || !S.plan || !S.plan.funciones || S.plan.funciones.includes(f);
const bloqueado = () => !!(S.plan && S.plan.bloqueada);

/* ---- marca blanca por subdominio (pantalla de ingreso) ---- */
async function aplicarMarca() {
  const host = location.hostname, partes = host.split('.');
  if (partes.length < 3 || /^\d+(\.\d+){3}$/.test(host)) return null;
  try {
    const m = await fetch(API + '/public/marca?subdominio=' + encodeURIComponent(partes[0])).then(r => r.ok ? r.json() : null);
    if (!m || !m.encontrada) return null;
    if (m.colorPrimario && /^#[0-9a-fA-F]{6}$/.test(m.colorPrimario)) document.documentElement.style.setProperty('--brand', m.colorPrimario);
    return m;
  } catch (e) { return null; }
}

/* ---- registro autoservicio ---- */
async function abrirRegistro() {
  let planes = []; try { planes = await fetch(API + '/public/planes').then(r => r.json()); } catch (e) { /* sin catalogo */ }
  planes = planes.filter(p => p.codigo !== 'ENTERPRISE');
  modal('Prueba gratis', `<div class="note">Crea tu colegio y usalo sin costo durante el periodo de prueba. Se crea tu usuario administrador y la estructura de niveles y grados del Peru.</div>
    <form id="ff" style="margin-top:12px"><div class="form">
    <label>RUC<input name="ruc" required pattern="\\d{11}" maxlength="11" inputmode="numeric" placeholder="11 digitos"></label>
    <label>Razon social<input name="razonSocial" required maxlength="200"></label>
    <label>Nombre comercial<input name="nombreComercial" maxlength="200"></label>
    <label>Correo<input name="email" type="email" required maxlength="150"></label>
    <label>Telefono<input name="telefono" maxlength="30"></label>
    <label>Plan<select name="planCodigo">${planes.map(p => `<option value="${h(p.codigo)}" ${p.codigo === 'PRO' ? 'selected' : ''}>${h(p.nombre)} - ${money(p.precioMensual)}/mes</option>`).join('')}</select></label>
    <label>Tus nombres<input name="adminNombres" required maxlength="120"></label>
    <label>Tus apellidos<input name="adminApellidos" required maxlength="120"></label>
    <label>Usuario<input name="adminUsername" required minlength="3" maxlength="60" autocomplete="username"></label>
    <label>Contrasena (minimo 8)<input name="adminPassword" type="password" required minlength="8" maxlength="72" autocomplete="new-password"></label>
    <label class="full"><span><input type="checkbox" name="aceptaTerminos" required> Acepto los terminos del servicio</span></label>
    </div><div id="fe" class="err hide" style="margin-top:12px"></div>
    <div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Crear mi colegio</button></div></form>`, {
    wide: true, onMount: (m, close) => {
      m.querySelector('#ff').onsubmit = async ev => {
        ev.preventDefault(); const f = ev.target, o = Object.fromEntries(new FormData(f)); o.aceptaTerminos = f.aceptaTerminos.checked;
        try {
          const r = await api('POST', '/public/registro', o); close();
          toast('Colegio creado. Ingresa con tu usuario ' + r.usuario + '. Prueba hasta ' + fdate(r.pruebaHasta), 'ok');
          const u = document.querySelector('input[name="u"]'); if (u) u.value = r.usuario;
        } catch (e) { showErr(m, e); }
      };
    }
  });
}

/* ---- Mi plan (administrador del colegio) ---- */
async function vSuscripcion(v) {
  $('#topr').innerHTML = '';
  const s = await get('/suscripcion/mi');
  S.plan = s;
  const adm = can('suscripcion.read');
  let fact = [], planes = [];
  if (adm) { try { fact = await get('/suscripcion/facturas'); } catch (e) { fact = []; } }
  try { planes = await get('/suscripcion/planes'); } catch (e) { planes = []; }
  const barra = (uso, max) => {
    if (max == null) return `<b>${uso}</b> <small class="muted">(sin limite)</small>`;
    const p = Math.min(100, Math.round(100 * uso / max)), c = p >= 100 ? 'var(--bad)' : p >= 85 ? 'var(--warn)' : 'var(--brand)';
    return `<b>${uso}</b> de ${max}<div style="background:var(--card2);border-radius:6px;height:8px;margin-top:4px"><div style="width:${p}%;background:${c};height:8px;border-radius:6px"></div></div>`;
  };
  let html = '';
  if (s.bloqueada) html += `<div class="err">${h(s.mensaje || 'El servicio esta suspendido')}${adm ? '' : ' Comunicate con el administrador de tu colegio.'}</div>`;
  else if (s.estado === 'TRIAL') html += `<div class="note">Estas en periodo de prueba hasta el <b>${fdate(s.finPrueba)}</b>. Para continuar despues, solicita la activacion de un plan.</div>`;
  html += `<div class="kpis"><div class="card kpi"><div><div class="l">Plan</div><div class="n">${h(s.planNombre || '-')}</div><div class="s">${estSusc(s.estado || '-')} ${s.ciclo ? h(s.ciclo.toLowerCase()) : ''}</div></div></div>
    <div class="card kpi"><div><div class="l">Precio</div><div class="n">${s.precio ? money(s.precio) : 'Sin costo'}</div><div class="s">${s.proximoCobro ? 'Proximo cobro ' + fdate(s.proximoCobro) : ''}</div></div></div></div>`;
  if (s.uso) {
    html += `<div class="card" style="margin-top:16px"><div class="hd"><div><h2>Uso del plan</h2><p>Alumnos activos, sedes y usuarios del personal</p></div></div>
      <div class="form"><div><small class="muted">Alumnos</small><br>${barra(s.uso.alumnos, s.limites.alumnos)}</div><div><small class="muted">Sedes</small><br>${barra(s.uso.sedes, s.limites.sedes)}</div><div><small class="muted">Usuarios del personal</small><br>${barra(s.uso.usuarios, s.limites.usuarios)}</div></div></div>`;
  }
  html += `<div class="card" style="margin-top:16px"><div class="hd"><div><h2>Planes disponibles</h2><p>Para cambiar de plan, contacta al soporte de la plataforma</p></div></div><div class="tw"><table><tr><th>Plan</th><th>Precio mensual</th><th>Alumnos</th><th>Sedes</th><th>Usuarios</th><th>Incluye</th></tr>
    ${planes.map(p => `<tr><td><b>${h(p.nombre)}</b>${p.codigo === s.plan ? ' ' + tag('Tu plan', 'info') : ''}<br><small class="muted">${h(p.descripcion || '')}</small></td><td>${money(p.precioMensual)}</td><td>${lim(p.maxAlumnos)}</td><td>${lim(p.maxSedes)}</td><td>${lim(p.maxUsuarios)}</td><td><small>${p.funciones.map(f => h(MODULOS_NOMBRE[f] || f)).join(', ')}</small></td></tr>`).join('')}</table></div></div>`;
  if (adm) {
    const hoy = hoyIso();
    html += `<div class="card" style="margin-top:16px"><div class="hd"><div><h2>Facturas del servicio</h2><p>Si una factura vence y pasan ${7} dias sin pagarse, el servicio se suspende</p></div></div>
      ${fact.length ? `<div class="tw"><table><tr><th>Periodo</th><th>Vence</th><th class="r">Monto</th><th>Estado</th><th>Pago</th></tr>${fact.map(f => `<tr><td>${fdate(f.periodoDesde)} al ${fdate(f.periodoHasta)}</td><td>${fdate(f.vence)}${f.estado === 'PENDIENTE' && String(f.vence) < hoy ? ' ' + tag('vencida', 'bad') : ''}</td><td class="r">${money(f.monto)}</td><td>${estSusc(f.estado)}</td><td>${f.pagadaEn ? fdate(f.pagadaEn) + ' ' + h(f.medio || '') : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay facturas</div>'}</div>`;
    if (can('empresa.editar')) html += `<div class="card" style="margin-top:16px"><div class="hd"><div><h2>Marca del colegio</h2><p>Subdominio, nombre, color y logo (segun tu plan)</p></div><button class="btn" id="marca">Configurar</button></div></div>`;
  }
  v.innerHTML = html;
  if ($('#marca')) $('#marca').onclick = async () => {
    const m = await get('/suscripcion/marca'), mb = modOk('MARCA_BLANCA'), sd = modOk('SUBDOMINIO');
    modal('Marca del colegio', `<form id="ff"><div class="form">
      <label>Subdominio ${sd ? '' : '(no incluido en tu plan)'}<input name="subdominio" value="${h(m.subdominio || '')}" ${sd ? '' : 'disabled'} maxlength="40" placeholder="micolegio"></label>
      <label>Nombre en la pantalla de ingreso ${mb ? '' : '(no incluido)'}<input name="nombreApp" value="${h(m.nombreApp || '')}" ${mb ? '' : 'disabled'} maxlength="80"></label>
      <label>Color principal ${mb ? '' : '(no incluido)'}<input name="colorPrimario" type="color" value="${h(m.colorPrimario || '#1f4fa8')}" ${mb ? '' : 'disabled'}></label>
      <label>Logo (direccion https) ${mb ? '' : '(no incluido)'}<input name="logoUrl" value="${h(m.logoUrl || '')}" ${mb ? '' : 'disabled'} maxlength="300"></label>
      </div><div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Guardar</button></div></form>`, {
      onMount: (b, close) => {
        b.querySelector('#ff').onsubmit = async ev => {
          ev.preventDefault(); const f = ev.target;
          const o = { subdominio: sd ? f.subdominio.value : (m.subdominio || null), nombreApp: mb ? f.nombreApp.value : (m.nombreApp || null), colorPrimario: mb ? f.colorPrimario.value : (m.colorPrimario || null), logoUrl: mb ? f.logoUrl.value : (m.logoUrl || null) };
          try { await api('PUT', '/suscripcion/marca', o); close(); toast('Marca guardada', 'ok'); } catch (e) { showErr(b, e); }
        };
      }
    });
  };
}

/* ---- Plataforma (superadmin) ---- */
async function vPlataforma(v) {
  let tab = 'colegios';
  $('#topr').innerHTML = '<button class="btn pri" id="nuevo">Nuevo colegio</button> <button class="btn" id="proc">Ejecutar cobros y suspensiones</button>';
  const tabs = [['colegios', 'Colegios'], ['facturas', 'Facturas'], ['planes', 'Planes']];
  v.innerHTML = `<div id="kp"></div><div class="card"><div class="bar">${tabs.map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}</div></div><div id="cont"></div>`;
  const pintar = async () => { v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab)); await ({ colegios: pColegios, facturas: pFacturas, planes: pPlanes })[tab](); };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar(); });
  const k = (l, n, s) => `<div class="card kpi"><div><div class="l">${l}</div><div class="n">${n}</div><div class="s">${s || ''}</div></div></div>`;
  const kpis = async () => {
    const r = await get('/saas/resumen'), pe = r.porEstado || {};
    $('#kp').innerHTML = `<div class="kpis">${k('Colegios', r.colegios, `${pe.ACTIVA || 0} activos, ${pe.TRIAL || 0} en prueba`)}${k('Ingreso mensual recurrente', money(r.ingresoMensualRecurrente), 'de suscripciones activas')}${k('Pendiente de cobro', money(r.pendienteDeCobro), r.facturasVencidas + ' facturas vencidas')}${k('Alumnos activos', r.alumnosActivos, `${pe.SUSPENDIDA || 0} suspendidos, ${r.pruebasPorVencer} pruebas por vencer`)}</div>`;
  };
  const accion = (cont, sel, fn) => cont.querySelectorAll(sel).forEach(b => b.onclick = async () => { try { await fn(b); await kpis(); await pintar(); } catch (e) { if (e) fail(e); } });
  const pColegios = async () => {
    const l = await get('/saas/colegios');
    $('#cont').innerHTML = `<div class="card"><div class="tw"><table><tr><th>Colegio</th><th>Plan</th><th>Estado</th><th>Uso</th><th>Cobro</th><th></th></tr>
      ${l.map(c => `<tr><td><b>${h(c.razonSocial)}</b><br><small class="muted">RUC ${h(c.ruc)}${c.activo ? '' : ' - INACTIVO'}</small></td><td>${h(c.planCodigo || '-')}<br><small class="muted">${c.precio ? money(c.precio) + ' ' + h((c.ciclo || '').toLowerCase()) : 'cortesia'}</small></td>
      <td>${estSusc(c.estado || 'SIN SUSCRIPCION')}${c.estado === 'TRIAL' ? '<br><small>hasta ' + fdate(c.finPrueba) + '</small>' : ''}${c.motivoSuspension ? '<br><small class="muted">' + h(c.motivoSuspension) + '</small>' : ''}</td>
      <td><small>${c.alumnos} alumnos, ${c.sedes} sedes, ${c.usuarios} usuarios</small></td><td>${c.proximoCobro ? fdate(c.proximoCobro) : ''}${Number(c.pendiente) ? '<br>' + tag('debe ' + money(c.pendiente), 'warn') : ''}</td>
      <td class="r"><button class="btn sm" data-p="${c.empresaId}">Plan</button> ${c.estado === 'SUSPENDIDA' ? `<button class="btn sm" data-re="${c.empresaId}">Reactivar</button>` : (c.estado === 'ACTIVA' || c.estado === 'TRIAL') ? `<button class="btn sm" data-su="${c.empresaId}">Suspender</button>` : ''}
      ${c.estado === 'TRIAL' || (c.estado === 'SUSPENDIDA' && !c.proximoCobro) ? `<button class="btn sm" data-ex="${c.empresaId}">+ Prueba</button>` : ''}${c.estado && c.estado !== 'CANCELADA' ? ` <button class="btn sm" data-ca="${c.empresaId}">Cancelar</button>` : ''}</td></tr>`).join('')}</table></div></div>`;
    const c = $('#cont'), cl = id => l.find(x => x.empresaId === Number(id));
    accion(c, '[data-su]', async b => { const m = prompt('Motivo de la suspension'); if (!m) throw null; await post(`/saas/colegios/${b.dataset.su}/suspender`, { motivo: m }); toast('Suspendido', 'ok'); });
    accion(c, '[data-re]', async b => { await post(`/saas/colegios/${b.dataset.re}/reactivar`); toast('Reactivado', 'ok'); });
    accion(c, '[data-ca]', async b => { const m = prompt('Motivo de la cancelacion (se cierran las sesiones)'); if (!m) throw null; await post(`/saas/colegios/${b.dataset.ca}/cancelar`, { motivo: m }); toast('Cancelado', 'ok'); });
    accion(c, '[data-ex]', async b => { const d = prompt('Dias a extender la prueba', '15'); if (!d) throw null; const r = await post(`/saas/colegios/${b.dataset.ex}/extender-prueba?dias=${encodeURIComponent(d)}`); toast('Prueba hasta ' + fdate(r.finPrueba), 'ok'); });
    c.querySelectorAll('[data-p]').forEach(b => b.onclick = async () => {
      const planes = await get('/saas/planes'), col = cl(b.dataset.p);
      modal('Cambiar plan de ' + col.razonSocial, `<form id="ff"><div class="form"><label>Plan<select name="planCodigo">${planes.filter(p => p.activo).map(p => `<option value="${h(p.codigo)}" ${p.codigo === col.planCodigo ? 'selected' : ''}>${h(p.nombre)} - ${money(p.precioMensual)}/mes</option>`).join('')}</select></label>
        <label>Ciclo<select name="ciclo"><option value="MENSUAL">Mensual</option><option value="ANUAL">Anual (10 meses)</option></select></label></div>
        <div class="note" style="margin-top:12px">Activa la suscripcion y genera la factura del primer periodo. No se prorratea: un cambio en una suscripcion activa rige desde la proxima factura.</div>
        <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Aplicar</button></div></form>`, {
        onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => { ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); try { const r = await post(`/saas/colegios/${col.empresaId}/plan`, { planCodigo: o.planCodigo, ciclo: o.ciclo }); close(); toast(`Plan ${r.plan} activo, ${r.facturasGeneradas} factura(s) generada(s)`, 'ok'); await kpis(); pintar(); } catch (e) { showErr(m, e); } }; }
      });
    });
  };
  const pFacturas = async () => {
    const l = await get('/saas/facturas'), hoy = hoyIso();
    $('#cont').innerHTML = `<div class="card"><div class="tw"><table><tr><th>Colegio</th><th>Periodo</th><th>Vence</th><th class="r">Monto</th><th>Estado</th><th></th></tr>
      ${l.map(f => `<tr><td>${h(f.empresa)}</td><td>${fdate(f.periodoDesde)} al ${fdate(f.periodoHasta)}</td><td>${fdate(f.vence)}${f.estado === 'PENDIENTE' && String(f.vence) < hoy ? ' ' + tag('vencida', 'bad') : ''}</td><td class="r">${money(f.monto)}</td><td>${estSusc(f.estado)}</td>
      <td class="r">${f.estado === 'PENDIENTE' ? `<button class="btn sm pri" data-pg="${f.id}">Registrar pago</button> <button class="btn sm" data-an="${f.id}">Anular</button>` : (f.pagadaEn ? '<small>' + fdate(f.pagadaEn) + ' ' + h(f.medio || '') + '</small>' : '')}</td></tr>`).join('') || '<tr><td colspan="6"><div class="empty">Aun no hay facturas</div></td></tr>'}</table></div></div>`;
    const c = $('#cont');
    c.querySelectorAll('[data-pg]').forEach(b => b.onclick = () => modal('Registrar pago', formBase(`<label>Medio<select name="medio">${['TRANSFERENCIA', 'EFECTIVO', 'DEPOSITO', 'YAPE', 'PLIN', 'TARJETA'].map(x => `<option>${x}</option>`).join('')}</select></label><label>Referencia<input name="referencia" maxlength="100"></label>`, 'Registrar'), {
      onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => { ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); try { const r = await post(`/saas/facturas/${b.dataset.pg}/pagar`, { medio: o.medio, referencia: o.referencia || null }); close(); toast(r.reactivada ? 'Pago registrado: servicio reactivado' : 'Pago registrado', 'ok'); await kpis(); pintar(); } catch (e) { showErr(m, e); } }; } }));
    accion(c, '[data-an]', async b => { if (!confirm('Anular esta factura?')) throw null; const r = await post(`/saas/facturas/${b.dataset.an}/anular`); toast(r.reactivada ? 'Factura anulada: servicio reactivado' : 'Factura anulada', 'ok'); });
  };
  const pPlanes = async () => {
    const l = await get('/saas/planes');
    $('#cont').innerHTML = `<div class="card"><div class="note">Los precios iniciales son de ejemplo: ajustalos antes de vender. Los cambios aplican de inmediato a los limites y modulos; las facturas ya emitidas no cambian.</div><div class="tw"><table><tr><th>Plan</th><th>Precio mensual</th><th>Alumnos</th><th>Sedes</th><th>Usuarios</th><th>Incluye</th><th></th></tr>
      ${l.map(p => `<tr><td><b>${h(p.nombre)}</b><br><small class="muted">${h(p.codigo)}</small></td><td>${money(p.precioMensual)}</td><td>${lim(p.maxAlumnos)}</td><td>${lim(p.maxSedes)}</td><td>${lim(p.maxUsuarios)}</td><td><small>${p.funciones.map(f => h(MODULOS_NOMBRE[f] || f)).join(', ')}</small></td><td class="r"><button class="btn sm" data-e="${p.id}">Editar</button></td></tr>`).join('')}</table></div></div>`;
    $('#cont').querySelectorAll('[data-e]').forEach(b => b.onclick = () => {
      const p = l.find(x => x.id === Number(b.dataset.e));
      modal('Editar plan ' + p.nombre, `<form id="ff"><div class="form"><label>Nombre<input name="nombre" value="${h(p.nombre)}" required maxlength="80"></label><label>Precio mensual<input name="precioMensual" type="number" step="0.01" min="0" value="${p.precioMensual}" required></label>
        <label class="full">Descripcion<input name="descripcion" value="${h(p.descripcion || '')}" maxlength="300"></label>
        <label>Max. alumnos (vacio = sin limite)<input name="maxAlumnos" type="number" min="1" value="${p.maxAlumnos ?? ''}"></label><label>Max. sedes<input name="maxSedes" type="number" min="1" value="${p.maxSedes ?? ''}"></label><label>Max. usuarios<input name="maxUsuarios" type="number" min="1" value="${p.maxUsuarios ?? ''}"></label>
        <div class="full">${Object.keys(MODULOS_NOMBRE).map(f => `<label style="display:inline-block;margin-right:14px"><input type="checkbox" data-f="${f}" ${p.funciones.includes(f) ? 'checked' : ''}> ${h(MODULOS_NOMBRE[f])}</label>`).join('')}</div></div>
        <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Guardar</button></div></form>`, {
        wide: true, onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => {
          ev.preventDefault(); const f = ev.target, n = x => x.value === '' ? null : Number(x.value);
          try { await api('PUT', '/saas/planes/' + p.id, { nombre: f.nombre.value, descripcion: f.descripcion.value || null, precioMensual: Number(f.precioMensual.value), maxAlumnos: n(f.maxAlumnos), maxSedes: n(f.maxSedes), maxUsuarios: n(f.maxUsuarios), funciones: [...m.querySelectorAll('[data-f]:checked')].map(x => x.dataset.f) }); close(); toast('Plan guardado', 'ok'); pintar(); } catch (e) { showErr(m, e); } }; }
      });
    });
  };
  $('#proc').onclick = async () => {
    if (!confirm('Genera los cobros que ya tocan y suspende pruebas vencidas y colegios con facturas impagas. Continuar?')) return;
    try { const r = await post('/saas/procesar'); toast(`${r.facturasGeneradas} facturas generadas, ${r.suspendidas} colegios suspendidos`, 'ok'); await kpis(); pintar(); } catch (e) { fail(e); }
  };
  $('#nuevo').onclick = async () => {
    const planes = await get('/saas/planes');
    modal('Nuevo colegio', `<form id="ff"><div class="form"><label>RUC<input name="ruc" required maxlength="20"></label><label>Razon social<input name="razonSocial" required maxlength="200"></label>
      <label>Plan de prueba<select name="planCodigo">${planes.filter(p => p.activo).map(p => `<option value="${h(p.codigo)}" ${p.codigo === 'PRO' ? 'selected' : ''}>${h(p.nombre)}</option>`).join('')}</select></label><label>Correo del colegio<input name="email" type="email" maxlength="150"></label>
      <label>Usuario administrador<input name="adminUsername" required minlength="3" maxlength="60"></label><label>Correo del administrador<input name="adminEmail" type="email" required maxlength="150"></label>
      <label>Nombres<input name="adminNombres" required maxlength="120"></label><label>Apellidos<input name="adminApellidos" required maxlength="120"></label><label>Contrasena inicial (min. 8)<input name="adminPassword" type="password" required minlength="8" maxlength="72"></label></div>
      <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Crear</button></div></form>`, {
      wide: true, onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => { ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); if (!o.email) delete o.email; try { await post('/empresas', o); close(); toast('Colegio creado', 'ok'); await kpis(); pintar(); } catch (e) { showErr(m, e); } }; }
    });
  };
  await kpis(); await pintar();
}
