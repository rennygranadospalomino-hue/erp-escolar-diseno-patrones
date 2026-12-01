/* Reportes (exportar a Excel/PDF, programar) y tablero de direccion / docente. Usa utilidades globales de app.js. */
'use strict';
const FRECUENCIAS = { DIARIA: 'Diaria', SEMANAL: 'Semanal', MENSUAL: 'Mensual' };
const DIAS_SEM = ['Lunes', 'Martes', 'Miercoles', 'Jueves', 'Viernes', 'Sabado', 'Domingo'];

async function vReportes(v) {
  const maneja = can('reportes.manage');
  let tab = 'reportes';
  $('#topr').innerHTML = '';
  const cat = await get('/reportes/catalogo');
  v.innerHTML = `<div class="card"><div class="bar"><button class="btn sm" data-t="reportes">Reportes</button>${maneja ? ' <button class="btn sm" data-t="prog">Programados</button> <button class="btn sm" data-t="hist">Historial</button>' : ''}</div></div><div id="cont"></div>`;
  const pintar = async () => { v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab)); await ({ reportes: pRep, prog: pProg, hist: pHist })[tab](); };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar(); });
  const nombreRep = id => (cat.find(c => c.id === id) || {}).nombre || id;

  const pRep = async () => {
    const hoy = hoyIso(), mes = hoy.slice(0, 8) + '01';
    $('#cont').innerHTML = cat.length ? cat.map(r => `<div class="card" data-r="${r.id}" style="margin-bottom:14px"><div class="hd"><div><h2>${h(r.nombre)}</h2><p>${h(r.descripcion)}</p></div></div>
      <div class="bar" style="flex-wrap:wrap;gap:10px">
      ${r.parametros.includes('anioId') ? `<label>Anio<select name="anioId">${S.anios.map(a => `<option value="${a.id}" ${a.id === S.anioId ? 'selected' : ''}>${h(a.nombre)}</option>`).join('')}</select></label>` : ''}
      ${r.parametros.includes('desde') ? `<label>Desde<input type="date" name="desde" value="${mes}"></label><label>Hasta<input type="date" name="hasta" value="${hoy}"></label>` : ''}
      <span class="sp"></span><button class="btn sm" data-f="JSON">Ver</button><button class="btn sm" data-f="XLSX">Excel</button><button class="btn sm" data-f="PDF">PDF</button></div></div>`).join('')
      : '<div class="empty">Tu perfil o tu plan no incluyen reportes</div>';
    $('#cont').querySelectorAll('[data-r]').forEach(card => card.querySelectorAll('[data-f]').forEach(b => b.onclick = async () => {
      const id = card.dataset.r, f = b.dataset.f, q = new URLSearchParams({ formato: f });
      card.querySelectorAll('select[name],input[name]').forEach(x => { if (x.value) q.set(x.name, x.value); });
      try {
        if (f === 'JSON') {
          const t = await get(`/reportes/${id}?${q}`);
          const num = (x, i) => (t.columnasMonto || []).includes(i) && x != null ? money(x) : (x == null ? '' : (typeof x === 'string' && /^\d{4}-\d{2}-\d{2}/.test(x) ? fdate(x) : x));
          modal(t.titulo, `<p class="muted">${h(t.subtitulo || '')}</p><div class="tw"><table><tr>${t.columnas.map(c => `<th>${h(c)}</th>`).join('')}</tr>
            ${t.filas.slice(0, 500).map(r => `<tr>${r.map((x, i) => `<td ${(t.columnasMonto || []).includes(i) ? 'class="r"' : ''}>${h(num(x, i))}</td>`).join('')}</tr>`).join('') || `<tr><td colspan="${t.columnas.length}"><div class="empty">Sin datos para estos filtros</div></td></tr>`}</table></div>
            ${t.filas.length > 500 ? '<p class="muted">Se muestran las primeras 500 filas; descarga el Excel para ver todo.</p>' : ''}`, { wide: true });
        } else await descargar(`/reportes/${id}?${q}`, `${id}.${f === 'PDF' ? 'pdf' : 'xlsx'}`);
      } catch (e) { fail(e); }
    }));
  };

  const pProg = async () => {
    const l = await get('/reportes/programados');
    $('#cont').innerHTML = `<div class="card"><div class="hd"><div><h2>Reportes programados</h2><p>Se generan solos de madrugada y quedan en el historial para descargar</p></div><button class="btn pri" id="np">Programar reporte</button></div>
      ${l.length ? `<div class="tw"><table><tr><th>Reporte</th><th>Formato</th><th>Frecuencia</th><th>Ultima vez</th><th>Estado</th><th></th></tr>${l.map(p => `<tr><td>${h(nombreRep(p.reporte))}</td><td>${h(p.formato)}</td>
      <td>${h(FRECUENCIAS[p.frecuencia])}${p.frecuencia === 'SEMANAL' ? ' (' + DIAS_SEM[p.dia - 1] + ')' : p.frecuencia === 'MENSUAL' ? ' (dia ' + p.dia + ')' : ''}<br><small class="muted">rango: ${p.diasAtras} dias</small></td><td>${p.ultimaEjecucion ? fdate(p.ultimaEjecucion) : 'nunca'}</td><td>${tag(p.activo ? 'ACTIVO' : 'PAUSADO', p.activo ? 'ok' : '')}</td>
      <td class="r"><button class="btn sm" data-x="${p.id}">Ejecutar ahora</button> <button class="btn sm" data-a="${p.id}" data-v="${!p.activo}">${p.activo ? 'Pausar' : 'Activar'}</button></td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay reportes programados</div>'}</div>`;
    $('#cont').querySelectorAll('[data-x]').forEach(b => b.onclick = async () => { try { await post(`/reportes/programados/${b.dataset.x}/ejecutar`); toast('Reporte generado: mira el historial', 'ok'); pintar(); } catch (e) { fail(e); } });
    $('#cont').querySelectorAll('[data-a]').forEach(b => b.onclick = async () => { try { await api('PATCH', `/reportes/programados/${b.dataset.a}/activo?valor=${b.dataset.v}`); pintar(); } catch (e) { fail(e); } });
    $('#np').onclick = () => modal('Programar reporte', formBase(`<label>Reporte<select name="reporte">${cat.map(c => `<option value="${c.id}">${h(c.nombre)}</option>`).join('')}</select></label>
      <label>Formato<select name="formato"><option>XLSX</option><option>PDF</option></select></label>
      <label>Frecuencia<select name="frecuencia"><option value="DIARIA">Diaria</option><option value="SEMANAL">Semanal</option><option value="MENSUAL">Mensual</option></select></label>
      <label>Dia (semanal: dia de la semana; mensual: dia del mes 1-28)<input name="dia" type="number" min="1" max="28" value="1"></label>
      <label>Rango en dias hacia atras (reportes con fechas)<input name="diasAtras" type="number" min="1" max="366" value="30"></label>`, 'Programar'), {
      onMount: (m, close) => { m.querySelector('#ff').onsubmit = async ev => { ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.dia = Number(o.dia); o.diasAtras = Number(o.diasAtras);
        try { await post('/reportes/programados', o); close(); toast('Reporte programado', 'ok'); pintar(); } catch (e) { showErr(m, e); } }; } });
  };

  const pHist = async () => {
    const l = await get('/reportes/ejecuciones');
    $('#cont').innerHTML = `<div class="card"><div class="hd"><div><h2>Historial</h2><p>Ultimos archivos generados por los reportes programados</p></div></div>${l.length ? `<div class="tw"><table><tr><th>Generado</th><th>Reporte</th><th>Filas</th><th></th></tr>
      ${l.map(x => `<tr><td>${fdate(x.generadoEn)} ${String(x.generadoEn).slice(11, 16)}</td><td>${h(nombreRep(x.reporte))}</td><td>${x.filas}</td><td class="r"><button class="btn sm" data-d="${x.id}" data-n="${h(x.nombre)}">Descargar ${h(x.formato)}</button></td></tr>`).join('')}</table></div>` : '<div class="empty">Todavia no se genero ningun archivo</div>'}</div>`;
    $('#cont').querySelectorAll('[data-d]').forEach(b => b.onclick = () => descargar(`/reportes/ejecuciones/${b.dataset.d}/archivo`, b.dataset.n).catch(fail));
  };
  await pintar();
}

/* ---- tablero: direccion (reportes.read) o docente ---- */
async function vTablero(v) {
  $('#topr').innerHTML = '';
  if (can('reportes.read')) return tableroDireccion(v);
  return tableroDocente(v);
}

async function tableroDireccion(v) {
  const d = await get('/dashboard/direccion');
  const k = [];
  if (d.matricula) k.push(kpi2('blue', 'users', 'Matriculados', d.matricula.matriculados, d.matricula.ocupacionPct + '%', 'de ocupacion (capacidad ' + d.matricula.capacidad + ')'));
  if (d.finanzas) {
    const f = d.finanzas, ant = Number(f.recaudoMesAnterior), act = Number(f.recaudoMes), var_ = ant ? Math.round(100 * (act - ant) / ant) : null;
    k.push(kpi2('green', 'coins', 'Recaudado este mes', money(act), var_ == null ? '' : (var_ >= 0 ? '+' : '') + var_ + '%', 'frente al mes anterior'));
    k.push(kpi2('red', 'alert', 'Deuda vencida', money(f.deudaVencida), String(f.alumnosMorosos), f.alumnosMorosos === 1 ? 'alumno moroso' : 'alumnos morosos'));
  }
  if (d.alertasIa) k.push(kpi2('amber', 'trend', 'Alertas de IA', d.alertasIa.pendientes, String(d.alertasIa.altas), 'de nivel alto por revisar'));
  else if (d.admision) k.push(kpi2('amber', 'funnel', 'Admision', d.admision.prospectosAbiertos, '', 'prospectos abiertos'));
  let html = `<div class="kpis">${k.join('') || '<div class="empty">No hay indicadores disponibles para tu perfil</div>'}</div>`;
  if (d.finanzas && d.finanzas.recaudoPorMes.length) {
    const filas = d.finanzas.recaudoPorMes.map(x => { const [y, m] = String(x.mes).split('-'); return { label: MESES[Number(m) - 1], full: MESES_L[Number(m) - 1] + ' ' + y, v: [Number(x.monto)] }; });
    html += `<div class="card" style="margin-top:16px"><div class="hd"><div><h2>Recaudacion de los ultimos meses</h2><p>Pagos registrados, sin los anulados</p></div></div>${chartStacked(filas, [{ name: 'Recaudado', color: 'var(--s1)' }])}</div>`;
  }
  if (d.asistencia7d) {
    html += `<div class="card" style="margin-top:16px"><div class="hd"><div><h2>Asistencia de los ultimos 7 dias</h2><p>Porcentaje de alumnos presentes (incluye tardanzas)</p></div></div>
      ${chartHBars(d.asistencia7d.map(x => ({ label: fdate(x.fecha), sub: x.registros + ' registros', value: Number(x.porcentaje), max: 100, text: x.porcentaje + '%', color: Number(x.porcentaje) < 85 ? 'var(--bad)' : 'var(--s1)' })))}</div>`;
  }
  html += `<p class="muted" style="margin-top:12px">Para el detalle y la exportacion a Excel o PDF usa <a href="#/reportes"><b>Reportes</b></a>.</p>`;
  v.innerHTML = html;
}

async function tableroDocente(v) {
  const d = await get('/dashboard/docente');
  const k = [kpi2('blue', 'book', 'Mis cursos', d.cursos.length, '', 'del anio activo'),
    kpi2('amber', 'cal', 'Asistencia de hoy', d.seccionesSinAsistenciaHoy, '', d.seccionesSinAsistenciaHoy === 1 ? 'seccion sin registrar' : 'secciones sin registrar')];
  if (d.periodoAbierto) k.push(kpi2('red', 'clip', 'Notas pendientes', d.cursosConNotasPendientes, '', 'cursos incompletos en el periodo abierto'));
  v.innerHTML = `<div class="kpis">${k.join('')}</div><div class="card" style="margin-top:16px"><div class="hd"><div><h2>Mis cursos</h2></div></div>
    ${d.cursos.length ? `<div class="tw"><table><tr><th>Seccion</th><th>Curso</th><th>Alumnos</th><th>Asistencia hoy</th><th>Notas del periodo</th></tr>${d.cursos.map(c => `<tr><td>${h(c.seccion)}</td><td>${h(c.curso)}</td><td>${c.alumnos}</td>
      <td>${c.asistenciaHoy ? tag('Registrada', 'ok') : tag('Pendiente', 'warn')}</td><td>${d.periodoAbierto ? `${c.notasRegistradas} de ${c.alumnos}` : '-'}</td></tr>`).join('')}</table></div>` : '<div class="empty">No tienes cursos asignados en el anio activo</div>'}</div>`;
}
