/* Comunicaciones: comunicados, agenda, mensajeria interna y notificaciones. Usa utilidades globales de app.js. */
'use strict';
const AUDIENCIAS = { TODOS: 'Todos', APODERADOS: 'Apoderados', ALUMNOS: 'Alumnos', DOCENTES: 'Docentes', PERSONAL: 'Personal', NIVEL: 'Un nivel', GRADO: 'Un grado', SECCION: 'Una seccion' };
const fdt = v => v ? fdate(String(v).slice(0, 10)) + ' ' + String(v).slice(11, 16) : '';

/* Campos de audiencia con selector dependiente (nivel / grado / seccion). */
async function camposAudiencia() {
  let niv = [], gra = [], sec = [];
  try { [niv, gra, sec] = await Promise.all([get('/academico/niveles'), get('/academico/grados'), get('/academico/secciones')]); } catch (e) { /* sin permiso academico */ }
  const html = `<label>Dirigido a<select name="audiencia" id="aud">${Object.entries(AUDIENCIAS).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}</select></label>
    <label id="l-n" class="hide">Nivel<select name="nivelId">${niv.map(x => `<option value="${x.id}">${h(x.nombre)}</option>`).join('')}</select></label>
    <label id="l-g" class="hide">Grado<select name="gradoId">${gra.map(x => `<option value="${x.id}">${h(x.nivel)} - ${h(x.nombre)}</option>`).join('')}</select></label>
    <label id="l-s" class="hide">Seccion<select name="seccionId">${sec.map(x => `<option value="${x.id}">${h(x.anio)} ${h(x.nivel)} ${h(x.grado)} "${h(x.nombre)}"</option>`).join('')}</select></label>`;
  const bind = root => {
    const f = () => { const a = root.querySelector('#aud').value; root.querySelector('#l-n').classList.toggle('hide', a !== 'NIVEL'); root.querySelector('#l-g').classList.toggle('hide', a !== 'GRADO'); root.querySelector('#l-s').classList.toggle('hide', a !== 'SECCION'); };
    root.querySelector('#aud').onchange = f; f();
  };
  return { html, bind };
}
const limpiarAudiencia = o => {
  const mapa = { nivelId: 'NIVEL', gradoId: 'GRADO', seccionId: 'SECCION' };
  Object.keys(mapa).forEach(k => { if (o[k] === '' || o[k] === undefined || o.audiencia !== mapa[k]) delete o[k]; else o[k] = Number(o[k]); });
};
const audTxt = x => AUDIENCIAS[x.audiencia] || x.audiencia;

