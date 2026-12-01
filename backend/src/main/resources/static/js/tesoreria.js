/* Pantallas de Compras (proveedores y cuentas por pagar), Bancos (conciliacion) y Mora. Usa utilidades globales de app.js. */
'use strict';
const MEDIOS_PAGO = ['TRANSFERENCIA', 'EFECTIVO', 'DEPOSITO', 'CHEQUE', 'YAPE', 'PLIN', 'TARJETA'];
const formBase = (campos, boton) => `<form id="ff"><div class="form">${campos}</div><div id="fe" class="err hide" style="margin-top:12px"></div>
  <div class="bar" style="margin-top:14px"><span class="sp"></span><button class="btn pri">${boton}</button></div></form>`;
const hoyIso = () => new Date().toISOString().slice(0, 10);

/* ---------------- Compras ---------------- */
async function vCompras(v) {
  const puede = can('finanzas.manage');
  $('#topr').innerHTML = puede ? '<button class="btn" id="np">+ Proveedor</button> <button class="btn pri" id="nc">+ Cuenta por pagar</button>' : '';
  const [res, cuentas, provs, bancos] = await Promise.all([get('/compras/cuentas/resumen'), get('/compras/cuentas'), get('/compras/proveedores'), get('/bancos/cuentas')]);
  const abiertas = cuentas.filter(c => c.estado === 'PENDIENTE' || c.estado === 'PARCIAL');
  v.innerHTML = `<div class="grid g4"><div class="card kpi"><div class="l">Por pagar</div><div class="n">${money(res.totalPendiente)}</div></div>
    <div class="card kpi ${Number(res.totalVencido) ? 'bad' : 'ok'}"><div class="l">Vencido</div><div class="n">${money(res.totalVencido)}</div></div>
    <div class="card kpi"><div class="l">Cuentas abiertas</div><div class="n">${res.cuentasAbiertas}</div></div></div>
    <div class="card"><h2>Cuentas por pagar</h2>${cuentas.length ? `<div class="tw"><table><tr><th>Proveedor</th><th>Documento</th><th>Descripcion</th><th>Vence</th><th class="r">Monto</th><th class="r">Saldo</th><th>Estado</th><th></th></tr>
    ${cuentas.map(c => `<tr><td><b>${h(c.proveedor)}</b></td><td>${h(c.documento)}</td><td>${h(c.descripcion)}</td><td>${fdate(c.fechaVencimiento)}${c.vencida ? ' ' + tag('vencida', 'bad') : ''}</td>
      <td class="r">${money(c.monto)}</td><td class="r"><b>${money(c.saldo)}</b></td><td>${estTag(c.estado)}</td>
      <td class="r">${puede && (c.estado === 'PENDIENTE' || c.estado === 'PARCIAL') ? `<button class="btn sm" data-pay="${c.id}">Pagar</button>` : ''}${puede && c.estado === 'PENDIENTE' ? ` <button class="btn sm" data-anu="${c.id}">Anular</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">No hay cuentas por pagar</div>'}</div>
    <div class="card"><h2>Proveedores</h2>${provs.length ? `<table><tr><th>Documento</th><th>Razon social</th><th>Contacto</th><th>Telefono</th><th>Estado</th></tr>
    ${provs.map(p => `<tr><td>${h(p.tipoDoc)} ${h(p.nroDoc)}</td><td><b>${h(p.razonSocial)}</b></td><td>${h(p.contacto || '')}</td><td>${h(p.telefono || '')}</td><td>${estTag(p.activo ? 'ACTIVO' : 'INACTIVO')}</td></tr>`).join('')}</table>` : '<div class="empty">Aun no hay proveedores</div>'}</div>`;

  v.querySelectorAll('[data-anu]').forEach(b => b.onclick = async () => {
    if (!confirm('Anular esta cuenta por pagar?')) return;
    try { await api('PATCH', `/compras/cuentas/${b.dataset.anu}/anular`); toast('Cuenta anulada', 'ok'); route(); } catch (e) { fail(e); }
  });
  v.querySelectorAll('[data-pay]').forEach(b => b.onclick = () => {
    const c = cuentas.find(x => x.id === Number(b.dataset.pay));
    modal('Pagar a ' + c.proveedor, `<p class="muted">${h(c.documento)} &middot; saldo ${money(c.saldo)}</p>` + formBase(
      `<label>Monto<input name="monto" type="number" step="0.01" min="0.01" max="${c.saldo}" value="${c.saldo}" required></label>
       <label>Medio<select name="medio">${MEDIOS_PAGO.map(m => `<option>${m}</option>`).join('')}</select></label>
       <label>Cuenta bancaria<select name="banco"><option value="">(sin banco)</option>${bancos.filter(x => x.activo).map(x => `<option value="${x.id}">${h(x.banco)} ${h(x.numero)}</option>`).join('')}</select></label>
       <label>Referencia<input name="referencia" maxlength="60"></label>`, 'Registrar pago'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
      ev.preventDefault(); const f = ev.target;
      try {
        const r = await post(`/compras/cuentas/${c.id}/pagos`, { monto: Number(f.monto.value), medio: f.medio.value, referencia: f.referencia.value, bancoCuentaId: f.banco.value ? Number(f.banco.value) : null });
        close(); toast('Pago registrado. Saldo: ' + money(r.saldo), 'ok'); route();
      } catch (e) { showErr(m, e); } } });
  });
  if ($('#np')) $('#np').onclick = () => modal('Nuevo proveedor', formBase(
    `<label>RUC<input name="nroDoc" required maxlength="11" pattern="\\d{11}" title="11 digitos"></label><label>Razon social<input name="razonSocial" required maxlength="200"></label>
     <label>Contacto<input name="contacto" maxlength="120"></label><label>Telefono<input name="telefono" maxlength="30"></label>
     <label>Email<input name="email" type="email" maxlength="150"></label><label>Direccion<input name="direccion" maxlength="300"></label>`, 'Guardar'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
    ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.tipoDoc = 'RUC';
    try { await post('/compras/proveedores', o); close(); toast('Proveedor creado', 'ok'); route(); } catch (e) { showErr(m, e); } } });
  if ($('#nc')) $('#nc').onclick = () => {
    if (!provs.filter(p => p.activo).length) return toast('Primero registre un proveedor', 'bad');
    modal('Nueva cuenta por pagar', formBase(
      `<label>Proveedor<select name="proveedorId">${provs.filter(p => p.activo).map(p => `<option value="${p.id}">${h(p.razonSocial)}</option>`).join('')}</select></label>
       <label>Documento<input name="documento" required maxlength="40" placeholder="F001-123"></label><label class="full">Descripcion<input name="descripcion" required maxlength="200"></label>
       <label>Emision<input name="fechaEmision" type="date" value="${hoyIso()}" required></label><label>Vencimiento<input name="fechaVencimiento" type="date" value="${hoyIso()}" required></label>
       <label>Monto<input name="monto" type="number" step="0.01" min="0.01" required></label>`, 'Guardar'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.proveedorId = Number(o.proveedorId); o.monto = Number(o.monto);
      try { await post('/compras/cuentas', o); close(); toast('Cuenta registrada', 'ok'); route(); } catch (e) { showErr(m, e); } } });
  };
}

/* ---------------- Bancos y conciliacion ---------------- */
async function vBancos(v) {
  const puede = can('finanzas.manage');
  $('#topr').innerHTML = puede ? '<button class="btn pri" id="ncb">+ Cuenta bancaria</button>' : '';
  const cuentas = await get('/bancos/cuentas');
  if (!cuentas.length) { v.innerHTML = '<div class="card empty">Aun no hay cuentas bancarias.</div>'; }
  let sel = cuentas.length ? cuentas[0].id : null;
  const pintar = async () => {
    if (!sel) return;
    const c = cuentas.find(x => x.id === sel), movs = await get(`/bancos/cuentas/${sel}/movimientos`);
    v.innerHTML = `<div class="card"><div class="bar"><label>Cuenta<select id="cta">${cuentas.map(x => `<option value="${x.id}" ${x.id === sel ? 'selected' : ''}>${h(x.banco)} ${h(x.numero)} (${h(x.moneda)})</option>`).join('')}</select></label><span class="sp"></span>
      ${puede ? '<button class="btn sm" id="nm">+ Movimiento</button>' : ''}</div></div>
      <div class="grid g4"><div class="card kpi"><div class="l">Saldo en libros</div><div class="n">${money(c.saldoLibros)}</div></div>
      <div class="card kpi ok"><div class="l">Saldo conciliado</div><div class="n">${money(c.saldoConciliado)}</div></div>
      <div class="card kpi ${c.sinConciliar ? 'warn' : 'ok'}"><div class="l">Sin conciliar</div><div class="n">${c.sinConciliar}</div></div></div>
      <div class="card"><h2>Movimientos</h2>${movs.length ? `<div class="tw"><table><tr><th>Fecha</th><th>Descripcion</th><th>Ref.</th><th class="r">Ingreso</th><th class="r">Egreso</th><th>Conciliado</th></tr>
      ${movs.map(m => `<tr><td>${fdate(m.fecha)}</td><td>${h(m.descripcion)}${m.origen !== 'MANUAL' ? ' ' + tag('auto', 'info') : ''}</td><td>${h(m.referencia || '')}</td>
        <td class="r">${m.tipo === 'INGRESO' ? money(m.monto) : ''}</td><td class="r">${m.tipo === 'EGRESO' ? money(m.monto) : ''}</td>
        <td><input type="checkbox" data-con="${m.id}" ${m.conciliado ? 'checked' : ''} ${puede ? '' : 'disabled'}></td></tr>`).join('')}</table></div>` : '<div class="empty">Sin movimientos</div>'}</div>`;
    $('#cta').onchange = e => { sel = Number(e.target.value); recargar(); };
    v.querySelectorAll('[data-con]').forEach(i => i.onchange = async () => {
      try { await api('PATCH', `/bancos/movimientos/${i.dataset.con}/conciliar?valor=${i.checked}`); recargar(); } catch (e) { fail(e); i.checked = !i.checked; }
    });
    if ($('#nm')) $('#nm').onclick = () => modal('Nuevo movimiento', formBase(
      `<label>Fecha<input name="fecha" type="date" value="${hoyIso()}" max="${hoyIso()}" required></label><label>Tipo<select name="tipo"><option>INGRESO</option><option>EGRESO</option></select></label>
       <label>Monto<input name="monto" type="number" step="0.01" min="0.01" required></label><label>Referencia<input name="referencia" maxlength="60"></label>
       <label class="full">Descripcion<input name="descripcion" required maxlength="200"></label>`, 'Guardar'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
      ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.monto = Number(o.monto);
      try { await post(`/bancos/cuentas/${sel}/movimientos`, o); close(); toast('Movimiento registrado', 'ok'); recargar(); } catch (e) { showErr(m, e); } } });
  };
  const recargar = () => route();
  if ($('#ncb')) $('#ncb').onclick = () => modal('Nueva cuenta bancaria', formBase(
    `<label>Banco<input name="banco" required maxlength="60" placeholder="BCP"></label><label>Numero de cuenta<input name="numero" required maxlength="40"></label>
     <label>Moneda<input name="moneda" value="PEN" maxlength="3"></label><label>Saldo inicial<input name="saldoInicial" type="number" step="0.01" min="0" value="0"></label>`, 'Guardar'), { onMount: (m, close) => m.querySelector('#ff').onsubmit = async ev => {
    ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)); o.saldoInicial = Number(o.saldoInicial);
    try { await post('/bancos/cuentas', o); close(); toast('Cuenta creada', 'ok'); route(); } catch (e) { showErr(m, e); } } });
  if (cuentas.length) await pintar();
}

/* ---------------- Mora ---------------- */
async function modalMora() {
  const puede = can('finanzas.manage');
  const [cfg, calc] = await Promise.all([get('/finanzas/mora/config'), get('/finanzas/mora/calculo')]);
  const pendientes = calc.items.filter(i => !i.yaGenerada && Number(i.mora) > 0).length;
  modal('Mora por atraso', `<form id="ff"><div class="form"><label>Tasa diaria (%)<input name="tasa" type="number" step="0.0001" min="0" max="5" value="${cfg.tasaDiaria}" ${puede ? '' : 'disabled'}></label>
    <label>Dias de gracia<input name="gracia" type="number" min="0" max="90" value="${cfg.diasGracia}" ${puede ? '' : 'disabled'}></label>
    <label class="full"><span><input type="checkbox" name="activo" ${cfg.activo ? 'checked' : ''} ${puede ? '' : 'disabled'}> Cobrar mora (interes simple sobre el saldo de cada cuota vencida)</span></label></div>
    <div id="fe" class="err hide" style="margin-top:12px"></div>${puede ? '<div class="bar" style="margin-top:10px"><span class="sp"></span><button class="btn">Guardar configuracion</button></div>' : ''}</form>
    <h3 style="margin-top:16px">Mora calculada a hoy: ${money(calc.totalMora)}</h3>
    ${calc.items.length ? `<div class="tw"><table><tr><th>Alumno</th><th>Cuota</th><th class="r">Saldo</th><th class="r">Dias mora</th><th class="r">Mora</th><th></th></tr>
    ${calc.items.map(i => `<tr><td>${h(i.alumno)}</td><td>${h(i.descripcion)}</td><td class="r">${money(i.saldo)}</td><td class="r">${i.diasMora}</td><td class="r"><b>${money(i.mora)}</b></td><td>${i.yaGenerada ? tag('generada', 'ok') : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">No hay cuotas vencidas</div>'}
    ${puede && cfg.activo ? `<div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn pri" id="gm" ${pendientes ? '' : 'disabled'}>Generar cuotas de mora (${pendientes})</button></div>` : ''}`,
  { wide: true, onMount: (m, close) => {
    m.querySelector('#ff').onsubmit = async ev => {
      ev.preventDefault(); const f = ev.target;
      try { await api('PUT', '/finanzas/mora/config', { tasaDiaria: Number(f.tasa.value), diasGracia: Number(f.gracia.value), activo: f.activo.checked }); toast('Configuracion guardada', 'ok'); close(); modalMora().catch(fail); }
      catch (e) { showErr(m, e); }
    };
    const g = m.querySelector('#gm');
    if (g) g.onclick = async () => {
      if (!confirm('Se crearan cuotas de mora con el monto calculado hoy. Continuar?')) return;
      try { const r = await post('/finanzas/mora/generar'); close(); toast(`${r.cuotasMoraCreadas} cuotas de mora creadas`, 'ok'); route(); } catch (e) { fail(e); }
    };
  } });
}
