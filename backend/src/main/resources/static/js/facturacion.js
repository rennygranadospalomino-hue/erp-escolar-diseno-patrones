/* Facturacion electronica SUNAT: comprobantes, cobros sin comprobante y configuracion. Usa utilidades globales de app.js. */
'use strict';
const FE_TIPOS = { '01': 'Factura', '03': 'Boleta', '07': 'Nota de credito' };
const FE_EST = { ACEPTADO: 'ok', ACEPTADO_OBS: 'warn', RECHAZADO: 'bad', ERROR_ENVIO: 'bad', PENDIENTE_CONFIRMACION: 'warn', BORRADOR: 'info', ENVIANDO: 'info', ANULADO: 'bad', CANCELADO: '' };
const FE_EST_TXT = { ACEPTADO: 'Aceptado', ACEPTADO_OBS: 'Aceptado con observacion', RECHAZADO: 'Rechazado', ERROR_ENVIO: 'Error de envio', PENDIENTE_CONFIRMACION: 'Por confirmar', BORRADOR: 'Por enviar', ENVIANDO: 'Enviando', ANULADO: 'Anulado', CANCELADO: 'Cancelado' };
const feTag = e => tag(FE_EST_TXT[e] || e, FE_EST[e] || '');

async function vFacturacion(v) {
  $('#topr').innerHTML = '';
  const tabs = [['comp', 'Comprobantes', true], ['pend', 'Cobros sin comprobante', can('facturacion.emit')], ['conf', 'Configuracion', can('facturacion.configure')]].filter(t => t[2]);
  let tab = 'comp';
  v.innerHTML = `<div class="card"><div class="bar">${tabs.map(t => `<button class="btn sm" data-t="${t[0]}">${t[1]}</button>`).join(' ')}</div></div><div id="cont" style="margin-top:14px"></div>`;
  const panels = { comp: feComprobantes, pend: fePendientes, conf: feConfig };
  const pintar = async () => {
    v.querySelectorAll('[data-t]').forEach(b => b.classList.toggle('pri', b.dataset.t === tab));
    try { await panels[tab](pintar); } catch (e) { $('#cont').innerHTML = '<div class="empty">' + h(e.message || 'No se pudo cargar') + '</div>'; }
  };
  v.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; pintar(); });
  pintar();
}