async function vComunicaciones(v) {
  const gestor = can('comunicaciones.manage');
  let tab = 'comunicados', carpeta = 'recibidos';
  $('#topr').innerHTML = '';
  const tabs = [['comunicados', 'Comunicados'], ['agenda', 'Agenda'], ['mensajes', 'Mensajes']].concat(gestor ? [['notificaciones', 'Notificaciones']] : []);
  v.innerHTML = `<div class="card"><div class="bar">${tabs.map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}<span class="sp"></span><span id="acc"></span></div></div><div id="cont"></div>`;
  const pintar = async () => {
    v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab));
    $('#acc').innerHTML = '';
    await ({ comunicados: pComunicados, agenda: pAgenda, mensajes: pMensajes, notificaciones: pNotificaciones })[tab]();
  };

  /* ---- Comunicados ---- */
  const pComunicados = async () => {
    const l = await get('/comunicaciones/comunicados');
    $('#acc').innerHTML = gestor ? '<button class="btn pri" id="nc">+ Comunicado</button>' : '';
    const etq = c => c.estado === 'PUBLICADO' ? tag('PUBLICADO', 'ok') : c.estado === 'BORRADOR' ? tag('BORRADOR', 'warn') : tag('ARCHIVADO');
    $('#cont').innerHTML = l.length ? l.map(c => `<div class="card"><div class="bar"><b>${h(c.titulo)}</b> ${!gestor && !c.leido ? tag('Nuevo', 'info') : ''} ${gestor ? etq(c) : ''}
        <span class="sp"></span><small class="muted">${audTxt(c)} - ${fdt(c.publicadoEn || c.creadoEn)}${c.autor ? ' - ' + h(c.autor) : ''}${gestor && c.estado !== 'BORRADOR' ? ` - leido por ${c.lecturas}` : ''}</small></div>
        <p style="white-space:pre-wrap;margin:8px 0">${h(c.cuerpo)}</p>
        <div class="bar">${!gestor && !c.leido ? `<button class="btn sm" data-l="${c.id}">Marcar como leido</button>` : ''}${gestor && c.estado === 'BORRADOR' ? `<button class="btn sm pri" data-p="${c.id}">Publicar</button> <button class="btn sm" data-d="${c.id}">Eliminar</button>` : ''}${gestor && c.estado === 'PUBLICADO' ? `<button class="btn sm" data-a="${c.id}">Archivar</button>` : ''}</div></div>`).join('') : '<div class="card"><div class="empty">No hay comunicados</div></div>';
    const acc = (sel, fn, msg) => $('#cont').querySelectorAll(sel).forEach(b => b.onclick = async () => { try { const r = await fn(b); toast(typeof msg === 'function' ? msg(r) : msg, 'ok'); pintar(); } catch (e) { fail(e); } });
    acc('[data-l]', b => post(`/comunicaciones/comunicados/${b.dataset.l}/leido`), 'Marcado como leido');
    acc('[data-p]', b => post(`/comunicaciones/comunicados/${b.dataset.p}/publicar`), r => `Publicado (${r.notificaciones} notificaciones en cola)`);
    acc('[data-a]', b => post(`/comunicaciones/comunicados/${b.dataset.a}/archivar`), 'Archivado');
    acc('[data-d]', b => api('DELETE', `/comunicaciones/comunicados/${b.dataset.d}`), 'Eliminado');
    if ($('#nc')) $('#nc').onclick = async () => {
      const au = await camposAudiencia();
      modal('Nuevo comunicado', formBase(`<label class="full">Titulo<input name="titulo" required maxlength="150"></label><label class="full">Mensaje<textarea name="cuerpo" rows="6" required maxlength="5000"></textarea></label>${au.html}
        <label class="full"><span>Enviar tambien por: <input type="checkbox" name="porCorreo"> Correo <input type="checkbox" name="porWhatsapp"> WhatsApp <input type="checkbox" name="porSms"> SMS</span></label>
        <label class="full"><span><input type="checkbox" name="publicar" checked> Publicar ahora (si no, queda en borrador)</span></label>`, 'Guardar'), { wide: true, onMount: (m, close) => {
        au.bind(m);
        m.querySelector('#ff').onsubmit = async ev => {
          ev.preventDefault(); const f = ev.target, o = Object.fromEntries(new FormData(f));
          ['porCorreo', 'porWhatsapp', 'porSms', 'publicar'].forEach(k => { o[k] = f[k].checked; }); limpiarAudiencia(o);
          try { const r = await post('/comunicaciones/comunicados', o); close(); toast(o.publicar ? `Publicado (${r.notificaciones} notificaciones en cola)` : 'Guardado como borrador', 'ok'); pintar(); } catch (e) { showErr(m, e); }
        }; } });
    };
  };

  /* ---- Agenda ---- */
  const pAgenda = async () => {
    const l = await get('/comunicaciones/agenda');
    $('#acc').innerHTML = gestor ? '<button class="btn pri" id="ne">+ Evento</button>' : '';
    $('#cont').innerHTML = `<div class="card">${l.length ? `<div class="tw"><table><tr><th>Fecha</th><th>Evento</th><th>Lugar</th><th>Para</th><th></th></tr>
      ${l.map(x => `<tr><td>${fdate(x.fechaInicio)}${x.fechaFin !== x.fechaInicio ? ' al ' + fdate(x.fechaFin) : ''}${x.hora ? ' ' + h(String(x.hora).slice(0, 5)) : ''}</td><td><b>${h(x.titulo)}</b>${x.descripcion ? `<br><small class="muted">${h(x.descripcion)}</small>` : ''}</td><td>${h(x.lugar || '')}</td><td>${audTxt(x)}</td>
      <td class="r">${gestor ? `<button class="btn sm" data-d="${x.id}">Quitar</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">No hay eventos proximos</div>'}</div>`;
    $('#cont').querySelectorAll('[data-d]').forEach(b => b.onclick = async () => { try { await api('DELETE', `/comunicaciones/agenda/${b.dataset.d}`); toast('Evento quitado', 'ok'); pintar(); } catch (e) { fail(e); } });
    if ($('#ne')) $('#ne').onclick = async () => {
      const au = await camposAudiencia();
      modal('Nuevo evento', formBase(`<label class="full">Titulo<input name="titulo" required maxlength="150"></label><label>Inicio<input name="fechaInicio" type="date" value="${hoyIso()}" required></label><label>Fin (opcional)<input name="fechaFin" type="date"></label>
        <label>Hora<input name="hora" type="time"></label><label>Lugar<input name="lugar" maxlength="120"></label><label class="full">Descripcion<input name="descripcion" maxlength="500"></label>${au.html}`, 'Guardar'), { wide: true, onMount: (m, close) => {
        au.bind(m);
        m.querySelector('#ff').onsubmit = async ev => {
          ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); limpiarAudiencia(o);
          ['fechaFin', 'hora', 'lugar', 'descripcion'].forEach(k => { if (!o[k]) delete o[k]; });
          try { await post('/comunicaciones/agenda', o); close(); toast('Evento creado', 'ok'); pintar(); } catch (e) { showErr(m, e); }
        }; } });
    };
  };

  /* ---- Mensajes ---- */
  const pMensajes = async () => {
    const l = await get('/comunicaciones/mensajes?tipo=' + carpeta);
    $('#acc').innerHTML = '<button class="btn pri" id="nm">+ Mensaje</button>';
    $('#cont').innerHTML = `<div class="card"><div class="bar"><button class="btn sm ${carpeta === 'recibidos' ? 'pri' : ''}" data-c="recibidos">Recibidos</button> <button class="btn sm ${carpeta === 'enviados' ? 'pri' : ''}" data-c="enviados">Enviados</button></div>
      ${l.length ? `<div class="tw"><table><tr><th>${carpeta === 'recibidos' ? 'De' : 'Para'}</th><th>Asunto</th><th>Fecha</th></tr>
      ${l.map(x => `<tr style="cursor:pointer" data-m="${x.id}"><td>${h(carpeta === 'recibidos' ? x.de : x.para)}</td><td>${carpeta === 'recibidos' && !x.leidoEn ? '<b>' + h(x.asunto) + '</b>' : h(x.asunto)}</td><td>${fdt(x.creadoEn)}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin mensajes</div>'}</div>`;
    $('#cont').querySelectorAll('[data-c]').forEach(b => b.onclick = () => { carpeta = b.dataset.c; pintar(); });
    $('#cont').querySelectorAll('[data-m]').forEach(r => r.onclick = async () => {
      try {
        const x = await get('/comunicaciones/mensajes/' + r.dataset.m);
        modal(x.asunto, `<p class="muted">De ${h(x.de)} para ${h(x.para)} - ${fdt(x.creadoEn)}</p><p style="white-space:pre-wrap">${h(x.cuerpo)}</p><div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn sm" id="del">Eliminar</button></div>`, { onMount: (m, close) => {
          m.querySelector('#del').onclick = async () => { try { await api('DELETE', '/comunicaciones/mensajes/' + x.id); close(); pintar(); } catch (e) { fail(e); } }; } });
        if (carpeta === 'recibidos' && !x.leidoEn) setTimeout(pintar, 300);
      } catch (e) { fail(e); }
    });
    $('#nm').onclick = async () => {
      const cs = await get('/comunicaciones/mensajes/contactos');
      modal('Nuevo mensaje', formBase(`<label class="full">Para<select name="aUsuarioId" required>${cs.map(c => `<option value="${c.id}">${h(c.nombre)} (${h(c.roles || '')})</option>`).join('')}</select></label>
        <label class="full">Asunto<input name="asunto" required maxlength="150"></label><label class="full">Mensaje<textarea name="cuerpo" rows="6" required maxlength="5000"></textarea></label>`, 'Enviar'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
        ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.aUsuarioId = Number(o.aUsuarioId);
        try { await post('/comunicaciones/mensajes', o); close(); toast('Mensaje enviado', 'ok'); carpeta = 'enviados'; pintar(); } catch (e) { showErr(m, e); } } });
    };
  };

  /* ---- Notificaciones (cola de envio) ---- */
  const pNotificaciones = async () => {
    const [l, r] = await Promise.all([get('/comunicaciones/notificaciones'), get('/comunicaciones/notificaciones/resumen')]);
    $('#acc').innerHTML = '<button class="btn" id="rc">Recordar deudas vencidas</button> <button class="btn pri" id="pr">Procesar cola</button>';
    $('#cont').innerHTML = `<div class="card"><div class="note">Pendientes: <b>${r.PENDIENTE}</b> - Enviadas: <b>${r.ENVIADA}</b> - Con error: <b>${r.ERROR}</b>. En modo SIMULADO la cola se marca como enviada sin contactar a un proveedor real (falta configurar correo / WhatsApp / SMS).</div>
      ${l.length ? `<div class="tw"><table><tr><th>Canal</th><th>Destino</th><th>Mensaje</th><th>Origen</th><th>Estado</th><th>Fecha</th></tr>
      ${l.map(n => `<tr><td>${h(n.canal)}</td><td>${h(n.destino)}</td><td>${h(((n.asunto ? n.asunto + ': ' : '') + n.cuerpo).slice(0, 90))}</td><td>${h(n.origenTipo)} #${n.origenId}</td><td>${tag(n.estado, n.estado === 'ENVIADA' ? 'ok' : n.estado === 'ERROR' ? 'bad' : 'info')}${n.error ? `<br><small class="muted">${h(n.error)}</small>` : ''}</td><td>${fdt(n.enviadoEn || n.creadoEn)}</td></tr>`).join('')}</table></div>` : '<div class="empty">La cola esta vacia</div>'}</div>`;
    $('#pr').onclick = async () => { try { const x = await post('/comunicaciones/notificaciones/procesar'); toast(`Procesadas ${x.procesadas}: ${x.enviadas} enviadas, ${x.errores} con error`, x.errores ? 'bad' : 'ok'); pintar(); } catch (e) { fail(e); } };
    $('#rc').onclick = async () => {
      const canal = prompt('Canal del recordatorio (EMAIL, WHATSAPP o SMS):', 'EMAIL'); if (!canal) return;
      try { const x = await post('/comunicaciones/notificaciones/recordatorios-cobranza?canal=' + encodeURIComponent(canal)); toast(`${x.encoladas} recordatorios en cola`, 'ok'); pintar(); } catch (e) { fail(e); }
    };
  };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar(); });
  await pintar();
}
