/* Consola SaaS del superadministrador: tablero, colegios (ficha y soporte), suscripciones, facturacion SaaS, planes, auditoria y sistema. */
'use strict';
const SC_EST_COLOR = { ACTIVA: '#059669', TRIAL: '#2563eb', SUSPENDIDA: '#dc2626', CANCELADA: '#78716c', SIN_SUSCRIPCION: '#a8a29e' };
const SC_EST_TXT = { ACTIVA: 'Activos', TRIAL: 'En prueba', SUSPENDIDA: 'Suspendidos', CANCELADA: 'Cancelados', SIN_SUSCRIPCION: 'Sin suscripcion' };
const SC_MESES = ['Ene', 'Feb', 'Mar', 'Abr', 'May', 'Jun', 'Jul', 'Ago', 'Sep', 'Oct', 'Nov', 'Dic'];
const scMes = ym => { const [y, m] = ym.split('-'); return { label: SC_MESES[Number(m) - 1], full: SC_MESES[Number(m) - 1] + ' ' + y }; };
const scIni = n => String(n || '?').replace(/[^A-Za-z0-9 ]/g, '').trim().split(/\s+/).slice(0, 2).map(x => x[0]).join('').toUpperCase() || '?';
const scAv = n => `<span class="sc-av">${h(scIni(n))}</span>`;
const scAlertIc = { critical: 'alert', warning: 'alert', info: 'user' };
const scFecha = v => v ? fdate(v) : '-';
const scHora = v => v ? String(v).replace('T', ' ').slice(0, 16).split(' ').map((p, i) => i === 0 ? fdate(p) : p).join(' ') : '-';
const scGlobo = '<svg class="sc-globe" viewBox="0 0 200 200" aria-hidden="true"><circle cx="100" cy="100" r="90" fill="none" stroke="#fff" stroke-width="1.5"/><ellipse cx="100" cy="100" rx="40" ry="90" fill="none" stroke="#fff" stroke-width="1.5"/><line x1="10" y1="100" x2="190" y2="100" stroke="#fff" stroke-width="1.5"/><line x1="25" y1="55" x2="175" y2="55" stroke="#fff"/><line x1="25" y1="145" x2="175" y2="145" stroke="#fff"/></svg>';

/* ---- pide un texto o un numero en una ventana ---- */
function scPedir(titulo, etiqueta, { valor = '', tipo = 'text', ayuda = '', boton = 'Aceptar' } = {}) {
  return new Promise(res => {
    let hecho = false;
    modal(titulo, `<form id="ff">${ayuda ? `<div class="note" style="margin-bottom:12px">${ayuda}</div>` : ''}<div class="form"><label class="full">${h(etiqueta)}<input name="v" type="${tipo}" value="${h(valor)}" required ${tipo === 'text' ? 'maxlength="150"' : 'min="1"'}></label></div>
      <div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">${h(boton)}</button></div></form>`, {
      onMount: (m, close) => { m.querySelector('input').focus(); m.querySelector('#ff').onsubmit = ev => { ev.preventDefault(); hecho = true; close(); res(m.querySelector('input').value); }; }
    });
    const ov = document.querySelector('#modal-root');
    const obs = new MutationObserver(() => { if (!ov.innerHTML) { obs.disconnect(); if (!hecho) { hecho = true; res(null); } } });
    obs.observe(ov, { childList: true });
  });
}