/* ---------------- comprobantes ---------------- */
async function feComprobantes(recarga) {
  const f = { estado: '', tipo: '', q: '' };
  const [res, cfg] = await Promise.all([get('/facturacion/resumen'), get('/facturacion/config')]);
  const pe = res.porEstado || {};
  const kpi = (t, n, c) => `<div class="kpi"><span>${t}</span><b ${c ? 'style="color:var(--' + c + ')"' : ''}>${n || 0}</b></div>`;
  const aviso = !cfg.config.activo ? '<div class="empty" style="margin-bottom:12px">La facturacion electronica no esta activa. Configurela en la pestana Configuracion.</div>' : '';
  const sim = cfg.simulado ? '<div class="err" style="margin-bottom:12px">MODO SIMULADO: los comprobantes no se envian a SUNAT (solo pruebas).</div>' : '';
  $('#cont').innerHTML = `${sim}${aviso}<div class="kpis">${kpi('Aceptados', (pe.ACEPTADO || 0) + (pe.ACEPTADO_OBS || 0))}${kpi('Por enviar o reintentar', (pe.BORRADOR || 0) + (pe.ERROR_ENVIO || 0), 'warn')}${kpi('Por confirmar', pe.PENDIENTE_CONFIRMACION)}${kpi('Rechazados', pe.RECHAZADO, 'bad')}${kpi('En riesgo (48 h)', res.enRiesgo48h, 'bad')}</div>
    <div class="card" style="margin-top:14px"><div class="hd"><div><h2>Comprobantes electronicos</h2><p>Boletas, facturas y notas de credito emitidas a SUNAT.</p></div></div>
    <div class="bar" style="margin-bottom:10px"><input id="fq" placeholder="Buscar cliente, documento o numero" style="max-width:260px">
    <select id="fe"><option value="">Todos los estados</option>${Object.entries(FE_EST_TXT).map(([k, t]) => `<option value="${k}">${t}</option>`).join('')}</select>
    <select id="ft"><option value="">Todos los tipos</option>${Object.entries(FE_TIPOS).map(([k, t]) => `<option value="${k}">${t}</option>`).join('')}</select></div>
    <div id="fl"></div></div>`;
  const lista = async () => {
    const qs = new URLSearchParams(Object.fromEntries(Object.entries(f).filter(([, x]) => x))).toString();
    const rows = await get('/facturacion/comprobantes?limite=200' + (qs ? '&' + qs : ''));
    $('#fl').innerHTML = rows.length ? `<div class="tw"><table><tr><th>Numero</th><th>Tipo</th><th>Fecha</th><th>Cliente</th><th class="r">Total</th><th>Estado</th><th></th></tr>
      ${rows.map(c => `<tr><td><b>${h(c.serie)}-${c.numero}</b></td><td>${FE_TIPOS[c.tipoCodigo] || c.tipoCodigo}</td><td>${fdate(c.fechaEmision)}</td><td>${h(c.clienteNombre)}<br><span class="muted">${h(c.clienteNroDoc)}</span></td>
      <td class="r">${money(c.total)}</td><td>${feTag(c.estado)}${c.ambiente === 'BETA' ? ' <span class="tag">beta</span>' : ''}</td><td class="r"><button class="btn sm" data-v="${c.id}">Ver</button></td></tr>`).join('')}</table></div>` : '<div class="empty">Sin comprobantes</div>';
    $('#fl').querySelectorAll('[data-v]').forEach(b => b.onclick = () => feDetalle(Number(b.dataset.v), recarga).catch(fail));
  };
  let t; $('#fq').oninput = e => { clearTimeout(t); t = setTimeout(() => { f.q = e.target.value.trim(); lista().catch(fail); }, 300); };
  $('#fe').onchange = e => { f.estado = e.target.value; lista().catch(fail); };
  $('#ft').onchange = e => { f.tipo = e.target.value; lista().catch(fail); };
  await lista();
}

