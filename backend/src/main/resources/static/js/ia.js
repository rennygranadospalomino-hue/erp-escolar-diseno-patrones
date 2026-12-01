/* Analitica IA explicable (riesgo, morosidad, admision, alertas) y asistente virtual. Usa utilidades globales de app.js. */
'use strict';
const claseNivel = n => ({ ALTO: 'bad', MEDIO: 'warn', ALTA: 'ok', MEDIA: 'warn', BAJO: '', BAJA: '' }[n] || '');
const listaFactores = f => `<ul style="margin:4px 0 0 16px;padding:0">${(f || []).map(x => `<li><small>${h(x)}</small></li>`).join('')}</ul>`;

async function vAnalitica(v) {
  const maneja = can('ia.manage');
  let tab = maneja ? 'alertas' : 'morosidad';
  $('#topr').innerHTML = '';
  const tabs = (maneja ? [['alertas', 'Alertas'], ['riesgo', 'Riesgo academico']] : []).concat([['morosidad', 'Morosidad prevista'], ['leads', 'Admision'], ['metodo', 'Como funciona']]);
  v.innerHTML = `<div class="card"><div class="bar">${tabs.map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}<span class="sp"></span><span id="acc"></span></div></div><div id="cont"></div>`;
  const pintar = async () => {
    v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab));
    $('#acc').innerHTML = '';
    await ({ alertas: pAlertas, riesgo: pRiesgo, morosidad: pMorosidad, leads: pLeads, metodo: pMetodo })[tab]();
  };
  const aviso = '<div class="note">Puntajes explicables calculados con reglas visibles. Son ayudas para decidir: ninguna accion se ejecuta automaticamente y toda alerta debe ser revisada por una persona.</div>';

  const pAlertas = async () => {
    const l = await get('/ia/alertas?estado=PENDIENTE');
    $('#acc').innerHTML = '<button class="btn pri" id="gen">Analizar ahora</button>';
    $('#cont').innerHTML = `<div class="card">${aviso}${l.length ? `<div class="tw"><table><tr><th>Tipo</th><th>Alumno</th><th>Nivel</th><th>Por que</th><th>Accion sugerida</th><th></th></tr>
      ${l.map(a => `<tr><td>${h(a.tipo === 'RIESGO' ? 'Riesgo academico' : 'Morosidad')}</td><td><b>${h(a.alumno)}</b></td><td>${tag(a.nivel + ' (' + a.puntaje + ')', claseNivel(a.nivel))}</td><td>${listaFactores(a.factores)}</td><td>${h(a.accionSugerida || '')}</td>
      <td class="r"><button class="btn sm" data-r="${a.id}">Revisada</button> <button class="btn sm" data-x="${a.id}">Descartar</button> ${a.tipo === 'RIESGO' ? `<button class="btn sm" data-i="${a.alumnoId}">Informe</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">No hay alertas pendientes. Pulsa "Analizar ahora" para generarlas.</div>'}</div>`;
    $('#gen').onclick = async () => { try { const r = await post('/ia/alertas/generar'); toast(`${r.creadas} nuevas, ${r.actualizadas} actualizadas, ${r.omitidas} omitidas`, 'ok'); pintar(); } catch (e) { fail(e); } };
    const rev = (sel, estado) => $('#cont').querySelectorAll(sel).forEach(b => b.onclick = async () => {
      const nota = prompt(estado === 'REVISADA' ? 'Que se hizo o se hara? (opcional)' : 'Motivo para descartar (opcional)', '');
      if (nota === null) return;
      try { await api('PATCH', `/ia/alertas/${b.dataset.r || b.dataset.x}`, { estado, nota: nota || null }); toast('Alerta ' + estado.toLowerCase(), 'ok'); pintar(); } catch (e) { fail(e); } });
    rev('[data-r]', 'REVISADA'); rev('[data-x]', 'DESCARTADA');
    $('#cont').querySelectorAll('[data-i]').forEach(b => b.onclick = () => informe(b.dataset.i));
  };
  const informe = async id => {
    try { const r = await get('/ia/resumen/alumno/' + id); modal('Informe de seguimiento', `<pre style="white-space:pre-wrap;font:inherit">${h(r.texto)}</pre>`, { wide: true }); } catch (e) { fail(e); }
  };
  const pRiesgo = async () => {
    const l = await get('/ia/riesgo');
    $('#cont').innerHTML = `<div class="card">${aviso}${l.length ? `<div class="tw"><table><tr><th>Alumno</th><th>Grado</th><th>Nivel</th><th>Factores</th><th></th></tr>
      ${l.map(x => `<tr><td><b>${h(x.alumno)}</b></td><td>${h(x.nivelAcademico)} ${h(x.grado)} "${h(x.seccion)}"</td><td>${tag(x.nivel + ' (' + x.puntaje + ')', claseNivel(x.nivel))}</td><td>${x.factores.length ? listaFactores(x.factores) : '<small class="muted">Sin factores de riesgo</small>'}</td><td class="r"><button class="btn sm" data-i="${x.alumnoId}">Informe</button></td></tr>`).join('')}</table></div>` : '<div class="empty">No hay alumnos matriculados en el anio activo</div>'}</div>`;
    $('#cont').querySelectorAll('[data-i]').forEach(b => b.onclick = () => informe(b.dataset.i));
  };
  const pMorosidad = async () => {
    const l = await get('/ia/morosidad');
    $('#cont').innerHTML = `<div class="card">${aviso}${l.length ? `<div class="tw"><table><tr><th>Alumno</th><th>Nivel</th><th class="r">Deuda vencida</th><th>Factores</th><th>Accion sugerida</th></tr>
      ${l.map(x => `<tr><td><b>${h(x.alumno)}</b></td><td>${tag(x.nivel + ' (' + x.puntaje + ')', claseNivel(x.nivel))}</td><td class="r">${money(x.deudaVencida)}</td><td>${listaFactores(x.factores)}</td><td>${h(x.accionSugerida || '')}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin riesgo de morosidad detectado</div>'}</div>`;
  };
  const pLeads = async () => {
    const r = await get('/ia/leads'), l = r.leads;
    $('#cont').innerHTML = `<div class="card">${aviso}<p class="muted">${r.tasaHistorica != null ? `Tasa historica de conversion: <b>${r.tasaHistorica}%</b> (${r.cerrados} prospectos cerrados).` : 'Aun no hay prospectos cerrados para calcular la tasa historica.'}</p>
      ${l.length ? `<div class="tw"><table><tr><th>Prospecto</th><th>Etapa</th><th>Probabilidad</th><th>Factores</th><th>Siguiente paso</th></tr>
      ${l.map(x => `<tr><td><b>${h(x.alumno)}</b><br><small class="muted">${h(x.apoderado)}</small></td><td>${h(x.etapa)}</td><td>${tag(x.probabilidad + '% ' + x.nivel, claseNivel(x.nivel))}</td><td>${listaFactores(x.factores)}</td><td>${h(x.siguienteAccion)}</td></tr>`).join('')}</table></div>` : '<div class="empty">No hay prospectos abiertos</div>'}</div>`;
  };
  const pMetodo = async () => {
    const g = await get('/ia/gobernanza');
    const bloque = (t, o) => `<div class="card"><h3>${t}</h3><p class="muted">Maximo/rango: ${h(o.maximo || o.rango)} - Niveles: ${h(o.niveles)}</p>${listaFactores(o.factores)}</div>`;
    $('#cont').innerHTML = `<div class="card"><p>${h(g.enfoque)}</p><h3>Principios</h3>${listaFactores(g.principios)}<h3>Limitaciones</h3>${listaFactores(g.limitaciones)}</div>`
      + bloque('Riesgo academico', g.riesgoAcademico) + bloque('Morosidad prevista', g.morosidad) + bloque('Admision', g.admision);
  };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar(); });
  await pintar();
}

async function vAsistente(v) {
  $('#topr').innerHTML = '';
  v.innerHTML = `<div class="card"><div id="chat" style="min-height:240px;max-height:55vh;overflow:auto;display:flex;flex-direction:column;gap:8px"></div>
    <form id="fq" class="bar" style="margin-top:12px"><input id="q" placeholder="Escribe tu pregunta, por ejemplo: cuanto debo" maxlength="500" style="flex:1" autocomplete="off"><button class="btn pri">Preguntar</button></form></div>`;
  const chat = $('#chat');
  const burbuja = (txt, yo) => { const d = document.createElement('div'); d.style.cssText = `padding:9px 13px;border-radius:12px;max-width:85%;white-space:pre-wrap;${yo ? 'align-self:flex-end;background:var(--brand-l);color:var(--brand-ink)' : 'align-self:flex-start;background:var(--card2)'}`; d.textContent = txt; chat.appendChild(d); chat.scrollTop = chat.scrollHeight; return d; };
  const preguntar = async txt => {
    burbuja(txt, true);
    try { const r = await post('/ia/asistente', { pregunta: txt }); burbuja(r.respuesta, false); } catch (e) { burbuja('No pude responder: ' + e.message, false); }
  };
  burbuja('Hola, soy el asistente del colegio. Pregunta por deudas, notas, asistencia, horario o comunicados.', false);
  $('#fq').onsubmit = ev => { ev.preventDefault(); const q = $('#q').value.trim(); if (!q) return; $('#q').value = ''; preguntar(q); };
}
