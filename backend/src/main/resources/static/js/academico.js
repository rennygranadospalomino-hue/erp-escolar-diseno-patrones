/* Pantallas de Asistencia y Notas. Usa utilidades globales de app.js (get, post, h, S, can, toast...) en tiempo de ejecucion. */
'use strict';
const docenteSolo = () => (S.user.roles || []).includes('DOCENTE') && !can('academico.manage');
const ESTADOS_ASIS = [['ASISTIO', 'Asistio', 'ok'], ['TARDANZA', 'Tardanza', 'warn'], ['FALTA', 'Falta', 'bad'], ['JUSTIFICADO', 'Justif.', 'info']];
const hoyISO = () => { const d = new Date(); return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); };

async function seccionesVisibles() {
  if (docenteSolo()) {
    const m = await get('/academico/asignaciones/mias'); const seen = {};
    return m.filter(x => !seen[x.seccionId] && (seen[x.seccionId] = 1)).map(x => ({ id: x.seccionId, label: `${x.nivel} - ${x.grado} ${x.seccion}` }));
  }
  const l = await get('/academico/secciones?anioId=' + S.anioId);
  return l.filter(x => x.activo).map(x => ({ id: x.id, label: `${x.nivel} - ${x.grado} ${x.nombre}` }));
}
const optsSec = (l, sel) => l.map(s => `<option value="${s.id}" ${s.id === sel ? 'selected' : ''}>${h(s.label)}</option>`).join('');

/* ---------------- Asistencia ---------------- */
async function vAsistencia(v) {
  if (!docenteSolo()) { $('#topr').innerHTML = anioSelect(); bindAnio(); }
  const secs = S.anioId || docenteSolo() ? await seccionesVisibles() : [];
  if (!secs.length) { v.innerHTML = '<div class="card empty">No hay secciones disponibles para registrar asistencia.</div>'; return; }
  let secId = secs[0].id, fecha = hoyISO(), filas = [], sucio = false;
  const puedeGuardar = can('asistencia.manage');
  v.innerHTML = `<div class="card"><div class="bar"><label>Seccion<select id="sec">${optsSec(secs, secId)}</select></label>
    <label>Fecha<input type="date" id="fec" value="${fecha}" max="${hoyISO()}"></label><span class="sp"></span>
    ${puedeGuardar ? '<button class="btn" id="todos">Marcar todos: asistio</button><button class="btn pri" id="guardar">Guardar asistencia</button>' : ''}
    <button class="btn" id="resumen">Resumen del mes</button></div></div>
    <div class="grid g4" id="kp"></div><div class="card"><div id="lst" class="tw"></div></div>`;
  const pintarKpi = () => {
    const c = { ASISTIO: 0, TARDANZA: 0, FALTA: 0, JUSTIFICADO: 0, sin: 0 }; filas.forEach(f => { c[f.estado || 'sin']++; });
    const k = (l, n, cl) => `<div class="card kpi ${cl}"><div><div class="l">${l}</div><div class="n">${n}</div></div></div>`;
    $('#kp').innerHTML = k('Asistieron', c.ASISTIO, 'ok') + k('Tardanzas', c.TARDANZA, 'warn') + k('Faltas', c.FALTA, 'bad') + k('Justificados', c.JUSTIFICADO, '') + (c.sin ? k('Sin registrar', c.sin, '') : '');
  };
  const pintar = () => {
    $('#lst').innerHTML = filas.length ? `<table><tr><th>#</th><th>Alumno</th><th>Asistencia</th><th>Observacion</th></tr>${filas.map((f, i) => `<tr><td class="muted">${i + 1}</td><td><b>${h(f.alumno)}</b><br><small class="muted">${h(f.codigo)}</small></td>
      <td><div class="segb">${ESTADOS_ASIS.map(e => `<button type="button" data-i="${i}" data-e="${e[0]}" class="${f.estado === e[0] ? 'on ' + e[0] : ''}" ${puedeGuardar ? '' : 'disabled'}>${e[1]}</button>`).join('')}</div></td>
      <td><input data-o="${i}" value="${h(f.observacion || '')}" maxlength="200" placeholder="Opcional" style="width:100%" ${puedeGuardar ? '' : 'disabled'}></td></tr>`).join('')}</table>` : '<div class="empty">No hay alumnos matriculados en esta seccion</div>';
    $('#lst').querySelectorAll('[data-e]').forEach(b => b.onclick = () => { filas[b.dataset.i].estado = b.dataset.e; sucio = true; pintar(); });
    $('#lst').querySelectorAll('[data-o]').forEach(i => i.oninput = () => { filas[i.dataset.o].observacion = i.value; sucio = true; });
    pintarKpi();
  };
  const cargar = async () => { filas = await get(`/asistencia?seccionId=${secId}&fecha=${fecha}`); sucio = false; pintar(); };
  $('#sec').onchange = e => { secId = Number(e.target.value); cargar().catch(fail); };
  $('#fec').onchange = e => { if (e.target.value) { fecha = e.target.value; cargar().catch(fail); } };
  if ($('#todos')) $('#todos').onclick = () => { filas.forEach(f => { f.estado = 'ASISTIO'; }); sucio = true; pintar(); };
  if ($('#guardar')) $('#guardar').onclick = async () => {
    const regs = filas.filter(f => f.estado).map(f => ({ matriculaId: f.matriculaId, estado: f.estado, observacion: f.observacion || null }));
    if (!regs.length) { toast('Marque la asistencia de al menos un alumno', 'bad'); return; }
    try { await api('PUT', '/asistencia', { seccionId: secId, fecha, registros: regs }); sucio = false; toast('Asistencia guardada (' + regs.length + ' alumnos)', 'ok'); cargar(); } catch (e) { fail(e); }
  };
  $('#resumen').onclick = async () => {
    const d = new Date(fecha + 'T00:00:00'), desde = fecha.slice(0, 8) + '01', hasta = fecha;
    try {
      const r = await get(`/asistencia/resumen?seccionId=${secId}&desde=${desde}&hasta=${hasta}`);
      modal('Resumen de asistencia', `<p class="muted">Del ${fdate(desde)} al ${fdate(hasta)}</p>${r.length ? `<div class="tw"><table><tr><th>Alumno</th><th class="r">Asistio</th><th class="r">Tardanzas</th><th class="r">Faltas</th><th class="r">Justif.</th><th class="r">% asistencia</th></tr>
        ${r.map(x => { const t = x.asistio + x.faltas + x.tardanzas + x.justificadas, p = t ? Math.round(100 * (x.asistio + x.tardanzas) / t) : 0; return `<tr><td><b>${h(x.alumno)}</b></td><td class="r">${x.asistio}</td><td class="r">${x.tardanzas}</td><td class="r">${x.faltas}</td><td class="r">${x.justificadas}</td><td class="r">${tag(p + '%', p >= 90 ? 'ok' : p >= 75 ? 'warn' : 'bad')}</td></tr>`; }).join('')}</table></div>` : '<div class="empty">Sin registros en el periodo</div>'}`, { wide: true });
    } catch (e) { fail(e); }
  };
  window.onbeforeunload = null;
  await cargar();
}