/* ---- acciones compartidas (tablero, lista, ficha) ---- */
const scAcc = {
  async suspender(id) { const m = await scPedir('Suspender servicio', 'Motivo de la suspension', { boton: 'Suspender' }); if (!m) return false; await post(`/saas/colegios/${id}/suspender`, { motivo: m }); toast('Colegio suspendido', 'ok'); return true; },
  async reactivar(id) { await post(`/saas/colegios/${id}/reactivar`); toast('Colegio reactivado', 'ok'); return true; },
  async cancelar(id) { const m = await scPedir('Cancelar suscripcion', 'Motivo de la cancelacion', { boton: 'Cancelar suscripcion', ayuda: 'Se cierran las sesiones del colegio. Los datos se conservan.' }); if (!m) return false; await post(`/saas/colegios/${id}/cancelar`, { motivo: m }); toast('Suscripcion cancelada', 'ok'); return true; },
  async prueba(id) { const d = await scPedir('Extender prueba', 'Dias a agregar', { valor: '15', tipo: 'number', boton: 'Extender' }); if (!d) return false; const r = await post(`/saas/colegios/${id}/extender-prueba?dias=${encodeURIComponent(d)}`); toast('Prueba hasta ' + fdate(r.finPrueba), 'ok'); return true; },
  async plan(id, nombre, planActual) {
    const planes = await get('/saas/planes');
    return new Promise(res => modal('Cambiar plan de ' + nombre, `<form id="ff"><div class="form"><label>Plan<select name="planCodigo">${planes.filter(p => p.activo).map(p => `<option value="${h(p.codigo)}" ${p.codigo === planActual ? 'selected' : ''}>${h(p.nombre)} - ${money(p.precioMensual)}/mes</option>`).join('')}</select></label>
      <label>Ciclo<select name="ciclo"><option value="MENSUAL">Mensual</option><option value="ANUAL">Anual (10 meses)</option></select></label></div>
      <div class="note" style="margin-top:12px">Activa la suscripcion y genera la factura del primer periodo. No se prorratea: un cambio en una suscripcion activa rige desde la proxima factura.</div>
      <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Aplicar</button></div></form>`, {
      onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => { ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); try { const r = await post(`/saas/colegios/${id}/plan`, { planCodigo: o.planCodigo, ciclo: o.ciclo }); close(); toast(`Plan ${r.plan} activo, ${r.facturasGeneradas} factura(s) generada(s)`, 'ok'); res(true); } catch (e) { showErr(m, e); } }; } }));
  },
  pagar(id) {
    return new Promise(res => modal('Registrar pago', formBase(`<label>Medio<select name="medio">${['TRANSFERENCIA', 'EFECTIVO', 'DEPOSITO', 'YAPE', 'PLIN', 'TARJETA'].map(x => `<option>${x}</option>`).join('')}</select></label><label>Referencia<input name="referencia" maxlength="100"></label>`, 'Registrar'), {
      onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => { ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); try { const r = await post(`/saas/facturas/${id}/pagar`, { medio: o.medio, referencia: o.referencia || null }); close(); toast(r.reactivada ? 'Pago registrado: servicio reactivado' : 'Pago registrado', 'ok'); res(true); } catch (e) { showErr(m, e); } }; } }));
  },
  async anular(id) { if (!confirm('Anular esta factura?')) return false; const r = await post(`/saas/facturas/${id}/anular`); toast(r.reactivada ? 'Factura anulada: servicio reactivado' : 'Factura anulada', 'ok'); return true; },
  async procesar() { if (!confirm('Genera los cobros que ya tocan y suspende pruebas vencidas y colegios con facturas impagas. Continuar?')) return false; const r = await post('/saas/procesar'); toast(`${r.facturasGeneradas} facturas generadas, ${r.suspendidas} colegios suspendidos`, 'ok'); return true; },
  async clave(id) {
    if (!confirm('Se genera una contrasena temporal para el administrador del colegio y se cierran sus sesiones. Continuar?')) return false;
    const r = await post(`/saas/colegios/${id}/clave-temporal`);
    modal('Contrasena temporal', `<div class="note">Entregala al administrador por un canal seguro. <b>Se muestra una sola vez</b>; deberia cambiarla al ingresar (menu Mi cuenta).</div>
      <div class="form" style="margin-top:12px"><label>Usuario<input readonly value="${h(r.usuario)}"></label><label>Contrasena temporal<input readonly id="ct" value="${h(r.claveTemporal)}" style="font-family:monospace;font-weight:700"></label></div>
      <div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri" id="cp">Copiar</button></div>`, { onMount: m => { m.querySelector('#cp').onclick = () => { try { navigator.clipboard.writeText(r.claveTemporal); toast('Copiada', 'ok'); } catch (e) { m.querySelector('#ct').select(); } }; } });
    return false;
  },
  async soporte(id, nombre) {
    if (!confirm(`Vas a entrar a ${nombre} como su administrador durante 30 minutos. Queda registrado en la auditoria. Continuar?`)) return false;
    const r = await post(`/saas/colegios/${id}/soporte`);
    store.set('sop', JSON.stringify({ empresaId: id, colegio: r.colegio, usuario: r.usuario, at: store.get('at'), rt: store.get('rt'), eid: store.get('eid') || '' }));
    store.set('at', r.accessToken); store.del('rt'); store.del('eid');
    S.user = null; S.empresaId = null; S.plan = null; location.hash = '#/panel';
    await start();
    return false;
  },
  nuevo(done) {
    get('/saas/planes').then(planes => modal('Nuevo colegio', `<form id="ff"><div class="form"><label>RUC<input name="ruc" required maxlength="20"></label><label>Razon social<input name="razonSocial" required maxlength="200"></label>
      <label>Plan de prueba<select name="planCodigo">${planes.filter(p => p.activo).map(p => `<option value="${h(p.codigo)}" ${p.codigo === 'PRO' ? 'selected' : ''}>${h(p.nombre)}</option>`).join('')}</select></label><label>Correo del colegio<input name="email" type="email" maxlength="150"></label>
      <label>Usuario administrador<input name="adminUsername" required minlength="3" maxlength="60"></label><label>Correo del administrador<input name="adminEmail" type="email" required maxlength="150"></label>
      <label>Nombres<input name="adminNombres" required maxlength="120"></label><label>Apellidos<input name="adminApellidos" required maxlength="120"></label><label>Contrasena inicial (min. 8)<input name="adminPassword" type="password" required minlength="8" maxlength="72"></label></div>
      <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Crear colegio</button></div></form>`, {
      wide: true, onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => { ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); if (!o.email) delete o.email; try { await post('/empresas', o); close(); toast('Colegio creado', 'ok'); done(); } catch (e) { showErr(m, e); } }; }
    })).catch(fail);
  }
};
const scRun = async (fn, recargar) => { try { if (await fn()) recargar(); } catch (e) { if (e) fail(e); } };
const scEstTag = e => estSusc(e || 'SIN SUSCRIPCION');
const scBarra = (uso, max) => {
  if (max == null) return `<b>${uso}</b> <small class="muted">(sin limite)</small>`;
  const p = Math.min(100, Math.round(100 * uso / max)), c = p >= 100 ? 'var(--bad)' : p >= 85 ? 'var(--warn)' : 'var(--brand)';
  return `<b>${uso}</b> de ${max}<div style="background:var(--card2);border-radius:6px;height:8px;margin-top:4px"><div style="width:${p}%;background:${c};height:8px;border-radius:6px"></div></div>`;
};

