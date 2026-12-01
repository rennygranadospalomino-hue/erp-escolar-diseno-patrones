/* Pantalla de Admision (CRM): embudo, ficha, seguimiento, tareas, conversion y reportes. */
'use strict';
const ETAPAS_CRM = [['NUEVO', 'Nuevo', '#86b6ef'], ['CONTACTADO', 'Contactado', '#5598e7'], ['VISITA', 'Visita', '#2a78d6'], ['ENTREVISTA', 'Entrevista', '#1f4fa8'], ['VACANTE', 'Vacante reservada', '#d4a017']];
const CANALES_CRM = [['WEB', 'Web'], ['REFERIDO', 'Referido'], ['FACEBOOK', 'Facebook'], ['INSTAGRAM', 'Instagram'], ['WHATSAPP', 'WhatsApp'], ['LLAMADA', 'Llamada'], ['VISITA_DIRECTA', 'Visita directa'], ['OTRO', 'Otro']];
const TIPOS_CRM = [['LLAMADA', 'Llamada'], ['WHATSAPP', 'WhatsApp'], ['CORREO', 'Correo'], ['VISITA', 'Visita'], ['ENTREVISTA', 'Entrevista'], ['NOTA', 'Nota']];
const nombreCanal = c => (CANALES_CRM.find(x => x[0] === c) || [0, c])[1];
const nombreEtapa = e => (ETAPAS_CRM.find(x => x[0] === e) || [0, e])[1];
const inicialesDe = n => String(n || '?').split(/\s+/).filter(Boolean).slice(0, 2).map(p => p[0]).join('').toUpperCase();
function hace(dt) {
  if (!dt) return 'sin contacto';
  const m = Math.floor((Date.now() - new Date(dt).getTime()) / 60000);
  if (m < 1) return 'ahora'; if (m < 60) return 'hace ' + m + ' min'; const hh = Math.floor(m / 60);
  if (hh < 24) return 'hace ' + hh + ' h'; const d = Math.floor(hh / 24); return 'hace ' + d + (d === 1 ? ' dia' : ' dias');
}
const crmEstado = { vista: 'embudo', q: '', canal: '', asesor: '' };

async function vAdmision(v) {
  $('#topr').innerHTML = can('crm.manage') ? '<button class="btn pri" id="nl">' + icon('plus', 16) + 'Nuevo prospecto</button>' : '';
  if ($('#nl')) $('#nl').onclick = () => formLead(null, () => route());
  const [leads, res, asesores, tareas] = await Promise.all([get('/crm/leads'), get('/crm/resumen'), get('/crm/asesores').catch(() => []), get('/crm/tareas?mias=true').catch(() => [])]);
  const k = (color, ic, l, n, chip, t) => kpi2(color, ic, l, n, chip, t);
  const abiertos = leads.filter(l => l.estado === 'ABIERTO');
  v.innerHTML = `<div class="kpis">${k('blue', 'funnel', 'Prospectos abiertos', res.abiertos, String(res.embudo.find(x => x.etapa === 'NUEVO').total), 'nuevos sin contactar')}
    ${k('green', 'check', 'Matriculados (ganados)', res.ganados, res.conversion + '%', 'de conversion')}
    ${k('amber', 'cal', 'Tareas pendientes', tareas.length, String(tareas.filter(t => t.vencida).length), 'vencidas (mis tareas)')}
    ${k('red', 'alert', 'Perdidos', res.perdidos, String(res.abiertos + res.ganados + res.perdidos), 'prospectos en total')}</div>
    <div class="card"><div class="bar"><div class="segb" id="tabs">${[['embudo', 'Embudo'], ['cerrados', 'Cerrados'], ['reportes', 'Reportes']].map(t => `<button data-t="${t[0]}" class="${crmEstado.vista === t[0] ? 'on ASISTIO' : ''}">${t[1]}</button>`).join('')}</div>
      <input id="bq" placeholder="Buscar prospecto..." value="${h(crmEstado.q)}" style="min-width:220px">
      <select id="bc"><option value="">Todos los canales</option>${CANALES_CRM.map(c => `<option value="${c[0]}" ${crmEstado.canal === c[0] ? 'selected' : ''}>${c[1]}</option>`).join('')}</select>
      <select id="ba"><option value="">Todos los asesores</option>${asesores.map(a => `<option value="${a.id}" ${String(a.id) === crmEstado.asesor ? 'selected' : ''}>${h(a.nombre)}</option>`).join('')}</select></div></div>
    <div id="vista"></div>`;
  const filtrar = l => (!crmEstado.q || [l.codigo, l.apoderadoNombres, l.apoderadoApellidos, l.alumnoNombres, l.alumnoApellidos, l.telefono, l.email].join(' ').toLowerCase().includes(crmEstado.q.toLowerCase()))
    && (!crmEstado.canal || l.canal === crmEstado.canal) && (!crmEstado.asesor || String(l.asesorId) === crmEstado.asesor);
  const pintar = () => {
    if (crmEstado.vista === 'embudo') pintarEmbudo($('#vista'), abiertos.filter(filtrar), tareas);
    else if (crmEstado.vista === 'cerrados') pintarCerrados($('#vista'), leads.filter(l => l.estado !== 'ABIERTO').filter(filtrar));
    else pintarReportes($('#vista'), res);
  };
  $('#tabs').querySelectorAll('button').forEach(b => b.onclick = () => { crmEstado.vista = b.dataset.t; $('#tabs').querySelectorAll('button').forEach(x => x.className = x.dataset.t === crmEstado.vista ? 'on ASISTIO' : ''); pintar(); });
  $('#bq').oninput = e => { crmEstado.q = e.target.value; pintar(); };
  $('#bc').onchange = e => { crmEstado.canal = e.target.value; pintar(); };
  $('#ba').onchange = e => { crmEstado.asesor = e.target.value; pintar(); };
  pintar();
}