/* ---------------- Notas ---------------- */
async function vNotas(v) {
  if (!docenteSolo()) { $('#topr').innerHTML = anioSelect(); bindAnio(); }
  const secs = S.anioId || docenteSolo() ? await seccionesVisibles() : [];
  const periodos = S.anioId ? await get('/academico/periodos?anioId=' + S.anioId).catch(() => []) : [];
  if (!secs.length) { v.innerHTML = '<div class="card empty">No hay secciones disponibles.</div>'; return; }
  if (!periodos.length) { v.innerHTML = '<div class="card empty">Aun no hay periodos (bimestres) para este anio. Ejecute <b>completar_demo_academico.ps1</b> o cree los periodos desde la API.</div>'; return; }
  let secId = secs[0].id, asigs = [], asigId = null, perId = (periodos.find(p => p.estado === 'ABIERTO') || periodos[0]).id, filas = [];
  const puede = can('notas.manage');
  v.innerHTML = `<div class="card"><div class="bar"><label>Seccion<select id="sec">${optsSec(secs, secId)}</select></label><label>Curso<select id="asi"></select></label>
    <label>Periodo<select id="per">${periodos.map(p => `<option value="${p.id}" ${p.id === perId ? 'selected' : ''}>${h(p.nombre)}${p.estado === 'CERRADO' ? ' (cerrado)' : ''}</option>`).join('')}</select></label><span class="sp"></span>
    ${puede ? '<button class="btn pri" id="guardar">Guardar notas</button>' : ''}</div></div>
    <div class="grid g4" id="kp"></div><div class="card"><div id="lst" class="tw"></div></div>`;
  const notaCls = n => n === '' || n == null ? '' : Number(n) < 11 ? 'low' : '';
  const resumen = () => {
    const ns = filas.map(f => f.nota).filter(n => n !== '' && n != null).map(Number), ap = ns.filter(n => n >= 11).length;
    const k = (l, n, c) => `<div class="card kpi ${c}"><div><div class="l">${l}</div><div class="n">${n}</div></div></div>`;
    $('#kp').innerHTML = k('Promedio del curso', ns.length ? (ns.reduce((a, b) => a + b, 0) / ns.length).toFixed(1) : '-', '') + k('Aprobados', ap, 'ok') + k('Desaprobados', ns.length - ap, ns.length - ap ? 'bad' : 'ok') + k('Sin nota', filas.length - ns.length, '');
  };
  const periodoAbierto = () => (periodos.find(p => p.id === perId) || {}).estado === 'ABIERTO';
  const pintar = () => {
    const edit = puede && periodoAbierto();
    $('#lst').innerHTML = filas.length ? `<table><tr><th>#</th><th>Alumno</th><th class="r">Nota (0-20)</th><th>Condicion</th><th></th></tr>${filas.map((f, i) => `<tr><td class="muted">${i + 1}</td><td><b>${h(f.alumno)}</b><br><small class="muted">${h(f.codigo)}</small></td>
      <td class="r"><input class="nota ${notaCls(f.nota)}" type="number" min="0" max="20" step="0.1" data-i="${i}" value="${f.nota ?? ''}" ${edit ? '' : 'disabled'}></td>
      <td data-c="${i}">${condicion(f.nota)}</td><td class="r"><button class="btn sm" data-l="${f.matriculaId}">Libreta</button></td></tr>`).join('')}</table>${edit ? '' : '<p class="muted" style="margin:10px 4px 0">' + (periodoAbierto() ? 'No tiene permiso para registrar notas.' : 'El periodo esta cerrado: solo lectura.') + '</p>'}` : '<div class="empty">No hay alumnos en esta seccion</div>';
    $('#lst').querySelectorAll('.nota').forEach(i => i.oninput = () => {
      const val = i.value === '' ? null : Number(i.value); filas[i.dataset.i].nota = val;
      i.classList.toggle('low', val != null && val < 11); $(`[data-c="${i.dataset.i}"]`).innerHTML = condicion(val); resumen();
    });
    $('#lst').querySelectorAll('[data-l]').forEach(b => b.onclick = () => libreta(Number(b.dataset.l)));
    resumen();
  };
  const condicion = n => n === '' || n == null ? '<span class="muted">-</span>' : Number(n) >= 11 ? tag('Aprobado', 'ok') : tag('Desaprobado', 'bad');
  const cargar = async () => {
    if (!asigId) { filas = []; pintar(); return; }
    filas = await get(`/notas?asignacionId=${asigId}&periodoId=${perId}`); pintar();
  };
  const cargarAsigs = async () => {
    const todas = docenteSolo() ? await get('/academico/asignaciones/mias') : await get('/academico/asignaciones?seccionId=' + secId);
    asigs = todas.filter(a => a.seccionId === secId);
    asigId = asigs.length ? asigs[0].id : null;
    $('#asi').innerHTML = asigs.map(a => `<option value="${a.id}">${h(a.curso)}${a.docente ? ' - ' + h(a.docente) : ''}</option>`).join('') || '<option value="">Sin cursos asignados</option>';
    await cargar();
  };
  $('#sec').onchange = e => { secId = Number(e.target.value); cargarAsigs().catch(fail); };
  $('#asi').onchange = e => { asigId = Number(e.target.value) || null; cargar().catch(fail); };
  $('#per').onchange = e => { perId = Number(e.target.value); cargar().catch(fail); };
  if ($('#guardar')) $('#guardar').onclick = async () => {
    if (!periodoAbierto()) { toast('El periodo esta cerrado', 'bad'); return; }
    const regs = filas.filter(f => f.nota !== '' && f.nota != null).map(f => ({ matriculaId: f.matriculaId, nota: Number(f.nota) }));
    if (!regs.length) { toast('Ingrese al menos una nota', 'bad'); return; }
    try { await api('PUT', '/notas', { asignacionId: asigId, periodoId: perId, registros: regs }); toast('Notas guardadas (' + regs.length + ')', 'ok'); cargar(); } catch (e) { fail(e); }
  };
  await cargarAsigs();
}