/* =================== 1. TABLERO =================== */
async function vSaas(v) {
  const [r, cols] = await Promise.all([get('/saas/tablero'), get('/saas/colegios')]);
  const pe = r.porEstado || {}, n = o => Object.values(o || {}).reduce((a, b) => a + b, 0);
  const alertas = r.alertas || [], crit = alertas.filter(a => a.nivel === 'critical').length;
  const meses = Object.keys(r.ingresosPorMes || {});
  const ing = meses.map(m => ({ ...scMes(m), v: [Number(r.ingresosPorMes[m])] }));
  const altas = meses.map(m => ({ label: scMes(m).full, value: r.altasPorMes[m], text: String(r.altasPorMes[m]) }));
  const hasta = Math.max(...altas.map(a => a.value), 1);
  const planes = Object.entries(r.porPlan || {}).map(([k, x], i) => ({ name: k, value: x, color: ['var(--s1)', 'var(--s2)', 'var(--s3)'][i % 3] }));
  const estados = Object.keys(pe).map(k => ({ name: SC_EST_TXT[k] || k, value: pe[k], color: SC_EST_COLOR[k] || '#a8a29e' }));
  let html = `<div class="hero hero2 saas-hero"><div class="hero-txt"><span class="hero-tag">${icon('building', 14)} Consola SaaS</span>
    <h2>Panel de la plataforma</h2><p class="hero-d">Colegios clientes, suscripciones, cobros y estado del servicio en un solo lugar.</p>
    <div class="sc-search"><input id="sbq" placeholder="Buscar colegio por nombre o RUC..." autocomplete="off"><div id="sbr" class="sc-res hide"></div></div>
    <div class="acts"><button class="btn pri" id="nuevo">${icon('plus', 16)}Nuevo colegio</button><a class="btn ol" href="#/saas-planes">Planes</a><a class="btn ol" href="#/saas-facturacion">Facturacion</a></div></div>
    <div class="hero-art">${scGlobo}</div></div>`;
  html += `<div class="kpis">${kpi2('green', 'coins', 'Ingreso mensual recurrente', money(r.ingresoMensualRecurrente), String(pe.ACTIVA || 0), 'suscripciones activas')}
    ${kpi2('blue', 'building', 'Colegios', String(r.colegios), String(pe.TRIAL || 0), 'en prueba, ' + (pe.SUSPENDIDA || 0) + ' suspendidos')}
    ${kpi2('amber', 'users', 'Alumnos activos', String(r.alumnosActivos), String(r.usuariosTotal), 'usuarios del personal')}
    ${kpi2('red', 'wallet', 'Pendiente de cobro', money(r.pendienteDeCobro), String(r.facturasVencidas), 'facturas vencidas')}</div>`;
  html += `<div class="card"><div class="hd"><div><h2>Requiere atencion</h2><p>${alertas.length ? `${crit} urgentes, ${alertas.length - crit} por vigilar` : 'Todo en orden'}</p></div></div>
    ${alertas.length ? `<div class="sc-alerts">${alertas.slice(0, 8).map(a => `<a class="sc-al ${a.nivel}" href="#/saas-colegio?id=${a.empresaId}"><span class="ico">${icon(scAlertIc[a.nivel] || 'alert', 18)}</span><div><b>${h(a.colegio)}</b><small>${h(a.mensaje)}</small></div></a>`).join('')}</div>${alertas.length > 8 ? `<p class="muted" style="margin:10px 0 0">y ${alertas.length - 8} mas...</p>` : ''}` : `<div class="empty">${icon('check', 22)}<br>Sin alertas por ahora</div>`}</div>`;
  html += `<div class="row2"><div class="card"><div class="hd"><div><h2>Ingresos por suscripciones</h2><p>Facturas pagadas en los ultimos 6 meses</p></div></div>${chartStacked(ing, [{ name: 'Cobrado', color: 'var(--s1)' }])}</div>
    <div class="card"><div class="hd"><div><h2>Colegios por estado</h2><p>${r.colegios} en total</p></div></div>${chartDonut(estados, { big: String(r.colegios), sub: 'colegios' }, { fmt: x => String(x) })}</div></div>`;
  html += `<div class="row3"><div class="card"><div class="hd"><div><h2>Altas de colegios</h2><p>Colegios nuevos por mes</p></div></div>${chartHBars(altas.map(a => ({ ...a, max: hasta })))}</div>
    <div class="card"><div class="hd"><div><h2>Colegios por plan</h2><p>Distribucion de planes</p></div></div>${planes.length ? chartDonut(planes, { big: String(n(r.porPlan)), sub: 'con plan' }, { fmt: x => String(x) }) : '<div class="empty">Sin datos</div>'}</div>
    <div class="card"><div class="hd"><div><h2>Mayor uso</h2><p>Colegios con mas alumnos</p></div></div>${chartHBars((r.topUso || []).map(t => ({ label: t.colegio, sub: t.usuarios + ' usuarios, ' + t.sedes + ' sedes', value: t.alumnos, max: t.maxAlumnos || undefined, text: t.alumnos + (t.maxAlumnos ? '/' + t.maxAlumnos : ''), color: 'var(--s3)' })))}</div></div>`;
  html += `<div class="row2"><div class="card"><div class="hd"><div><h2>Pruebas por vencer</h2><p>Terminan en los proximos 7 dias</p></div></div>${(r.pruebasPorVencerLista || []).length ? `<div class="tw"><table><tr><th>Colegio</th><th>Termina</th><th class="r">Dias</th></tr>${r.pruebasPorVencerLista.map(p => `<tr><td><a href="#/saas-colegio?id=${p.empresaId}"><b>${h(p.colegio)}</b></a></td><td>${fdate(p.finPrueba)}</td><td class="r">${tag(p.dias + ' d', p.dias <= 2 ? 'bad' : 'warn')}</td></tr>`).join('')}</table></div>` : '<div class="empty">Ninguna prueba por vencer</div>'}</div>
    <div class="card"><div class="hd"><div><h2>Ultimos colegios</h2><p>Registrados recientemente</p></div><span style="flex:1"></span><a class="btn sm" href="#/saas-colegios">Ver todos</a></div>
    <div class="tw"><table><tr><th>Colegio</th><th>Plan</th><th>Estado</th><th>Alta</th></tr>${(r.ultimosColegios || []).map(c => `<tr><td><a href="#/saas-colegio?id=${c.empresa_id}"><b>${h(c.razon_social)}</b></a><br><small class="muted">RUC ${h(c.ruc)}</small></td><td>${h(c.plan || '-')}</td><td>${scEstTag(c.estado)}</td><td>${scHora(c.creado_en).slice(0, 10)}</td></tr>`).join('')}</table></div></div></div>`;
  v.innerHTML = html;
  $('#nuevo').onclick = () => scAcc.nuevo(() => route());
  const q = $('#sbq'), res = $('#sbr');
  q.oninput = () => {
    const t = q.value.trim().toLowerCase(); if (!t) { res.classList.add('hide'); return; }
    const l = cols.filter(c => c.razonSocial.toLowerCase().includes(t) || c.ruc.includes(t)).slice(0, 6);
    res.innerHTML = l.length ? l.map(c => `<a href="#/saas-colegio?id=${c.empresaId}"><b>${h(c.razonSocial)}</b><small>RUC ${h(c.ruc)} - ${h(c.planCodigo || 'sin plan')}</small></a>`).join('') : '<div class="muted" style="padding:10px 14px">Sin resultados</div>';
    res.classList.remove('hide');
  };
  q.onblur = () => setTimeout(() => res.classList.add('hide'), 200);
}