function tarjetaLead(l) {
  return `<div class="lcard" draggable="${can('crm.manage')}" data-id="${l.id}">
    <div class="lc-top"><b>${h(l.alumnoNombres)} ${h(l.alumnoApellidos || '')}</b>${l.tareasPendientes ? `<span class="tag warn" title="Tareas pendientes">${l.tareasPendientes}</span>` : ''}</div>
    <div class="muted">${h(l.apoderadoNombres)} ${h(l.apoderadoApellidos || '')}</div>
    <div class="lc-tags">${l.grado ? tag(l.grado + ' ' + (l.nivel || ''), 'info') : ''}${tag(nombreCanal(l.canal))}</div>
    <div class="lc-foot"><span class="muted">${hace(l.ultimaInteraccion)}</span><span class="av sm" title="${h(l.asesor || 'Sin asesor')}">${h(inicialesDe(l.asesor))}</span></div></div>`;
}
function pintarEmbudo(el, leads, tareas) {
  el.innerHTML = `<div class="kanban">${ETAPAS_CRM.map(e => { const ls = leads.filter(l => l.etapa === e[0]); return `<div class="kcol" data-e="${e[0]}"><div class="kh" style="border-top-color:${e[2]}"><b>${e[1]}</b><span class="tag">${ls.length}</span></div>
    <div class="kb">${ls.map(tarjetaLead).join('') || '<div class="kempty">Sin prospectos</div>'}</div></div>`; }).join('')}</div>
    ${tareas.length ? `<div class="card"><div class="hd"><div><h2>Mis tareas pendientes</h2><p>Seguimientos asignados a ti</p></div></div><div id="tareas">${tareas.map(t => `<label class="trow"><input type="checkbox" data-t="${t.id}" ${can('crm.manage') ? '' : 'disabled'}><span><b>${h(t.titulo)}</b> <span class="muted">- ${h(t.lead)}</span></span><span class="sp"></span>${t.vence ? tag(fdate(t.vence), t.vencida ? 'bad' : '') : ''}<button class="btn sm" data-l="${t.leadId}" type="button">Ver</button></label>`).join('')}</div></div>` : ''}`;
  el.querySelectorAll('.lcard').forEach(c => {
    c.onclick = () => abrirLead(Number(c.dataset.id));
    c.ondragstart = ev => { ev.dataTransfer.setData('text/plain', c.dataset.id); c.classList.add('drag'); };
    c.ondragend = () => c.classList.remove('drag');
  });
  el.querySelectorAll('.kcol').forEach(col => {
    col.ondragover = ev => { ev.preventDefault(); col.classList.add('over'); };
    col.ondragleave = () => col.classList.remove('over');
    col.ondrop = async ev => {
      ev.preventDefault(); col.classList.remove('over'); const id = ev.dataTransfer.getData('text/plain'); if (!id || !can('crm.manage')) return;
      try { await api('PATCH', `/crm/leads/${id}/etapa?valor=${col.dataset.e}`, {}); toast('Movido a ' + nombreEtapa(col.dataset.e), 'ok'); route(); } catch (e) { fail(e); }
    };
  });
  el.querySelectorAll('[data-t]').forEach(c => c.onchange = async () => { try { await api('PATCH', `/crm/tareas/${c.dataset.t}?hecha=true`, {}); toast('Tarea completada', 'ok'); route(); } catch (e) { fail(e); } });
  el.querySelectorAll('[data-l]').forEach(b => b.onclick = ev => { ev.preventDefault(); abrirLead(Number(b.dataset.l)); });
}
function pintarCerrados(el, ls) {
  el.innerHTML = `<div class="card">${ls.length ? `<div class="tw"><table><tr><th>Codigo</th><th>Alumno</th><th>Apoderado</th><th>Canal</th><th>Asesor</th><th>Resultado</th><th></th></tr>
    ${ls.map(l => `<tr><td>${h(l.codigo)}</td><td><b>${h(l.alumnoNombres)} ${h(l.alumnoApellidos || '')}</b></td><td>${h(l.apoderadoNombres)} ${h(l.apoderadoApellidos || '')}<br><small class="muted">${h(l.telefono || l.email || '')}</small></td><td>${h(nombreCanal(l.canal))}</td><td>${h(l.asesor || '-')}</td>
    <td>${l.estado === 'GANADO' ? tag('Matriculado', 'ok') : tag('Perdido', 'bad')}${l.motivoPerdida ? `<br><small class="muted">${h(l.motivoPerdida)}</small>` : ''}</td><td class="r"><button class="btn sm" data-id="${l.id}">Ver</button></td></tr>`).join('')}</table></div>` : '<div class="empty">Todavia no hay prospectos cerrados</div>'}</div>`;
  el.querySelectorAll('[data-id]').forEach(b => b.onclick = () => abrirLead(Number(b.dataset.id)));
}
function pintarReportes(el, r) {
  const maxE = Math.max(...r.embudo.map(x => x.total), 1);
  el.innerHTML = `<div class="row3"><div class="card"><div class="hd"><div><h2>Embudo de admision</h2><p>Prospectos abiertos por etapa</p></div></div>${chartHBars(r.embudo.map((x, i) => ({ label: nombreEtapa(x.etapa), value: x.total, max: maxE, text: String(x.total), color: ETAPAS_CRM[i][2], tip: tipRows(nombreEtapa(x.etapa), [{ k: 'Prospectos', v: x.total, c: ETAPAS_CRM[i][2] }]) })))}</div>
    <div class="card"><div class="hd"><div><h2>Conversion por canal</h2><p>Matriculados sobre total captado</p></div></div>${chartHBars(r.canales.map(c => ({ label: nombreCanal(c.canal), sub: c.ganados + ' matriculados - ' + c.perdidos + ' perdidos', value: c.total, text: String(c.total), tip: tipRows(nombreCanal(c.canal), [{ k: 'Captados', v: c.total, c: 'var(--s1)' }, { k: 'Matriculados', v: c.ganados }, { k: 'Perdidos', v: c.perdidos }, { k: 'Conversion', v: (c.total ? Math.round(100 * c.ganados / c.total) : 0) + '%' }]) })))}</div>
    <div class="card"><div class="hd"><div><h2>Resultados por asesor</h2><p>Prospectos asignados y matriculados</p></div></div>${chartHBars(r.asesores.map(a => ({ label: a.asesor || 'Sin asesor', sub: a.ganados + ' matriculados', value: a.total, text: String(a.total), tip: tipRows(a.asesor || 'Sin asesor', [{ k: 'Asignados', v: a.total, c: 'var(--s1)' }, { k: 'Matriculados', v: a.ganados }, { k: 'Conversion', v: (a.total ? Math.round(100 * a.ganados / a.total) : 0) + '%' }]) })))}</div></div>`;
}