async function feDetalle(id, recarga) {
  const d = await get('/facturacion/comprobantes/' + id), c = d.comprobante;
  const emite = can('facturacion.emit');
  const reenv = ['BORRADOR', 'ERROR_ENVIO'].includes(c.estado), consulta = ['PENDIENTE_CONFIRMACION', 'ENVIANDO'].includes(c.estado) || (c.estado === 'ERROR_ENVIO' && c.ambiente === 'PRODUCCION');
  const anula = ['ACEPTADO', 'ACEPTADO_OBS', 'BORRADOR', 'ERROR_ENVIO', 'RECHAZADO'].includes(c.estado) && c.tipoCodigo !== '07';
  const html = `<div class="form">
    <div class="full"><b style="font-size:18px">${FE_TIPOS[c.tipoCodigo]} ${h(c.serie)}-${c.numero}</b> ${feTag(c.estado)}</div>
    <div><span class="muted">Fecha</span><br>${fdate(c.fechaEmision)} ${h(d.horaEmision || '')}</div><div><span class="muted">Total</span><br><b>${money(c.total)}</b></div>
    <div class="full"><span class="muted">Cliente</span><br>${h(c.clienteNombre)} &middot; doc ${h(c.clienteNroDoc)}</div>
    ${c.codigoSunat || c.mensajeSunat ? `<div class="full"><span class="muted">Respuesta SUNAT</span><br>${h(c.codigoSunat || '')} ${h(c.mensajeSunat || '')}</div>` : ''}
    ${d.motivoTexto ? `<div class="full"><span class="muted">Motivo de la nota</span><br>${h(d.motivoTexto)}</div>` : ''}
    <div class="full tw"><table><tr><th>Descripcion</th><th class="r">Importe</th></tr>${(d.items || []).map(i => `<tr><td>${h(i.descripcion)}</td><td class="r">${money(Number(i.valorVenta) + Number(i.igv))}</td></tr>`).join('')}</table></div>
    <div class="full"><span class="muted">Eventos</span>${(d.eventos || []).map(e => `<div style="font-size:12px">${h(String(e.fecha).replace('T', ' ').slice(0, 19))} &middot; <b>${h(e.tipo)}</b> ${h(e.codigo || '')} ${h(e.mensaje || '')}</div>`).join('') || '<div class="muted">Sin eventos</div>'}</div></div>
    <div class="bar" style="margin-top:14px;flex-wrap:wrap"><button class="btn" id="imp">Imprimir</button>
    ${d.tieneXml ? '<button class="btn" id="dx">XML</button>' : ''}${d.tieneCdr ? '<button class="btn" id="dc">CDR</button>' : ''}<span class="sp"></span>
    ${emite && reenv ? '<button class="btn pri" id="re">Enviar a SUNAT</button>' : ''}${emite && consulta ? '<button class="btn pri" id="co">Consultar en SUNAT</button>' : ''}
    ${emite && anula ? '<button class="btn" id="an">Anular</button>' : ''}</div><div id="fe" class="err hide" style="margin-top:12px"></div>`;
  modal('Comprobante ' + c.serie + '-' + c.numero, html, { wide: true, onMount: (m, close) => {
    const accion = (sel, fn, ok) => { const b = m.querySelector(sel); if (b) b.onclick = async () => { b.disabled = true; try { const r = await fn(); close(); toast(ok(r), 'ok'); recarga(); } catch (e) { b.disabled = false; showErr(m, e); } }; };
    accion('#re', () => post('/facturacion/comprobantes/' + id + '/enviar'), r => 'Estado: ' + (FE_EST_TXT[r.estado] || r.estado));
    accion('#co', () => post('/facturacion/comprobantes/' + id + '/consultar'), r => 'Estado: ' + (FE_EST_TXT[r.estado] || r.estado));
    const an = m.querySelector('#an');
    if (an) an.onclick = () => {
      const msg = ['ACEPTADO', 'ACEPTADO_OBS'].includes(c.estado) ? 'Se emitira una nota de credito (motivo 01) que anula este comprobante ante SUNAT.' : 'El comprobante no fue aceptado: se cancelara internamente.';
      modal('Anular ' + c.serie + '-' + c.numero, formBase(`<p class="full muted">${msg}</p><label class="full">Motivo<input name="motivo" required maxlength="200"></label>`, 'Anular comprobante'), {
        onMount: (m2, close2) => envia(m2, close2, o => post('/facturacion/comprobantes/' + id + '/anular', { motivo: o.motivo.trim() }), 'Comprobante anulado', recarga) });
    };
    const dx = m.querySelector('#dx'); if (dx) dx.onclick = () => descargar('/facturacion/comprobantes/' + id + '/xml', c.serie + '-' + c.numero + '.xml').catch(fail);
    const dc = m.querySelector('#dc'); if (dc) dc.onclick = () => descargar('/facturacion/comprobantes/' + id + '/cdr', 'R-' + c.serie + '-' + c.numero + '.zip').catch(fail);
    m.querySelector('#imp').onclick = () => feImprimir(d);
  } });
}

