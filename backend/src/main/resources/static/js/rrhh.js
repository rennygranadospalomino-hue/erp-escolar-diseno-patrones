/* Pantalla de Personal (RR. HH.): empleados, asistencia, ausencias y planilla. */
'use strict';
const TIPOS_PERSONAL = ['DOCENTE', 'ADMINISTRATIVO', 'APOYO'];
const ESTADOS_ASIST_PERSONAL = ['ASISTIO', 'TARDANZA', 'FALTA', 'PERMISO', 'VACACIONES'];
async function vPersonal(v) {
  const puede = can('rrhh.manage');
  let tab = 'empleados', fecha = hoyIso();
  $('#topr').innerHTML = '';
  v.innerHTML = `<div class="card"><div class="bar">${[['empleados', 'Empleados'], ['asistencia', 'Asistencia'], ['ausencias', 'Ausencias'], ['planilla', 'Planilla']].map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}<span class="sp"></span><span id="acc"></span></div></div><div id="cont"></div>`;
  const pintar = async () => {
    v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab));
    await ({ empleados: pEmpleados, asistencia: pAsistencia, ausencias: pAusencias, planilla: pPlanilla })[tab]();
  };
  const pEmpleados = async () => {
    const l = await get('/rrhh/empleados');
    $('#acc').innerHTML = puede ? '<button class="btn pri" id="ne">+ Empleado</button>' : '';
    $('#cont').innerHTML = `<div class="card">${l.length ? `<div class="tw"><table><tr><th>Documento</th><th>Empleado</th><th>Cargo</th><th>Tipo</th><th>Ingreso</th><th class="r">Remuneracion</th><th>Estado</th><th></th></tr>
      ${l.map(x => `<tr><td>${h(x.tipoDoc)} ${h(x.nroDoc)}</td><td><b>${h(x.apellidoPaterno)} ${h(x.apellidoMaterno || '')}</b>, ${h(x.nombres)}</td><td>${h(x.cargo || '-')}</td><td>${h(x.tipoPersonal)}</td><td>${fdate(x.fechaIngreso)}</td>
      <td class="r">${x.remuneracion ? money(x.remuneracion) : '<span class="muted">sin contrato</span>'}</td><td>${estTag(x.estado === 'ACTIVO' ? 'ACTIVO' : 'INACTIVO')}</td>
      <td class="r">${puede && x.estado === 'ACTIVO' ? `<button class="btn sm" data-c="${x.id}">Contrato</button> <button class="btn sm" data-x="${x.id}">Cesar</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay empleados</div>'}</div>`;
    $('#cont').querySelectorAll('[data-c]').forEach(b => b.onclick = () => modal('Nuevo contrato', formBase(
      `<label>Tipo<select name="tipo"><option>INDEFINIDO</option><option>PLAZO_FIJO</option><option>PART_TIME</option><option>LOCACION</option></select></label><label>Remuneracion mensual<input name="remuneracion" type="number" step="0.01" min="0.01" required></label>
       <label>Inicio<input name="fechaInicio" type="date" value="${hoyIso()}" required></label><label>Fin (opcional)<input name="fechaFin" type="date"></label>`, 'Guardar') + '<p class="muted">El contrato vigente anterior se finaliza el dia previo al inicio.</p>', { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.remuneracion = Number(o.remuneracion); if (!o.fechaFin) delete o.fechaFin;
      try { await post(`/rrhh/empleados/${b.dataset.c}/contratos`, o); close(); toast('Contrato registrado', 'ok'); pintar(); } catch (e) { showErr(m, e); } } }));
    $('#cont').querySelectorAll('[data-x]').forEach(b => b.onclick = async () => {
      const f = prompt('Fecha de cese (AAAA-MM-DD):', hoyIso()); if (!f) return;
      try { await api('PATCH', `/rrhh/empleados/${b.dataset.x}/cesar`, { fecha: f }); toast('Empleado cesado', 'ok'); pintar(); } catch (e) { fail(e); }
    });
    if ($('#ne')) $('#ne').onclick = async () => {
      const cargos = await get('/rrhh/cargos');
      modal('Nuevo empleado', formBase(
        `<label>DNI<input name="nroDoc" required maxlength="8" pattern="\\d{8}"></label><label>Nombres<input name="nombres" required></label><label>Apellido paterno<input name="apellidoPaterno" required></label><label>Apellido materno<input name="apellidoMaterno"></label>
         <label>Tipo de personal<select name="tipoPersonal">${TIPOS_PERSONAL.map(t => `<option>${t}</option>`).join('')}</select></label>
         <label>Cargo<select name="cargoId"><option value="">(sin cargo)</option>${cargos.map(c => `<option value="${c.id}">${h(c.nombre)}</option>`).join('')}</select></label>
         <label>Fecha de ingreso<input name="fechaIngreso" type="date" value="${hoyIso()}" max="${hoyIso()}" required></label><label>Sistema de pension<select name="sistemaPension"><option>ONP</option><option>AFP</option><option>NINGUNO</option></select></label>
         <label>Tasa de pension % (opcional)<input name="tasaPension" type="number" step="0.01" min="0" max="30"></label><label class="full"><span><input type="checkbox" name="asignacionFamiliar"> Percibe asignacion familiar</span></label>
         <label class="full">Nuevo cargo (opcional)<input name="nuevoCargo" placeholder="Se crea si no existe"></label>`, 'Guardar'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
        ev.preventDefault(); const f = ev.target, o = Object.fromEntries(new FormData(f));
        o.asignacionFamiliar = f.asignacionFamiliar.checked; o.cargoId = o.cargoId ? Number(o.cargoId) : null; o.tasaPension = o.tasaPension ? Number(o.tasaPension) : null;
        try { if (o.nuevoCargo && o.nuevoCargo.trim()) o.cargoId = (await post('/rrhh/cargos', { nombre: o.nuevoCargo.trim() })).id; delete o.nuevoCargo;
          await post('/rrhh/empleados', o); close(); toast('Empleado registrado. Agregue su contrato para incluirlo en planilla.', 'ok'); pintar(); } catch (e) { showErr(m, e); } } });
    };
  };
  const pAsistencia = async () => {
    $('#acc').innerHTML = `<label>Fecha<input type="date" id="fa" value="${fecha}" max="${hoyIso()}"></label>${puede ? ' <button class="btn pri" id="sa">Guardar</button>' : ''}`;
    const cargar = async () => {
      const l = await get('/rrhh/asistencia?fecha=' + fecha);
      $('#cont').innerHTML = `<div class="card">${l.length ? `<div class="tw"><table><tr><th>Empleado</th><th>Estado</th><th>Entrada</th><th>Salida</th></tr>${l.map((x, i) => `<tr><td><b>${h(x.empleado)}</b></td>
        <td><select data-i="${i}" data-k="estado" ${puede ? '' : 'disabled'}><option value="">-</option>${ESTADOS_ASIST_PERSONAL.map(s => `<option ${x.estado === s ? 'selected' : ''}>${s}</option>`).join('')}</select></td>
        <td><input type="time" data-i="${i}" data-k="horaEntrada" value="${(x.horaEntrada || '').slice(0, 5)}" ${puede ? '' : 'disabled'}></td><td><input type="time" data-i="${i}" data-k="horaSalida" value="${(x.horaSalida || '').slice(0, 5)}" ${puede ? '' : 'disabled'}></td></tr>`).join('')}</table></div>` : '<div class="empty">No hay empleados activos para esa fecha</div>'}</div>`;
      $('#cont').querySelectorAll('[data-k]').forEach(i => i.onchange = () => { l[i.dataset.i][i.dataset.k] = i.value || null; });
      if ($('#sa')) $('#sa').onclick = async () => {
        const reg = l.filter(x => x.estado).map(x => ({ empleadoId: x.empleadoId, estado: x.estado, horaEntrada: x.horaEntrada || null, horaSalida: x.horaSalida || null }));
        if (!reg.length) return toast('Marque al menos un estado', 'bad');
        try { await api('PUT', '/rrhh/asistencia', { fecha, registros: reg }); toast(reg.length + ' registros guardados', 'ok'); } catch (e) { fail(e); }
      };
    };
    $('#fa').onchange = e => { fecha = e.target.value; cargar().catch(fail); };
    await cargar();
  };
  const pAusencias = async () => {
    const [l, emps] = await Promise.all([get('/rrhh/ausencias'), get('/rrhh/empleados?estado=ACTIVO')]);
    $('#acc').innerHTML = puede ? '<button class="btn pri" id="na">+ Solicitud</button>' : '';
    $('#cont').innerHTML = `<div class="card">${l.length ? `<div class="tw"><table><tr><th>Empleado</th><th>Tipo</th><th>Desde</th><th>Hasta</th><th class="r">Dias</th><th>Estado</th><th></th></tr>
      ${l.map(a => `<tr><td><b>${h(a.empleado)}</b></td><td>${h(a.tipo)}</td><td>${fdate(a.fechaInicio)}</td><td>${fdate(a.fechaFin)}</td><td class="r">${a.dias}</td><td>${tag(a.estado, a.estado === 'APROBADA' ? 'ok' : a.estado === 'RECHAZADA' ? 'bad' : 'warn')}</td>
      <td class="r">${puede && a.estado === 'SOLICITADA' ? `<button class="btn sm" data-ok="${a.id}">Aprobar</button> <button class="btn sm" data-no="${a.id}">Rechazar</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin solicitudes</div>'}</div>`;
    const resolver = (id, ap) => api('PATCH', `/rrhh/ausencias/${id}/resolver?aprobar=${ap}`).then(() => { toast(ap ? 'Aprobada' : 'Rechazada', 'ok'); pintar(); }).catch(fail);
    $('#cont').querySelectorAll('[data-ok]').forEach(b => b.onclick = () => resolver(b.dataset.ok, true));
    $('#cont').querySelectorAll('[data-no]').forEach(b => b.onclick = () => resolver(b.dataset.no, false));
    if ($('#na')) $('#na').onclick = () => modal('Nueva solicitud', formBase(
      `<label>Empleado<select name="empleadoId">${emps.map(x => `<option value="${x.id}">${h(x.apellidoPaterno)} ${h(x.nombres)}</option>`).join('')}</select></label><label>Tipo<select name="tipo"><option>VACACIONES</option><option>LICENCIA</option><option>PERMISO</option></select></label>
       <label>Desde<input name="fechaInicio" type="date" value="${hoyIso()}" required></label><label>Hasta<input name="fechaFin" type="date" value="${hoyIso()}" required></label><label class="full">Motivo<input name="motivo" maxlength="200"></label>`, 'Registrar'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.empleadoId = Number(o.empleadoId);
      try { await post('/rrhh/ausencias', o); close(); toast('Solicitud registrada', 'ok'); pintar(); } catch (e) { showErr(m, e); } } });
  };
  const pPlanilla = async () => {
    const l = await get('/rrhh/planillas');
    $('#acc').innerHTML = puede ? `<label>Periodo<input type="month" id="per" value="${hoyIso().slice(0, 7)}" max="${hoyIso().slice(0, 7)}"></label> <button class="btn pri" id="gp">Generar planilla</button>` : '';
    $('#cont').innerHTML = `<div class="card">${l.length ? `<div class="tw"><table><tr><th>Periodo</th><th class="r">Empleados</th><th class="r">Bruto</th><th class="r">Descuentos</th><th class="r">Neto</th><th class="r">EsSalud</th><th>Estado</th><th></th></tr>
      ${l.map(p => `<tr><td><b>${h(p.periodo)}</b></td><td class="r">${p.empleados}</td><td class="r">${money(p.totalBruto)}</td><td class="r">${money(p.totalDescuentos)}</td><td class="r"><b>${money(p.totalNeto)}</b></td><td class="r">${money(p.totalEssalud)}</td><td>${tag(p.estado, p.estado === 'CERRADA' ? 'ok' : 'warn')}</td><td class="r"><button class="btn sm" data-v="${p.id}">Ver</button></td></tr>`).join('')}</table></div>` : '<div class="empty">Aun no hay planillas. El calculo es simplificado: validelo con su contador.</div>'}</div>`;
    $('#cont').querySelectorAll('[data-v]').forEach(b => b.onclick = () => verPlanilla(Number(b.dataset.v)).catch(fail));
    if ($('#gp')) $('#gp').onclick = async () => { try { const r = await post('/rrhh/planillas', { periodo: $('#per').value }); toast('Planilla ' + r.planilla.periodo + ' generada', 'ok'); pintar(); } catch (e) { fail(e); } };
  };
  const verPlanilla = async id => {
    const d = await get('/rrhh/planillas/' + id), p = d.planilla;
    modal('Planilla ' + p.periodo, `<table><tr><th>Empleado</th><th class="r">Remun.</th><th class="r">Asig. fam.</th><th class="r">Faltas</th><th class="r">Desc. faltas</th><th class="r">Bruto</th><th class="r">Pension</th><th class="r">Neto</th><th></th></tr>
      ${d.detalle.map(x => `<tr><td><b>${h(x.empleado)}</b></td><td class="r">${money(x.remuneracion)}</td><td class="r">${money(x.asignacionFamiliar)}</td><td class="r">${x.faltas}</td><td class="r">${money(x.descuentoFaltas)}</td><td class="r">${money(x.bruto)}</td><td class="r">${money(x.descuentoPension)}</td><td class="r"><b>${money(x.neto)}</b></td><td class="r"><button class="btn sm" data-b="${x.empleadoId}">Boleta</button></td></tr>`).join('')}
      <tr><td><b>Totales</b></td><td></td><td></td><td></td><td></td><td class="r"><b>${money(p.totalBruto)}</b></td><td></td><td class="r"><b>${money(p.totalNeto)}</b></td><td></td></tr></table>
      ${puede && p.estado === 'BORRADOR' ? '<div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn" id="el">Eliminar borrador</button><button class="btn pri" id="ce">Cerrar planilla</button></div>' : ''}`,
    { wide: true, onMount: (m, close) => {
      m.querySelectorAll('[data-b]').forEach(b => b.onclick = async () => {
        try { const bo = await get(`/rrhh/planillas/${id}/boleta/${b.dataset.b}`), x = bo.detalle;
          modal('Boleta de pago ' + bo.periodo, `<div><b>${h(bo.empresa)}</b><br>${h(x.empleado)} &middot; DNI ${h(x.nroDoc)} &middot; ${h(x.cargo || '')}</div>
            <table style="margin-top:10px"><tr><td>Remuneracion</td><td class="r">${money(x.remuneracion)}</td></tr><tr><td>Asignacion familiar</td><td class="r">${money(x.asignacionFamiliar)}</td></tr>
            <tr><td>Descuento por faltas (${x.faltas})</td><td class="r">-${money(x.descuentoFaltas)}</td></tr><tr><td><b>Total bruto</b></td><td class="r"><b>${money(x.bruto)}</b></td></tr>
            <tr><td>Aporte pensionario</td><td class="r">-${money(x.descuentoPension)}</td></tr><tr><td><b>Neto a pagar</b></td><td class="r"><b>${money(x.neto)}</b></td></tr><tr><td class="muted">EsSalud (empleador)</td><td class="r muted">${money(x.essalud)}</td></tr></table>
            <div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn" onclick="window.print()">Imprimir</button></div>`);
        } catch (e) { fail(e); }
      });
      const ce = m.querySelector('#ce'), el = m.querySelector('#el');
      if (ce) ce.onclick = async () => { if (!confirm('Cerrar la planilla? Ya no podra recalcularse.')) return; try { await api('PATCH', `/rrhh/planillas/${id}/cerrar`); close(); toast('Planilla cerrada', 'ok'); pintar(); } catch (e) { fail(e); } };
      if (el) el.onclick = async () => { if (!confirm('Eliminar la planilla en borrador?')) return; try { await api('DELETE', '/rrhh/planillas/' + id); close(); pintar(); } catch (e) { fail(e); } };
    } });
  };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar().catch(fail); });
  await pintar();
}