/* ---------- ficha ---------- */
async function abrirLead(id) {
  let d; try { d = await get('/crm/leads/' + id); } catch (e) { return fail(e); }
  const l = d.lead, abierto = l.estado === 'ABIERTO', puede = can('crm.manage');
  const asesores = await get('/crm/asesores').catch(() => []);
  const wa = l.telefono ? 'https://wa.me/51' + String(l.telefono).replace(/\D/g, '').replace(/^51/, '') : null;
  modal(`${l.alumnoNombres} ${l.alumnoApellidos || ''}`, `
    <div class="bar"><span>${tag(l.codigo || '')}</span><span>${l.estado === 'ABIERTO' ? tag(nombreEtapa(l.etapa), 'info') : l.estado === 'GANADO' ? tag('Matriculado', 'ok') : tag('Perdido', 'bad')}</span><span class="sp"></span>
      ${puede && abierto ? `<label style="display:flex;gap:6px;align-items:center">Etapa<select id="etp">${ETAPAS_CRM.map(e => `<option value="${e[0]}" ${e[0] === l.etapa ? 'selected' : ''}>${e[1]}</option>`).join('')}</select></label>` : ''}</div>
    <div class="grid g2"><div><h3>Contacto</h3><div><b>${h(l.apoderadoNombres)} ${h(l.apoderadoApellidos || '')}</b></div>
      <div>${l.telefono ? `${h(l.telefono)} <a href="${wa}" target="_blank" rel="noopener">WhatsApp</a>` : '<span class="muted">Sin telefono</span>'}</div>
      <div>${l.email ? `<a href="mailto:${h(l.email)}">${h(l.email)}</a>` : '<span class="muted">Sin correo</span>'}</div>
      <div class="muted" style="margin-top:8px">Interes: ${h(l.grado ? l.grado + ' ' + l.nivel : 'sin definir')} &middot; Canal: ${h(nombreCanal(l.canal))}</div>
      <div class="muted">Asesor: ${h(l.asesor || 'Sin asesor')}</div>${l.observaciones ? `<p>${h(l.observaciones)}</p>` : ''}
      ${l.motivoPerdida ? `<div class="err" style="margin-top:8px">Motivo de perdida: ${h(l.motivoPerdida)}</div>` : ''}</div>
    <div><h3>Seguimiento</h3>${puede ? `<form id="fi" class="bar" style="margin-bottom:8px"><select name="tipo">${TIPOS_CRM.map(t => `<option value="${t[0]}">${t[1]}</option>`).join('')}</select><input name="detalle" placeholder="Que se hablo / acordo..." required maxlength="500" style="flex:1;min-width:140px"><button class="btn pri sm">Registrar</button></form>` : ''}
      <div class="tl">${d.interacciones.length ? d.interacciones.map(i => `<div class="tli"><b>${h((TIPOS_CRM.find(t => t[0] === i.tipo) || [0, i.tipo])[1])}</b> <span class="muted">${hace(i.fecha)} - ${h(i.usuario || '')}</span><div>${h(i.detalle)}</div></div>`).join('') : '<div class="muted">Sin interacciones todavia</div>'}</div></div></div>
    <div><h3>Tareas</h3>${puede && abierto ? `<form id="ft" class="bar" style="margin-bottom:8px"><input name="titulo" placeholder="Nueva tarea (ej. Llamar el lunes)" required maxlength="150" style="flex:1;min-width:160px"><input name="vence" type="date"><select name="asignado">${asesores.map(a => `<option value="${a.id}" ${a.id === S.user.id ? 'selected' : ''}>${h(a.nombre)}</option>`).join('')}</select><button class="btn sm">Agregar</button></form>` : ''}
      ${d.tareas.length ? d.tareas.map(t => `<label class="trow"><input type="checkbox" data-t="${t.id}" ${t.hecha ? 'checked' : ''} ${puede ? '' : 'disabled'}><span class="${t.hecha ? 'muted' : ''}" style="${t.hecha ? 'text-decoration:line-through' : ''}">${h(t.titulo)}</span><span class="sp"></span>${t.vence ? tag(fdate(t.vence), t.vencida ? 'bad' : '') : ''}<small class="muted">${h(t.asignado || '')}</small></label>`).join('') : '<div class="muted">Sin tareas</div>'}</div>
    <div class="bar" style="margin-top:6px">${puede ? '<button class="btn" id="ed">Editar datos</button>' : ''}<span class="sp"></span>
      ${puede && l.estado === 'PERDIDO' ? '<button class="btn" id="re">Reabrir</button>' : ''}${puede && abierto ? '<button class="btn bad" id="pe">Marcar perdido</button><button class="btn pri" id="co" style="background:var(--gold);border-color:var(--gold);color:#0a1f44">Convertir en alumno</button>' : ''}</div>`, {
    wide: true, onMount: (b, close) => {
      const recargar = () => { close(); route(); };
      const q1 = s => b.querySelector(s);
      if (q1('#etp')) q1('#etp').onchange = async e => { try { await api('PATCH', `/crm/leads/${id}/etapa?valor=${e.target.value}`, {}); toast('Etapa actualizada', 'ok'); recargar(); } catch (er) { fail(er); } };
      if (q1('#fi')) q1('#fi').onsubmit = async ev => { ev.preventDefault(); const f = ev.target; try { await post(`/crm/leads/${id}/interacciones`, { tipo: f.tipo.value, detalle: f.detalle.value }); abrirLead(id); route(); } catch (er) { fail(er); } };
      if (q1('#ft')) q1('#ft').onsubmit = async ev => { ev.preventDefault(); const f = ev.target; try { await post(`/crm/leads/${id}/tareas`, { titulo: f.titulo.value, vence: f.vence.value || null, asignadoId: Number(f.asignado.value) }); abrirLead(id); route(); } catch (er) { fail(er); } };
      b.querySelectorAll('[data-t]').forEach(c => c.onchange = async () => { try { await api('PATCH', `/crm/tareas/${c.dataset.t}?hecha=${c.checked}`, {}); abrirLead(id); route(); } catch (er) { fail(er); } });
      if (q1('#ed')) q1('#ed').onclick = () => formLead(l, () => { route(); abrirLead(id); });
      if (q1('#re')) q1('#re').onclick = async () => { try { await post(`/crm/leads/${id}/reabrir`); toast('Prospecto reabierto', 'ok'); recargar(); } catch (er) { fail(er); } };
      if (q1('#pe')) q1('#pe').onclick = () => modal('Marcar como perdido', '<form id="fp"><label>Motivo<input name="m" required maxlength="200" autofocus placeholder="Ej. Eligio otro colegio"></label><div id="fe" class="err hide" style="margin-top:10px"></div><div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn bad">Confirmar</button></div></form>', {
        onMount: (bb, c2) => bb.querySelector('#fp').onsubmit = async ev => { ev.preventDefault(); try { await post(`/crm/leads/${id}/perder`, { motivo: ev.target.m.value }); c2(); toast('Prospecto marcado como perdido', 'ok'); route(); } catch (er) { showErr(bb, er); } } });
      if (q1('#co')) q1('#co').onclick = () => formConversion(l);
    }
  });
}