/* =================== 2. COLEGIOS (lista) =================== */
async function vSaasColegios(v) {
  $('#topr').innerHTML = `<button class="btn pri" id="nuevo">${icon('plus', 16)}Nuevo colegio</button>`;
  const l = await get('/saas/colegios');
  let filtro = '', est = '';
  const pintar = () => {
    const t = filtro.toLowerCase(), f = l.filter(c => (!est || (c.estado || 'SIN_SUSCRIPCION') === est) && (!t || c.razonSocial.toLowerCase().includes(t) || c.ruc.includes(t)));
    $('#lista').innerHTML = `<div class="tw"><table><tr><th>Colegio</th><th>Plan</th><th>Estado</th><th>Uso</th><th>Cobro</th><th></th></tr>
      ${f.map(c => `<tr><td><div class="sc-who">${scAv(c.razonSocial)}<div><a href="#/saas-colegio?id=${c.empresaId}"><b>${h(c.razonSocial)}</b></a><br><small class="muted">RUC ${h(c.ruc)}${c.activo ? '' : ' - INACTIVO'}</small></div></div></td>
      <td>${h(c.planCodigo || '-')}<br><small class="muted">${c.precio ? money(c.precio) + ' ' + h((c.ciclo || '').toLowerCase()) : 'cortesia'}</small></td>
      <td>${scEstTag(c.estado)}${c.estado === 'TRIAL' ? '<br><small>hasta ' + fdate(c.finPrueba) + '</small>' : ''}${c.motivoSuspension ? '<br><small class="muted">' + h(c.motivoSuspension) + '</small>' : ''}</td>
      <td><small>${c.alumnos} alumnos, ${c.sedes} sedes, ${c.usuarios} usuarios</small></td><td>${c.proximoCobro ? fdate(c.proximoCobro) : ''}${Number(c.pendiente) ? '<br>' + tag('debe ' + money(c.pendiente), 'warn') : ''}</td>
      <td class="r"><a class="btn sm" href="#/saas-colegio?id=${c.empresaId}">Ficha</a> ${c.activo ? `<button class="btn sm pri" data-s="${c.empresaId}" data-n="${h(c.razonSocial)}">Entrar</button>` : ''}</td></tr>`).join('') || '<tr><td colspan="6"><div class="empty">Sin colegios que coincidan</div></td></tr>'}</table></div>`;
    $('#lista').querySelectorAll('[data-s]').forEach(b => b.onclick = () => scRun(() => scAcc.soporte(Number(b.dataset.s), b.dataset.n), () => {}));
  };
  const conteo = k => l.filter(c => (c.estado || 'SIN_SUSCRIPCION') === k).length;
  v.innerHTML = `<div class="card"><div class="bar"><input id="bq" placeholder="Buscar por nombre o RUC" style="max-width:320px"><select id="be"><option value="">Todos los estados (${l.length})</option>${Object.keys(SC_EST_TXT).filter(k => conteo(k)).map(k => `<option value="${k}">${SC_EST_TXT[k]} (${conteo(k)})</option>`).join('')}</select></div></div><div class="card" id="lista"></div>`;
  $('#bq').oninput = e => { filtro = e.target.value; pintar(); }; $('#be').onchange = e => { est = e.target.value; pintar(); };
  $('#nuevo').onclick = () => scAcc.nuevo(() => route());
  pintar();
}