function feImprimir(d) {
  const c = d.comprobante, e = d.emisor, acept = ['ACEPTADO', 'ACEPTADO_OBS'].includes(c.estado);
  const w = window.open('', '_blank', 'width=420,height=720');
  if (!w) { toast('Permita las ventanas emergentes para imprimir', 'bad'); return; }
  w.document.write(`<!doctype html><meta charset="utf-8"><title>${h(c.serie)}-${c.numero}</title><style>body{font:12px Arial,sans-serif;width:300px;margin:8px auto;color:#000}h1,h2,p{margin:2px 0;text-align:center}h1{font-size:15px}table{width:100%;border-collapse:collapse}td{padding:2px 0;vertical-align:top}.r{text-align:right}hr{border:0;border-top:1px dashed #000;margin:6px 0}.qr{width:120px;height:120px;margin:6px auto}.s{font-size:10px;text-align:center;word-break:break-all}</style>
  <h1>${h(e.razonSocial)}</h1><p>RUC ${h(e.ruc)}</p><p>${h(e.direccion)}</p><hr>
  <h2>${FE_TIPOS[c.tipoCodigo].toUpperCase()} ELECTRONICA</h2><h2>${h(c.serie)}-${c.numero}</h2><hr>
  <p style="text-align:left">Fecha: ${fdate(c.fechaEmision)} ${h(d.horaEmision || '')}<br>Cliente: ${h(c.clienteNombre)}<br>Doc: ${h(c.clienteNroDoc)}${d.clienteDireccion ? '<br>' + h(d.clienteDireccion) : ''}</p><hr>
  <table>${(d.items || []).map(i => `<tr><td>${h(i.descripcion)}</td><td class="r">${(Number(i.valorVenta) + Number(i.igv)).toFixed(2)}</td></tr>`).join('')}</table><hr>
  <table>${Number(d.opGravada) ? `<tr><td>Op. gravada</td><td class="r">${Number(d.opGravada).toFixed(2)}</td></tr><tr><td>IGV</td><td class="r">${Number(d.igv).toFixed(2)}</td></tr>` : ''}${Number(d.opExonerada) ? `<tr><td>Op. exonerada</td><td class="r">${Number(d.opExonerada).toFixed(2)}</td></tr>` : ''}<tr><td><b>TOTAL S/</b></td><td class="r"><b>${Number(c.total).toFixed(2)}</b></td></tr></table>
  <p style="text-align:left;margin-top:6px">${h(d.leyenda)}</p><hr>
  ${acept ? `<div class="qr">${d.qrSvg || ''}</div><p class="s">Hash: ${h(d.hash || '')}</p><p class="s">Representacion impresa del comprobante electronico. Consulte su validez en SUNAT.</p>` : '<p><b>PENDIENTE DE ACEPTACION POR SUNAT</b></p>'}
  <script>setTimeout(function(){window.print()},300)<\/script>`);
  w.document.close();
}

/* ---------------- cobros sin comprobante ---------------- */
async function fePendientes(recarga) {
  const rows = await get('/facturacion/pendientes?limite=150');
  $('#cont').innerHTML = `<div class="card"><div class="hd"><div><h2>Cobros sin comprobante</h2><p>Emita la boleta o factura de los cobros que aun no la tienen.</p></div></div>
    ${rows.length ? `<div class="tw"><table><tr><th>Recibo</th><th>Fecha</th><th>Alumno</th><th>Medio</th><th class="r">Monto</th><th></th></tr>
    ${rows.map(p => `<tr><td><b>${h(p.numero)}</b></td><td>${fdate(p.fecha)}</td><td>${h(p.alumno)}</td><td>${h(p.medio)}</td><td class="r">${money(p.monto_total)}</td>
    <td class="r"><button class="btn sm pri" data-b="${p.id}">Boleta</button> <button class="btn sm" data-f="${p.id}">Factura</button></td></tr>`).join('')}</table></div>` : '<div class="empty">Todos los cobros tienen comprobante</div>'}</div>`;
  $('#cont').querySelectorAll('[data-b]').forEach(b => b.onclick = () => feEmitir(Number(b.dataset.b), 'BOLETA', recarga));
  $('#cont').querySelectorAll('[data-f]').forEach(b => b.onclick = () => feEmitir(Number(b.dataset.f), 'FACTURA', recarga));
}