async function libreta(matriculaId) {
  try {
    const d = await get('/notas/libreta/' + matriculaId);
    const pers = d.cursos.length ? d.cursos[0].notas.map(n => ({ id: n.periodoId, nombre: n.periodo })) : [];
    const cl = n => n == null ? '<span class="muted">-</span>' : `<b style="color:${Number(n) < 11 ? 'var(--bad)' : 'inherit'}">${Number(n).toFixed(1)}</b>`;
    modal('Libreta de notas', `<div><b style="font-size:17px">${h(d.alumno)}</b><div class="muted">${h(d.codigo)} &middot; ${h(d.nivel)} - ${h(d.grado)} ${h(d.seccion)} &middot; ${d.anio}</div></div>
      ${d.cursos.length ? `<div class="tw"><table><tr><th>Curso</th>${pers.map(p => `<th class="r">${h(p.nombre)}</th>`).join('')}<th class="r">Promedio</th></tr>
      ${d.cursos.map(c => `<tr><td><b>${h(c.curso)}</b></td>${c.notas.map(n => `<td class="r">${cl(n.nota)}</td>`).join('')}<td class="r">${cl(c.promedio)}</td></tr>`).join('')}
      <tr><td><b>Promedio general</b></td>${pers.map(() => '<td></td>').join('')}<td class="r" style="font-size:16px">${cl(d.promedioGeneral)}</td></tr></table></div>` : '<div class="empty">Esta seccion aun no tiene cursos asignados</div>'}
      <div class="bar"><span class="sp"></span><button class="btn" id="pdf">Descargar PDF</button><button class="btn" onclick="window.print()">Imprimir</button></div>`, { wide: true, onMount: b => { b.querySelector('#pdf').onclick = () => descargar('/notas/libreta/' + matriculaId + '/pdf').catch(fail); } });
  } catch (e) { fail(e); }
}