/* ---------- formularios ---------- */
async function formLead(l, despues) {
  const [grados, asesores] = await Promise.all([can('academico.read') ? get('/academico/grados').catch(() => []) : [], get('/crm/asesores').catch(() => [])]);
  const v = l || {};
  modal(l ? 'Editar prospecto' : 'Nuevo prospecto', `<form id="fl"><div class="form">
    <label>Nombres del apoderado<input name="apoderadoNombres" required value="${h(v.apoderadoNombres || '')}"></label><label>Apellidos del apoderado<input name="apoderadoApellidos" value="${h(v.apoderadoApellidos || '')}"></label>
    <label>Telefono / WhatsApp<input name="telefono" value="${h(v.telefono || '')}"></label><label>Correo<input name="email" type="email" value="${h(v.email || '')}"></label>
    <label>Nombres del alumno<input name="alumnoNombres" required value="${h(v.alumnoNombres || '')}"></label><label>Apellidos del alumno<input name="alumnoApellidos" value="${h(v.alumnoApellidos || '')}"></label>
    <label>Grado de interes<select name="gradoId"><option value="">Sin definir</option>${grados.map(g => `<option value="${g.id}" ${g.id === v.gradoId ? 'selected' : ''}>${h(g.nivel)} - ${h(g.nombre)}</option>`).join('')}</select></label>
    <label>Canal de captacion<select name="canal">${CANALES_CRM.map(c => `<option value="${c[0]}" ${c[0] === (v.canal || 'WHATSAPP') ? 'selected' : ''}>${c[1]}</option>`).join('')}</select></label>
    <label>Asesor<select name="asesorId">${asesores.map(a => `<option value="${a.id}" ${a.id === (v.asesorId || S.user.id) ? 'selected' : ''}>${h(a.nombre)}</option>`).join('')}</select></label>
    <label>Observaciones<input name="observaciones" maxlength="500" value="${h(v.observaciones || '')}"></label></div>
    <p class="muted">Indique al menos un telefono o un correo.</p><div id="fe" class="err hide"></div><div class="bar" style="margin-top:10px"><span class="sp"></span><button class="btn pri">Guardar</button></div></form>`, {
    onMount: (b, close) => b.querySelector('#fl').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.gradoId = o.gradoId ? Number(o.gradoId) : null; o.asesorId = o.asesorId ? Number(o.asesorId) : null;
      Object.keys(o).forEach(k => { if (o[k] === '') o[k] = null; });
      try { if (l) await api('PUT', '/crm/leads/' + l.id, o); else await post('/crm/leads', o); close(); toast(l ? 'Prospecto actualizado' : 'Prospecto registrado', 'ok'); despues(); } catch (e) { showErr(b, e); }
    }
  });
}
async function formConversion(l) {
  const puedeMat = can('matricula.manage') && S.anioId;
  const vac = puedeMat ? (await get('/matriculas/vacantes?anioId=' + S.anioId).catch(() => [])).filter(x => x.disponibles > 0) : [];
  const ape = String(l.alumnoApellidos || '').trim().split(/\s+/);
  const apa = String(l.apoderadoApellidos || '').trim().split(/\s+/);
  modal('Convertir en alumno', `<form id="fc"><p class="muted">Se creara la ficha del alumno y del apoderado${vac.length ? ' y la matricula' : ''} en un solo paso.</p>
    <h3>Alumno: ${h(l.alumnoNombres)}</h3><div class="form">
    <label>Tipo doc.<select name="alumnoTipoDoc"><option>DNI</option><option>CE</option><option>PASAPORTE</option><option>PTP</option><option>OTRO</option></select></label><label>Nro. documento<input name="alumnoNroDoc" required maxlength="20"></label>
    <label>Apellido paterno<input name="alumnoApellidoPaterno" value="${h(ape[0] || '')}" required></label><label>Apellido materno<input name="alumnoApellidoMaterno" value="${h(ape.slice(1).join(' '))}"></label>
    <label>Fecha de nacimiento<input name="fechaNacimiento" type="date" required></label><label>Sexo<select name="sexo"><option value="M">Masculino</option><option value="F">Femenino</option></select></label></div>
    <h3 style="margin-top:14px">Apoderado: ${h(l.apoderadoNombres)} ${h(l.apoderadoApellidos || '')}</h3><div class="form">
    <label>Tipo doc.<select name="apoderadoTipoDoc"><option>DNI</option><option>CE</option><option>PASAPORTE</option><option>PTP</option><option>OTRO</option></select></label><label>Nro. documento<input name="apoderadoNroDoc" required maxlength="20"></label>
    <label>Apellido paterno<input name="apoderadoApellidoPaterno" value="${h(apa[0] || '')}" required></label><label>Apellido materno<input name="apoderadoApellidoMaterno" value="${h(apa.slice(1).join(' '))}"></label>
    <label>Parentesco<select name="parentesco">${['MADRE', 'PADRE', 'TUTOR', 'ABUELO', 'TIO', 'HERMANO', 'OTRO'].map(p => `<option>${p}</option>`).join('')}</select></label></div>
    ${puedeMat ? `<h3 style="margin-top:14px">Matricula (opcional)</h3><label>Seccion con vacantes<select name="seccionId"><option value="">No matricular todavia</option>${vac.map(x => `<option value="${x.seccionId}">${h(x.nivel)} - ${h(x.grado)} ${h(x.seccion)} (${x.disponibles} vacantes)</option>`).join('')}</select></label>` : ''}
    <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn pri">Convertir</button></div></form>`, {
    wide: true, onMount: (b, close) => b.querySelector('#fc').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target));
      const body = { ...o, seccionId: o.seccionId ? Number(o.seccionId) : null, anioEscolarId: o.seccionId ? S.anioId : null };
      Object.keys(body).forEach(k => { if (body[k] === '') body[k] = null; });
      try { const r = await post(`/crm/leads/${l.id}/convertir`, body); close(); toast(r.matriculaId ? 'Alumno creado y matriculado' : 'Alumno creado', 'ok'); route(); } catch (e) { showErr(b, e); }
    }
  });
}