/* =================== 3. FICHA DEL COLEGIO =================== */
async function vSaasColegio(v) {
  const id = Number(new URLSearchParams(location.hash.split('?')[1] || '').get('id'));
  if (!id) { v.innerHTML = '<div class="err">Colegio no indicado</div>'; return; }
  const f = await get('/saas/colegios/' + id), e = f.empresa, s = f.suscripcion || {}, rs = f.resumen || {}, hoy = hoyIso();
  const recargar = () => route();
  const est = s.estado || rs.estado;
  const btn = (a, t, c) => `<button class="btn sm ${c || ''}" data-a="${a}">${t}</button>`;
  $('#topr').innerHTML = `<a class="btn" href="#/saas-colegios">Volver a colegios</a>`;
  let html = `<div class="card sc-head"><div class="sc-hd-l"><div class="sc-logo">${h(scIni(e.razon_social))}</div><div><h2 style="margin:0">${h(e.razon_social)}</h2>
      <div class="muted">RUC ${h(e.ruc)}${e.nombre_comercial ? ' - ' + h(e.nombre_comercial) : ''}${e.subdominio ? ' - ' + h(e.subdominio) : ''}</div>
      <div style="margin-top:6px">${scEstTag(est)} ${Number(e.activo) ? '' : tag('INACTIVO', 'bad')} ${s.planNombre ? tag(s.planNombre, 'info') : ''}</div></div></div>
    <div class="sc-acts">${Number(e.activo) ? btn('soporte', icon('user', 14) + ' Entrar como administrador', 'pri') : ''}${btn('plan', 'Cambiar plan')}
      ${est === 'SUSPENDIDA' ? btn('reactivar', 'Reactivar') : (est === 'ACTIVA' || est === 'TRIAL') ? btn('suspender', 'Suspender') : ''}
      ${est === 'TRIAL' || (est === 'SUSPENDIDA' && !s.proximoCobro) ? btn('prueba', '+ Dias de prueba') : ''}${btn('clave', icon('lock', 14) + ' Clave temporal')}${est && est !== 'CANCELADA' ? btn('cancelar', 'Cancelar') : ''}</div></div>`;
  if (s.bloqueada) html += `<div class="err">${h(s.mensaje || 'Servicio suspendido')}</div>`;
  html += `<div class="row2"><div class="card"><div class="hd"><div><h2>Suscripcion y uso</h2><p>Plan, ciclo y limites contratados</p></div></div>
      <div class="sc-kv"><div><small class="muted">Plan</small><br><b>${h(s.planNombre || '-')}</b></div><div><small class="muted">Ciclo y precio</small><br><b>${s.precio ? money(s.precio) + ' ' + h((s.ciclo || '').toLowerCase()) : 'Sin costo'}</b></div>
      <div><small class="muted">${est === 'TRIAL' ? 'Fin de prueba' : 'Proximo cobro'}</small><br><b>${scFecha(est === 'TRIAL' ? s.finPrueba : s.proximoCobro)}</b></div></div>
      ${s.uso ? `<div class="sc-kv" style="margin-top:16px"><div><small class="muted">Alumnos</small><br>${scBarra(s.uso.alumnos, s.limites.alumnos)}</div><div><small class="muted">Sedes</small><br>${scBarra(s.uso.sedes, s.limites.sedes)}</div><div><small class="muted">Usuarios del personal</small><br>${scBarra(s.uso.usuarios, s.limites.usuarios)}</div></div>` : ''}
      <div class="sc-kv" style="margin-top:16px"><div><small class="muted">Alumnos registrados</small><br><b>${f.cantidades.alumnos_total}</b></div><div><small class="muted">Matriculas</small><br><b>${f.cantidades.matriculas}</b></div><div><small class="muted">Secciones</small><br><b>${f.cantidades.secciones}</b></div></div></div>
    <div class="card"><div class="hd"><div><h2>Contacto y soporte</h2><p>Ultimo ingreso: ${scHora(f.ultimoAcceso)}</p></div></div>
      <div class="muted" style="line-height:1.9">${h(e.direccion || 'Sin direccion')}<br>${h(e.telefono || 'Sin telefono')}<br>${h(e.email || 'Sin correo')}<br>Alta: ${scHora(e.creado_en).slice(0, 10)}</div>
      <h3 class="sc-sub">Administradores</h3>
      ${f.administradores.length ? `<div class="tw"><table><tr><th>Usuario</th><th>Nombre</th><th>Ultimo ingreso</th></tr>${f.administradores.map(a => `<tr><td><b>${h(a.username)}</b>${Number(a.activo) ? '' : ' ' + tag('inactivo', 'bad')}</td><td>${h(a.nombres)} ${h(a.apellidos)}<br><small class="muted">${h(a.email)}</small></td><td>${scHora(a.ultimo_acceso)}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin administradores</div>'}</div></div>`;
  html += `<div class="card"><div class="hd"><div><h2>Facturas del servicio</h2><p>Si una factura vence y pasan 7 dias sin pagarse, el servicio se suspende</p></div></div>
    ${f.facturas.length ? `<div class="tw"><table><tr><th>Periodo</th><th>Vence</th><th class="r">Monto</th><th>Estado</th><th></th></tr>${f.facturas.map(x => `<tr><td>${fdate(x.periodoDesde)} al ${fdate(x.periodoHasta)}</td><td>${fdate(x.vence)}${x.estado === 'PENDIENTE' && String(x.vence) < hoy ? ' ' + tag('vencida', 'bad') : ''}</td><td class="r">${money(x.monto)}</td><td>${estSusc(x.estado)}</td>
      <td class="r">${x.estado === 'PENDIENTE' ? `<button class="btn sm pri" data-pg="${x.id}">Registrar pago</button> <button class="btn sm" data-an="${x.id}">Anular</button>` : (x.pagadaEn ? '<small>' + fdate(x.pagadaEn) + ' ' + h(x.medio || '') + '</small>' : '')}</td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay facturas</div>'}</div>`;
  html += `<div class="card"><div class="hd"><div><h2>Actividad reciente</h2><p>Ultimos movimientos del colegio</p></div><span style="flex:1"></span><a class="btn sm" href="#/saas-auditoria?id=${id}">Ver auditoria</a></div>
    ${f.actividad.length ? `<div class="tw"><table><tr><th>Fecha</th><th>Accion</th><th>Entidad</th><th>Usuario</th></tr>${f.actividad.map(a => `<tr><td>${scHora(a.fecha)}</td><td>${tag(a.accion, /SOPORTE|CLAVE|LOGIN_/.test(a.accion) ? 'warn' : '')}</td><td>${h(a.entidad)}</td><td>${h(a.usuario || '-')}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin actividad registrada</div>'}</div>`;
  v.innerHTML = html;
  const A = { soporte: () => scAcc.soporte(id, e.razon_social), plan: () => scAcc.plan(id, e.razon_social, s.plan || rs.planCodigo), suspender: () => scAcc.suspender(id), reactivar: () => scAcc.reactivar(id), prueba: () => scAcc.prueba(id), cancelar: () => scAcc.cancelar(id), clave: () => scAcc.clave(id) };
  v.querySelectorAll('[data-a]').forEach(b => b.onclick = () => scRun(A[b.dataset.a], recargar));
  v.querySelectorAll('[data-pg]').forEach(b => b.onclick = () => scRun(() => scAcc.pagar(b.dataset.pg), recargar));
  v.querySelectorAll('[data-an]').forEach(b => b.onclick = () => scRun(() => scAcc.anular(b.dataset.an), recargar));
}

/* =================== 4. SUSCRIPCIONES =================== */
async function vSaasSuscripciones(v) {
  $('#topr').innerHTML = '<button class="btn" id="proc">Ejecutar cobros y suspensiones</button>';
  const l = await get('/saas/colegios'); let est = '';
  const cont = k => l.filter(c => (c.estado || 'SIN_SUSCRIPCION') === k).length;
  const pintar = () => {
    const f = l.filter(c => !est || (c.estado || 'SIN_SUSCRIPCION') === est);
    $('#lista').innerHTML = `<div class="tw"><table><tr><th>Colegio</th><th>Plan</th><th>Estado</th><th>Ciclo</th><th class="r">Precio</th><th>Fin de prueba</th><th>Proximo cobro</th></tr>
      ${f.map(c => `<tr><td><div class="sc-who">${scAv(c.razonSocial)}<a href="#/saas-colegio?id=${c.empresaId}"><b>${h(c.razonSocial)}</b></a></div></td><td>${h(c.planCodigo || '-')}</td><td>${scEstTag(c.estado)}</td><td>${h((c.ciclo || '-').toLowerCase())}</td><td class="r">${c.precio ? money(c.precio) : 'cortesia'}</td><td>${scFecha(c.finPrueba)}</td><td>${scFecha(c.proximoCobro)}</td></tr>`).join('') || '<tr><td colspan="7"><div class="empty">Sin suscripciones</div></td></tr>'}</table></div>`;
  };
  v.innerHTML = `<div class="card"><div class="bar">${[['', 'Todas', l.length], ...Object.keys(SC_EST_TXT).filter(cont).map(k => [k, SC_EST_TXT[k], cont(k)])].map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]} (${t[2]})</button>`).join(' ')}</div></div><div class="card" id="lista"></div>`;
  const marca = () => v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === est));
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { est = b.dataset.t; marca(); pintar(); });
  $('#proc').onclick = () => scRun(scAcc.procesar, () => route());
  marca(); pintar();
}

/* =================== 5. FACTURACION SAAS =================== */
async function vSaasFacturacion(v) {
  $('#topr').innerHTML = '<button class="btn" id="proc">Generar facturas ahora</button>';
  const l = await get('/saas/facturas'), hoy = hoyIso(); let est = '';
  const mesAct = hoy.slice(0, 7);
  const pend = l.filter(f => f.estado === 'PENDIENTE'), venc = pend.filter(f => String(f.vence) < hoy);
  const suma = a => a.reduce((s, f) => s + Number(f.monto), 0);
  const cobMes = l.filter(f => f.estado === 'PAGADA' && String(f.pagadaEn || '').slice(0, 7) === mesAct);
  const pintar = () => {
    const f = l.filter(x => !est || x.estado === est);
    $('#lista').innerHTML = `<div class="tw"><table><tr><th>Colegio</th><th>Periodo</th><th>Vence</th><th class="r">Monto</th><th>Estado</th><th></th></tr>
      ${f.map(x => `<tr><td><div class="sc-who">${scAv(x.empresa)}<a href="#/saas-colegio?id=${x.empresaId}"><b>${h(x.empresa)}</b></a></div></td><td>${fdate(x.periodoDesde)} al ${fdate(x.periodoHasta)}</td><td>${fdate(x.vence)}${x.estado === 'PENDIENTE' && String(x.vence) < hoy ? ' ' + tag('vencida', 'bad') : ''}</td><td class="r">${money(x.monto)}</td><td>${estSusc(x.estado)}</td>
      <td class="r">${x.estado === 'PENDIENTE' ? `<button class="btn sm pri" data-pg="${x.id}">Registrar pago</button> <button class="btn sm" data-an="${x.id}">Anular</button>` : (x.pagadaEn ? '<small>' + fdate(x.pagadaEn) + ' ' + h(x.medio || '') + '</small>' : '')}</td></tr>`).join('') || '<tr><td colspan="6"><div class="empty">Sin facturas</div></td></tr>'}</table></div>`;
    $('#lista').querySelectorAll('[data-pg]').forEach(b => b.onclick = () => scRun(() => scAcc.pagar(b.dataset.pg), () => route()));
    $('#lista').querySelectorAll('[data-an]').forEach(b => b.onclick = () => scRun(() => scAcc.anular(b.dataset.an), () => route()));
  };
  v.innerHTML = `<div class="kpis">${kpi2('amber', 'wallet', 'Por cobrar', money(suma(pend)), String(pend.length), 'facturas pendientes')}${kpi2('red', 'alert', 'Vencido', money(suma(venc)), String(venc.length), 'facturas vencidas')}${kpi2('green', 'coins', 'Cobrado este mes', money(suma(cobMes)), String(cobMes.length), 'facturas pagadas')}${kpi2('blue', 'clip', 'Facturas emitidas', String(l.length), String(l.filter(f => f.estado === 'PAGADA').length), 'pagadas en total')}</div>
    <div class="card"><div class="bar">${[['', 'Todas'], ['PENDIENTE', 'Pendientes'], ['PAGADA', 'Pagadas'], ['ANULADA', 'Anuladas']].map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}</div></div><div class="card" id="lista"></div>`;
  const marca = () => v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === est));
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { est = b.dataset.t; marca(); pintar(); });
  $('#proc').onclick = () => scRun(scAcc.procesar, () => route());
  marca(); pintar();
}

/* =================== 6. PLANES =================== */
async function vSaasPlanes(v) {
  const l = await get('/saas/planes');
  v.innerHTML = `<div class="note">Los precios iniciales son de ejemplo: ajustalos antes de vender. Los cambios aplican de inmediato a los limites y modulos; las facturas ya emitidas no cambian.</div>
    <div class="sc-plans">${l.map((p, i) => `<div class="card sc-plan c${i % 3} ${p.activo ? '' : 'off'}">${p.codigo === 'PRO' ? '<span class="sc-pop">Mas elegido</span>' : ''}
      <div class="sc-plan-hd"><h2>${h(p.nombre)}</h2><p>${h(p.descripcion || '')}</p>${p.activo ? '' : tag('inactivo', 'bad')}</div>
      <div class="sc-price">${money(p.precioMensual)}<small>/mes</small></div>
      <div class="sc-lim">${[[p.maxAlumnos, 'alumnos'], [p.maxSedes, 'sedes'], [p.maxUsuarios, 'usuarios']].map(x => `<div><b>${x[0] == null ? '&infin;' : x[0]}</b><small>${x[0] == null ? 'ilimitado' : x[1]}</small></div>`).join('')}</div>
      <ul class="sc-feat">${Object.keys(MODULOS_NOMBRE).map(k => `<li class="${p.funciones.includes(k) ? 'on' : 'no'}">${icon(p.funciones.includes(k) ? 'check' : 'lock', 14)} ${h(MODULOS_NOMBRE[k])}</li>`).join('')}</ul>
      <div class="sc-plan-ft"><small class="muted">${h(p.codigo)} - ${p.funciones.length} de ${Object.keys(MODULOS_NOMBRE).length} modulos</small><button class="btn sm pri" data-e="${p.id}">Editar plan</button></div></div>`).join('')}</div>`;
  v.querySelectorAll('[data-e]').forEach(b => b.onclick = () => {
    const p = l.find(x => x.id === Number(b.dataset.e));
    modal('Editar plan ' + p.nombre, `<form id="ff"><div class="form"><label>Nombre<input name="nombre" value="${h(p.nombre)}" required maxlength="80"></label><label>Precio mensual<input name="precioMensual" type="number" step="0.01" min="0" value="${p.precioMensual}" required></label>
      <label class="full">Descripcion<input name="descripcion" value="${h(p.descripcion || '')}" maxlength="300"></label>
      <label>Max. alumnos (vacio = sin limite)<input name="maxAlumnos" type="number" min="1" value="${p.maxAlumnos ?? ''}"></label><label>Max. sedes<input name="maxSedes" type="number" min="1" value="${p.maxSedes ?? ''}"></label><label>Max. usuarios<input name="maxUsuarios" type="number" min="1" value="${p.maxUsuarios ?? ''}"></label>
      <div class="full">${Object.keys(MODULOS_NOMBRE).map(k => `<label style="display:inline-block;margin-right:14px"><input type="checkbox" data-f="${k}" ${p.funciones.includes(k) ? 'checked' : ''}> ${h(MODULOS_NOMBRE[k])}</label>`).join('')}</div></div>
      <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">Guardar</button></div></form>`, {
      wide: true, onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => {
        ev.preventDefault(); const f = ev.target, n = x => x.value === '' ? null : Number(x.value);
        try { await api('PUT', '/saas/planes/' + p.id, { nombre: f.nombre.value, descripcion: f.descripcion.value || null, precioMensual: Number(f.precioMensual.value), maxAlumnos: n(f.maxAlumnos), maxSedes: n(f.maxSedes), maxUsuarios: n(f.maxUsuarios), funciones: [...m.querySelectorAll('[data-f]:checked')].map(x => x.dataset.f) }); close(); toast('Plan guardado', 'ok'); route(); } catch (e) { showErr(m, e); } }; }
    });
  });
}

