/* Portal de apoderados y alumnos: notas, asistencia, deudas, pagos y horario de los alumnos vinculados. */
'use strict';
async function vPortal(v) {
  $('#topr').innerHTML = '';
  const hijos = await get('/portal/hijos');
  if (!hijos.length) { v.innerHTML = '<div class="card"><div class="empty">Tu usuario aun no esta vinculado a ningun alumno. Pide al colegio que te de acceso.</div></div>'; return; }
  let hid = hijos[0].alumnoId, tab = 'notas';
  const pestanas = [['notas', 'Notas'], ['asistencia', 'Asistencia'], ['deudas', 'Deudas'], ['pagos', 'Pagos'], ['horario', 'Horario']];
  v.innerHTML = `<div class="card"><div class="bar">${hijos.length > 1 ? `<select id="hijo">${hijos.map(x => `<option value="${x.alumnoId}">${h(x.alumno)}</option>`).join('')}</select>` : ''}<b id="quien"></b><span class="sp"></span></div>
    <div class="bar" style="margin-top:8px">${pestanas.map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}</div></div><div id="cont"></div>`;
  const hijo = () => hijos.find(x => x.alumnoId === hid);
  const rojo = n => Number(n) < 11 ? ' style="color:var(--bad);font-weight:700"' : '';
  const tNotas = async () => {
    const l = await get(`/portal/hijos/${hid}/notas`);
    if (!l.length) { $('#cont').innerHTML = '<div class="card"><div class="empty">Aun no hay notas registradas</div></div>'; return; }
    const anios = [...new Set(l.map(n => n.anio))];
    $('#cont').innerHTML = anios.map(an => {
      const f = l.filter(n => n.anio === an), pers = [...new Map(f.map(n => [n.orden, n.periodo])).entries()].sort((a, b) => a[0] - b[0]), cursos = [...new Set(f.map(n => n.curso))];
      return `<div class="card"><h3>Anio ${an}</h3><div class="tw"><table><tr><th>Curso</th>${pers.map(p => `<th class="r">${h(p[1])}</th>`).join('')}</tr>
        ${cursos.map(c => `<tr><td>${h(c)}</td>${pers.map(p => { const n = f.find(z => z.curso === c && z.orden === p[0]); return `<td class="r"${n ? rojo(n.nota) : ''}>${n ? Number(n.nota).toFixed(2) : '-'}</td>`; }).join('')}</tr>`).join('')}</table></div></div>`;
    }).join('');
  };
  const tAsistencia = async () => {
    const r = await get(`/portal/hijos/${hid}/asistencia`);
    const cls = k => k === 'FALTA' ? 'bad' : k === 'ASISTIO' ? 'ok' : k === 'TARDANZA' ? 'warn' : 'info';
    $('#cont').innerHTML = `<div class="card"><p class="muted">Del ${fdate(r.desde)} al ${fdate(r.hasta)}</p><div class="bar">${Object.entries(r.resumen).map(([k, n]) => `${tag(k, cls(k))} <b>${n}</b>`).join(' &nbsp; ')}</div>
      ${r.detalle.length ? `<div class="tw"><table><tr><th>Fecha</th><th>Estado</th><th>Observacion</th></tr>${r.detalle.map(d => `<tr><td>${fdate(d.fecha)}</td><td>${tag(d.estado, cls(d.estado))}</td><td>${h(d.observacion || '')}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin registros en el periodo</div>'}</div>`;
  };
  const tDeudas = async () => {
    const r = await get(`/portal/hijos/${hid}/deudas`);
    $('#cont').innerHTML = `<div class="card"><div class="note">Total pendiente: <b>${money(r.totalPendiente)}</b>${Number(r.totalVencido) > 0 ? ` - vencido: <b style="color:var(--bad)">${money(r.totalVencido)}</b>` : ''}. Los pagos se realizan en la caja del colegio.</div>
      ${r.cuotas.length ? `<div class="tw"><table><tr><th>Concepto</th><th>Vence</th><th class="r">Importe</th><th class="r">Pagado</th><th class="r">Saldo</th><th>Estado</th></tr>
      ${r.cuotas.map(c => `<tr><td>${h(c.descripcion)}</td><td>${fdate(c.fechaVencimiento)}</td><td class="r">${money(c.importe)}</td><td class="r">${money(c.pagado)}</td><td class="r"><b>${money(c.saldo)}</b></td><td>${c.vencida ? tag('VENCIDA', 'bad') : tag(c.estado, 'info')}</td></tr>`).join('')}</table></div>` : '<div class="empty">No tienes deudas pendientes</div>'}</div>`;
  };
  const tPagos = async () => {
    const l = await get(`/portal/hijos/${hid}/pagos`);
    $('#cont').innerHTML = `<div class="card">${l.length ? `<div class="tw"><table><tr><th>Recibo</th><th>Fecha</th><th>Medio</th><th class="r">Monto</th></tr>${l.map(p => `<tr><td>${h(p.numero)}</td><td>${fdate(p.fecha)}</td><td>${h(MEDIOS[p.medio] || p.medio)}</td><td class="r">${money(p.montoTotal)}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin pagos registrados</div>'}</div>`;
  };
  const tHorario = async () => {
    const l = await get(`/portal/hijos/${hid}/horario`);
    $('#cont').innerHTML = `<div class="card"><div class="tw">${l.length ? tablaHorario(l, false, false) : '<div class="empty">Aun no hay horario publicado</div>'}</div></div>`;
  };
  const pintar = async () => {
    const x = hijo();
    $('#quien').textContent = `${x.alumno}${x.grado ? ` - ${x.nivel} ${x.grado} "${x.seccion}" (${x.anio})` : ' - sin matricula vigente'}`;
    v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab));
    $('#cont').innerHTML = '<div class="spin">Cargando...</div>';
    try { await ({ notas: tNotas, asistencia: tAsistencia, deudas: tDeudas, pagos: tPagos, horario: tHorario })[tab](); } catch (e) { $('#cont').innerHTML = `<div class="err">${h(e.message)}</div>`; }
  };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar(); });
  if ($('#hijo')) $('#hijo').onchange = e => { hid = Number(e.target.value); pintar(); };
  await pintar();
}