/* ---------------- Horarios ---------------- */
const DIAS = ['', 'Lunes', 'Martes', 'Miercoles', 'Jueves', 'Viernes', 'Sabado', 'Domingo'];
const hhmm = t => String(t || '').slice(0, 5);
function tablaHorario(l, conSeccion, borrable) {
  if (!l.length) return '<div class="empty">Sin clases programadas</div>';
  const porDia = {}; l.forEach(x => (porDia[x.diaSemana] = porDia[x.diaSemana] || []).push(x));
  return '<table><tr><th>Dia</th><th>Clases</th></tr>' + Object.keys(porDia).sort().map(d => `<tr><td><b>${DIAS[d]}</b></td><td>${porDia[d].map(x =>
    `<div style="margin:2px 0">${tag(hhmm(x.horaInicio) + ' - ' + hhmm(x.horaFin), 'info')} <b>${h(x.curso)}</b>${conSeccion ? ' <span class="muted">' + h(x.nivel + ' ' + x.grado + ' ' + x.seccion) + '</span>' : ''}${x.aula ? ' <span class="muted">Aula ' + h(x.aula) + '</span>' : ''}${x.docente ? ' <span class="muted">&middot; ' + h(x.docente) + '</span>' : ''}${borrable ? ` <button class="btn sm" data-del="${x.id}">Quitar</button>` : ''}</div>`).join('')}</td></tr>`).join('') + '</table>';
}
async function vHorarios(v) {
  if (docenteSolo()) {
    const l = await get('/academico/horarios/mios');
    v.innerHTML = `<div class="card"><div class="tw">${tablaHorario(l, true, false)}</div></div>`; return;
  }
  $('#topr').innerHTML = anioSelect(); bindAnio();
  const secs = S.anioId ? await seccionesVisibles() : [];
  if (!secs.length) { v.innerHTML = '<div class="card empty">No hay secciones disponibles.</div>'; return; }
  const puede = can('academico.manage'); let secId = secs[0].id, asigs = [];
  v.innerHTML = `<div class="card"><div class="bar"><label>Seccion<select id="sec">${optsSec(secs, secId)}</select></label></div>
    ${puede ? `<div class="bar" id="nuevo" style="margin-top:10px"><label>Curso<select id="asi"></select></label>
      <label>Dia<select id="dia">${[1, 2, 3, 4, 5, 6].map(d => `<option value="${d}">${DIAS[d]}</option>`).join('')}</select></label>
      <label>Inicio<input id="ini" type="time" value="08:00"></label><label>Fin<input id="fin" type="time" value="08:45"></label>
      <label>Aula<input id="aula" maxlength="40" style="width:90px"></label><button class="btn pri" id="add">Agregar</button></div>` : ''}
    <div id="lst" class="tw" style="margin-top:12px"></div></div>`;
  const cargar = async () => {
    const [l, a] = await Promise.all([get('/academico/horarios?seccionId=' + secId), puede ? get('/academico/asignaciones?seccionId=' + secId) : Promise.resolve([])]);
    asigs = a;
    if (puede) $('#asi').innerHTML = a.length ? a.map(x => `<option value="${x.id}">${h(x.curso)}</option>`).join('') : '<option value="">(sin cursos asignados)</option>';
    $('#lst').innerHTML = tablaHorario(l, false, puede);
    $('#lst').querySelectorAll('[data-del]').forEach(b => b.onclick = async () => {
      try { await api('DELETE', '/academico/horarios/' + b.dataset.del); await cargar(); } catch (e) { fail(e); }
    });
  };
  $('#sec').onchange = e => { secId = Number(e.target.value); cargar().catch(fail); };
  if (puede) $('#add').onclick = async () => {
    if (!$('#asi').value) return toast('Asigne primero cursos a la seccion', 'bad');
    try {
      await post('/academico/horarios', { asignacionId: Number($('#asi').value), diaSemana: Number($('#dia').value), horaInicio: $('#ini').value, horaFin: $('#fin').value, aula: $('#aula').value });
      toast('Horario agregado'); await cargar();
    } catch (e) { fail(e); }
  };
  await cargar();
}