/* =================== 7. AUDITORIA =================== */
async function vSaasAuditoria(v) {
  const q0 = new URLSearchParams(location.hash.split('?')[1] || '');
  const cols = await get('/saas/colegios');
  v.innerHTML = `<div class="card"><div class="form"><label>Colegio<select id="fc"><option value="">Todos</option>${cols.map(c => `<option value="${c.empresaId}" ${String(c.empresaId) === q0.get('id') ? 'selected' : ''}>${h(c.razonSocial)}</option>`).join('')}</select></label>
    <label>Accion<select id="fa"><option value="">Todas</option></select></label><label>Desde<input type="date" id="fd"></label><label>Hasta<input type="date" id="fh"></label></div>
    <div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn pri" id="fb">Buscar</button></div></div><div class="card" id="lista"></div>`;
  let acciones = null;
  const buscar = async () => {
    const p = new URLSearchParams({ limite: '300' });
    if ($('#fc').value) p.set('colegioId', $('#fc').value);
    if ($('#fa').value) p.set('accion', $('#fa').value);
    if ($('#fd').value) p.set('desde', $('#fd').value);
    if ($('#fh').value) p.set('hasta', $('#fh').value);
    $('#lista').innerHTML = '<div class="spin">Cargando...</div>';
    try {
      const r = await get('/saas/auditoria?' + p);
      if (!acciones) { acciones = r.acciones; $('#fa').innerHTML = '<option value="">Todas</option>' + acciones.map(a => `<option>${h(a)}</option>`).join(''); }
      $('#lista').innerHTML = `<div class="hd"><div><h2>Bitacora de auditoria</h2><p>${r.filas.length} registros (maximo 300, los mas recientes primero)</p></div></div>
        <div class="tw"><table><tr><th>Fecha</th><th>Colegio</th><th>Usuario</th><th>Accion</th><th>Entidad</th><th>IP</th><th>Detalle</th></tr>
        ${r.filas.map(a => `<tr><td style="white-space:nowrap">${scHora(a.fecha)}</td><td>${h(a.colegio || 'Plataforma')}</td><td>${h(a.usuario || '-')}</td><td>${tag(a.accion, /SOPORTE|CLAVE|BLOQUEO|FALLIDO/.test(a.accion) ? 'warn' : '')}</td><td>${h(a.entidad)}${a.entidad_id ? ' #' + h(a.entidad_id) : ''}</td><td><small>${h(a.ip || '')}</small></td><td><small class="muted">${h(a.detalle ? String(a.detalle).slice(0, 120) : '')}</small></td></tr>`).join('') || '<tr><td colspan="7"><div class="empty">Sin registros</div></td></tr>'}</table></div>`;
    } catch (e) { $('#lista').innerHTML = `<div class="err">${h(e.message)}</div>`; }
  };
  $('#fb').onclick = buscar; await buscar();
}