function feEmitir(pagoId, tipo, recarga) {
  const fac = tipo === 'FACTURA';
  modal(fac ? 'Emitir factura' : 'Emitir boleta', formBase(`
    <p class="full muted">${fac ? 'La factura requiere RUC y razon social del cliente.' : 'Si no indica cliente se usa el apoderado responsable de pago; boletas mayores al tope exigen DNI.'}</p>
    ${fac ? '' : '<label>Tipo de documento<select name="tipoDoc"><option value="DNI">DNI</option><option value="CE">Carnet de extranjeria</option><option value="PASAPORTE">Pasaporte</option></select></label>'}
    <label>${fac ? 'RUC' : 'Documento (opcional)'}<input name="nroDoc" ${fac ? 'required pattern="\\d{11}" maxlength="11"' : 'maxlength="15"'}></label>
    <label class="full">${fac ? 'Razon social' : 'Nombre (si indica documento)'}<input name="nombre" ${fac ? 'required' : ''} maxlength="200"></label>
    <label class="full">Direccion (opcional)<input name="direccion" maxlength="200"></label>`, 'Emitir y enviar a SUNAT'), {
    onMount: (m, close) => envia(m, close, async o => {
      const cliente = o.nroDoc && o.nroDoc.trim() ? { tipoDoc: fac ? 'RUC' : o.tipoDoc, nroDoc: o.nroDoc.trim(), nombre: (o.nombre || '').trim(), direccion: (o.direccion || '').trim() || null } : null;
      const c = await post('/facturacion/emitir', { pagoId, tipo, cliente });
      toast('Comprobante ' + c.serie + '-' + c.numero + ': ' + (FE_EST_TXT[c.estado] || c.estado), c.estado === 'RECHAZADO' ? 'bad' : 'ok');
    }, null, recarga) });
}

