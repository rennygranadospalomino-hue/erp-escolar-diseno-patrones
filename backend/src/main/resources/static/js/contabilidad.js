/* Pantalla de Contabilidad: libro diario, balance de comprobacion, resultados y plan de cuentas. */
'use strict';
async function vContabilidad(v) {
  const puede = can('contabilidad.manage');
  let tab = 'diario', desde = hoyIso().slice(0, 8) + '01', hasta = hoyIso();
  const cuentas = await get('/contabilidad/cuentas');
  $('#topr').innerHTML = puede ? `<button class="btn" id="plt">Cargar plan basico</button> <button class="btn pri" id="gen">Generar asientos</button>` : '';
  v.innerHTML = `<div class="card"><div class="bar"><div class="seg" id="tabs">${[['diario', 'Libro diario'], ['balance', 'Balance'], ['mayor', 'Mayor'], ['plan', 'Plan de cuentas']].map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}</div><span class="sp"></span>
    <label>Desde<input type="date" id="d" value="${desde}"></label><label>Hasta<input type="date" id="h" value="${hasta}"></label></div></div><div id="cont"></div>`;
  const rango = () => `desde=${$('#d').value}&hasta=${$('#h').value}`;
  const pintar = async () => {
    v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab));
    const c = $('#cont');
    if (tab === 'diario') {
      const l = await get('/contabilidad/asientos?' + rango());
      c.innerHTML = `<div class="card">${l.length ? `<div class="tw"><table><tr><th>N.</th><th>Fecha</th><th>Glosa</th><th>Origen</th><th class="r">Importe</th><th>Estado</th><th></th></tr>
        ${l.map(a => `<tr><td>${a.numero}</td><td>${fdate(a.fecha)}</td><td>${h(a.glosa)}</td><td>${tag(a.origen, 'info')}</td><td class="r">${money(a.total)}</td><td>${estTag(a.estado === 'ACTIVO' ? 'ACTIVO' : 'ANULADO')}</td>
        <td class="r"><button class="btn sm" data-v="${a.id}">Ver</button>${puede && a.estado === 'ACTIVO' ? ` <button class="btn sm" data-a="${a.id}">Anular</button>` : ''}</td></tr>`).join('')}</table></div>` : '<div class="empty">Sin asientos en el rango. Use "Generar asientos" para crear los de cobros y compras.</div>'}</div>`;
      c.querySelectorAll('[data-v]').forEach(b => b.onclick = async () => {
        try {
          const d = await get('/contabilidad/asientos/' + b.dataset.v);
          modal(`Asiento ${d.asiento.numero}`, `<p>${h(d.asiento.glosa)} &middot; ${fdate(d.asiento.fecha)}</p><table><tr><th>Cuenta</th><th class="r">Debe</th><th class="r">Haber</th></tr>
            ${d.lineas.map(x => `<tr><td>${h(x.codigo)} ${h(x.cuenta)}</td><td class="r">${Number(x.debe) ? money(x.debe) : ''}</td><td class="r">${Number(x.haber) ? money(x.haber) : ''}</td></tr>`).join('')}</table>`);
        } catch (e) { fail(e); }
      });
      c.querySelectorAll('[data-a]').forEach(b => b.onclick = async () => {
        if (!confirm('Anular este asiento? Dejara de contar en los libros.')) return;
        try { await api('PATCH', `/contabilidad/asientos/${b.dataset.a}/anular`); toast('Asiento anulado', 'ok'); pintar(); } catch (e) { fail(e); }
      });
    } else if (tab === 'balance') {
      const [b, r] = await Promise.all([get('/contabilidad/balance?' + rango()), get('/contabilidad/resultados?' + rango())]);
      c.innerHTML = `<div class="grid g4"><div class="card kpi ok"><div class="l">Ingresos</div><div class="n">${money(r.ingresos)}</div></div><div class="card kpi bad"><div class="l">Gastos</div><div class="n">${money(r.gastos)}</div></div>
        <div class="card kpi ${Number(r.utilidad) >= 0 ? 'ok' : 'bad'}"><div class="l">Resultado</div><div class="n">${money(r.utilidad)}</div></div></div>
        <div class="card"><h2>Balance de comprobacion</h2>${b.filas.length ? `<div class="tw"><table><tr><th>Cuenta</th><th class="r">Debe</th><th class="r">Haber</th><th class="r">Saldo deudor</th><th class="r">Saldo acreedor</th></tr>
        ${b.filas.map(f => `<tr><td>${h(f.codigo)} ${h(f.nombre)}</td><td class="r">${money(f.debe)}</td><td class="r">${money(f.haber)}</td><td class="r">${Number(f.saldoDeudor) ? money(f.saldoDeudor) : ''}</td><td class="r">${Number(f.saldoAcreedor) ? money(f.saldoAcreedor) : ''}</td></tr>`).join('')}
        <tr><td><b>Totales</b></td><td class="r"><b>${money(b.totalDebe)}</b></td><td class="r"><b>${money(b.totalHaber)}</b></td><td></td><td></td></tr></table></div>` : '<div class="empty">Sin movimientos</div>'}</div>`;
    } else if (tab === 'mayor') {
      c.innerHTML = `<div class="card"><div class="bar"><label>Cuenta<select id="cta">${cuentas.map(x => `<option value="${x.id}">${h(x.codigo)} ${h(x.nombre)}</option>`).join('')}</select></label></div><div id="my" class="tw" style="margin-top:12px"></div></div>`;
      const cargar = async () => {
        if (!$('#cta').value) { $('#my').innerHTML = '<div class="empty">Cargue el plan de cuentas</div>'; return; }
        const m = await get(`/contabilidad/mayor?cuentaId=${$('#cta').value}&${rango()}`);
        $('#my').innerHTML = m.length ? `<table><tr><th>Fecha</th><th>N.</th><th>Glosa</th><th class="r">Debe</th><th class="r">Haber</th><th class="r">Saldo</th></tr>
          ${m.map(x => `<tr><td>${fdate(x.fecha)}</td><td>${x.numero}</td><td>${h(x.glosa)}</td><td class="r">${Number(x.debe) ? money(x.debe) : ''}</td><td class="r">${Number(x.haber) ? money(x.haber) : ''}</td><td class="r"><b>${money(x.saldo)}</b></td></tr>`).join('')}</table>` : '<div class="empty">Sin movimientos</div>';
      };
      $('#cta').onchange = () => cargar().catch(fail); await cargar();
    } else {
      c.innerHTML = `<div class="card">${cuentas.length ? `<table><tr><th>Codigo</th><th>Nombre</th><th>Tipo</th></tr>${cuentas.map(x => `<tr><td>${h(x.codigo)}</td><td>${h(x.nombre)}</td><td>${h(x.tipo)}</td></tr>`).join('')}</table>` : '<div class="empty">Aun no hay plan de cuentas. Use "Cargar plan basico".</div>'}</div>`;
    }
  };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar().catch(fail); });
  $('#d').onchange = $('#h').onchange = () => pintar().catch(fail);
  if ($('#plt')) $('#plt').onclick = async () => { try { const r = await post('/contabilidad/cuentas/plantilla-pcge'); toast(r.creadas + ' cuentas creadas', 'ok'); route(); } catch (e) { fail(e); } };
  if ($('#gen')) $('#gen').onclick = async () => {
    try { const r = await post(`/contabilidad/asientos/generar?${rango()}`); toast(`Asientos: ${r.cobros} cobros, ${r.compras} compras, ${r.pagosProveedores} pagos`, 'ok'); pintar(); } catch (e) { fail(e); }
  };
  await pintar();
}