/* =================== 8. SISTEMA =================== */
async function vSaasSistema(v) {
  $('#topr').innerHTML = '<button class="btn" id="rf">Actualizar</button>';
  const r = await get('/saas/sistema'), bd = r.baseDatos, ap = r.aplicacion, ci = r.cifras, fe = r.facturacionElectronica || {}, cf = r.configuracion;
  const fila = (k, val) => `<tr><td class="muted">${k}</td><td class="r"><b>${val}</b></td></tr>`;
  const horas = m => m >= 1440 ? Math.floor(m / 1440) + ' d ' + Math.floor(m % 1440 / 60) + ' h' : m >= 60 ? Math.floor(m / 60) + ' h ' + (m % 60) + ' min' : m + ' min';
  const pm = Math.round(100 * ap.memoriaUsadaMb / ap.memoriaMaxMb);
  const feTot = Object.values(fe).reduce((a, b) => a + b, 0);
  v.innerHTML = `<div class="kpis">${kpi2(bd.ok ? 'green' : 'red', 'check', 'Base de datos', bd.ok ? 'En linea' : 'Con problemas', bd.ok ? bd.latenciaMs + ' ms' : '!', bd.ok ? 'MySQL ' + bd.version : bd.error || '')}
    ${kpi2('blue', 'trend', 'Aplicacion', horas(ap.encendidoMinutos), 'Java ' + String(ap.java).split('.')[0], 'tiempo encendida')}
    ${kpi2(pm >= 85 ? 'red' : 'amber', 'grid', 'Memoria', ap.memoriaUsadaMb + ' MB', pm + '%', 'de ' + ap.memoriaMaxMb + ' MB')}
    ${kpi2(ci.accesosFallidos24h > 20 ? 'red' : 'green', 'lock', 'Accesos fallidos', String(ci.accesosFallidos24h), '24 h', 'intentos y bloqueos')}</div>
    <div class="row3"><div class="card"><div class="hd"><div><h2>Base de datos</h2><p>Estado y tamano</p></div></div><table class="sc-kvt">${fila('Version', h(bd.version || '-'))}${fila('Migracion actual', 'V' + h(bd.migracion || '?'))}${fila('Tamano', (bd.tamanoMb ?? '-') + ' MB')}${fila('Latencia', (bd.latenciaMs ?? '-') + ' ms')}</table></div>
    <div class="card"><div class="hd"><div><h2>Cifras de la plataforma</h2><p>Datos acumulados</p></div></div><table class="sc-kvt">${fila('Colegios', ci.colegios)}${fila('Usuarios activos', ci.usuariosActivos)}${fila('Alumnos', ci.alumnos)}${fila('Sesiones vigentes', ci.sesionesVigentes)}${fila('Registros de auditoria', ci.registrosAuditoria)}</table></div>
    <div class="card"><div class="hd"><div><h2>Facturacion electronica</h2><p>Comprobantes SUNAT de todos los colegios</p></div></div>${feTot ? `<table class="sc-kvt">${Object.keys(fe).map(k => fila(h(k), fe[k])).join('')}</table>` : '<div class="empty">Sin comprobantes todavia</div>'}
      <p class="muted" style="margin:10px 0 0">${cf.facturacionSimulada ? tag('MODO SIMULADO', 'warn') + ' No se envia a SUNAT.' : tag('SUNAT real', 'ok')}</p></div></div>
    <div class="card"><div class="hd"><div><h2>Configuracion de la plataforma</h2><p>Valores en uso (se cambian con variables de entorno)</p></div></div><table class="sc-kvt">${fila('Dias de gracia antes de suspender', cf.graciaDias)}${fila('Hora del servidor (Lima)', scHora(r.hora))}${fila('Procesadores disponibles', ap.procesadores)}</table></div>`;
  $('#rf').onclick = () => route();
}

/* =================== SOPORTE: salir del modo "entrar como administrador" =================== */
async function salirSoporte(silencioso) {
  let sop = null; try { sop = JSON.parse(store.get('sop') || 'null'); } catch (e) { /* sin datos */ }
  store.del('sop');
  if (!sop) return;
  store.set('at', sop.at); if (sop.rt) store.set('rt', sop.rt); else store.del('rt'); if (sop.eid) store.set('eid', sop.eid); else store.del('eid');
  S.user = null; S.empresaId = null; S.plan = null;
  try { await api('POST', `/saas/colegios/${sop.empresaId}/soporte/fin`, {}, false); } catch (e) { /* ya quedo registrado el inicio */ }
  location.hash = '#/saas-colegio?id=' + sop.empresaId;
  if (!silencioso) toast('Volviste a la consola SaaS', 'ok');
  await start();
}
const soporteActivo = () => { try { return JSON.parse(store.get('sop') || 'null'); } catch (e) { return null; } };