/* ---------------- configuracion ---------------- */
async function feConfig(recarga) {
  const d = await get('/facturacion/config'), c = d.config, cr = d.credenciales, emp = d.empresa || {};
  const sel = (n, v, ops) => `<select name="${n}">${ops.map(o => `<option value="${o[0]}" ${o[0] === v ? 'selected' : ''}>${o[1]}</option>`).join('')}</select>`;
  const val = x => h(x == null ? '' : x);
  $('#cont').innerHTML = `${d.simulado ? '<div class="err" style="margin-bottom:12px">MODO SIMULADO activo en este servidor: no se contacta a SUNAT.</div>' : ''}
  <div class="card"><div class="hd"><div><h2>Estado: ${c.activo ? tag('ACTIVA', 'ok') : tag('NO ACTIVA', 'bad')} ${c.ultimaValidacion ? (c.ultimaValidacionOk ? tag('Prueba correcta', 'ok') : tag('Prueba fallida', 'bad')) : ''}</h2>
    <p>Emisor: ${h(emp.razon_social || '')} &middot; RUC ${h(emp.ruc || '')}. ${c.ultimaValidacionDetalle ? h(c.ultimaValidacionDetalle) : ''}</p></div><button class="btn" id="pr">Probar configuracion</button></div>
    <form id="fc"><div class="form">
    <label>Ambiente${sel('ambiente', c.ambiente, [['BETA', 'BETA (pruebas SUNAT)'], ['PRODUCCION', 'PRODUCCION']])}</label>
    <label>Facturacion activa${sel('activo', c.activo ? '1' : '0', [['0', 'No'], ['1', 'Si']])}</label>
    <label>Emitir boleta al cobrar${sel('auto', c.emitirAutomatico ? '1' : '0', [['0', 'No (manual)'], ['1', 'Si, automatico']])}</label>
    <label>Tratamiento del IGV${sel('afectacion', c.afectacion, [['EXONERADO', 'Exonerado (ensenanza)'], ['GRAVADO', 'Gravado con IGV']])}</label>
    <label>Tasa IGV (%)<input name="tasaIgv" type="number" step="0.01" min="0" max="30" value="${val(c.tasaIgv)}"></label>
    <label>Ubigeo (6 digitos INEI)<input name="ubigeo" maxlength="6" pattern="\\d{6}" value="${val(c.ubigeo)}"></label>
    <label>Departamento<input name="departamento" value="${val(c.departamento)}"></label><label>Provincia<input name="provincia" value="${val(c.provincia)}"></label>
    <label>Distrito<input name="distrito" value="${val(c.distrito)}"></label><label>Codigo de establecimiento<input name="codigoEstablecimiento" maxlength="4" value="${val(c.codigoEstablecimiento)}"></label>
    <label class="full">Direccion fiscal (si difiere de la de la empresa)<input name="direccionFiscal" value="${val(c.direccionFiscal)}" placeholder="${h(emp.direccion || '')}"></label>
    <label>Serie factura<input name="serieFactura" maxlength="4" value="${val(c.serieFactura)}"></label><label>Serie boleta<input name="serieBoleta" maxlength="4" value="${val(c.serieBoleta)}"></label>
    <label>Serie NC factura<input name="serieNcFactura" maxlength="4" value="${val(c.serieNcFactura)}"></label><label>Serie NC boleta<input name="serieNcBoleta" maxlength="4" value="${val(c.serieNcBoleta)}"></label>
    <label>Boleta exige DNI desde (S/)<input name="boletaIdentificarDesde" type="number" step="0.01" min="0" value="${val(c.boletaIdentificarDesde)}"></label></div>
    <p class="muted" style="margin-top:8px">Confirme con su contador el tratamiento del IGV de la ensenanza. Al cambiar de ambiente la facturacion se desactiva y debe volver a probarse.</p>
    <div id="fe" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn pri">Guardar configuracion</button></div></form></div>
  <div class="card" style="margin-top:14px"><div class="hd"><div><h2>Credenciales SUNAT</h2><p>Se guardan cifradas y nunca se muestran. Use un usuario SOL secundario con permiso de emision (no la clave principal).</p></div></div>
    <p>Usuario SOL: <b>${h(cr.usuarioSol || 'no registrado')}</b> &middot; Clave SOL: ${cr.tieneClaveSol ? tag('registrada', 'ok') : tag('falta', 'bad')} &middot; Certificado: ${cr.tieneCertificado ? tag('cargado', 'ok') + ' vence ' + fdate(cr.certVence) : tag('falta', 'bad')}</p>
    <form id="fk"><div class="form"><label>Usuario SOL<input name="usuarioSol" maxlength="20" autocomplete="off" placeholder="${h(cr.usuarioSol || '')}"></label>
    <label>Clave SOL<input name="claveSol" type="password" autocomplete="new-password" placeholder="${cr.tieneClaveSol ? '(sin cambios)' : ''}"></label>
    <label>Certificado digital (.pfx / .p12)<input name="certificado" type="file" accept=".pfx,.p12"></label>
    <label>Contrasena del certificado<input name="claveCertificado" type="password" autocomplete="new-password"></label></div>
    <div id="fe2" class="err hide" style="margin-top:12px"></div><div class="bar" style="margin-top:12px"><span class="sp"></span><button class="btn pri">Guardar credenciales</button></div></form></div>`;
  $('#fc').onsubmit = async ev => {
    ev.preventDefault(); const o = Object.fromEntries(new FormData(ev.target)), n = k => (o[k] === '' ? null : o[k]);
    try {
      await api('PUT', '/facturacion/config', { ambiente: o.ambiente, activo: o.activo === '1', emitirAutomatico: o.auto === '1', afectacion: o.afectacion, tasaIgv: Number(o.tasaIgv), ubigeo: n('ubigeo'),
        departamento: n('departamento'), provincia: n('provincia'), distrito: n('distrito'), codigoEstablecimiento: o.codigoEstablecimiento, direccionFiscal: n('direccionFiscal'),
        serieFactura: o.serieFactura, serieBoleta: o.serieBoleta, serieNcFactura: o.serieNcFactura, serieNcBoleta: o.serieNcBoleta, boletaIdentificarDesde: Number(o.boletaIdentificarDesde) });
      toast('Configuracion guardada', 'ok'); recarga();
    } catch (e) { showErr($('#cont'), e); }
  };
  $('#fk').onsubmit = async ev => {
    ev.preventDefault(); const fd = new FormData(ev.target);
    for (const k of ['usuarioSol', 'claveSol', 'claveCertificado']) if (!fd.get(k)) fd.delete(k);
    const f = fd.get('certificado'); if (f && !f.size) fd.delete('certificado');
    try { await subir('/facturacion/credenciales', fd); toast('Credenciales guardadas; vuelva a probar la configuracion', 'ok'); recarga(); }
    catch (e) { const x = $('#fe2'); x.textContent = e.message; x.classList.remove('hide'); }
  };
  $('#pr').onclick = async () => { try { const r = await post('/facturacion/probar'); toast(r.detalle, r.ok ? 'ok' : 'bad'); recarga(); } catch (e) { fail(e); } };
}
