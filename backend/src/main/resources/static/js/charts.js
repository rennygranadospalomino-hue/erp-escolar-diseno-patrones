/* Iconos y graficos SVG sin dependencias (usa h() y money() de app.js en tiempo de ejecucion) */
'use strict';
const IC = {
  funnel: '<path d="M3 4h18l-7 8v7l-4 2v-9z"/>',
  grid: '<rect x="3" y="3" width="7" height="9" rx="1.6"/><rect x="14" y="3" width="7" height="5" rx="1.6"/><rect x="14" y="12" width="7" height="9" rx="1.6"/><rect x="3" y="16" width="7" height="5" rx="1.6"/>',
  users: '<circle cx="9" cy="8" r="3.5"/><path d="M2.5 20c0-3.6 2.9-6 6.5-6s6.5 2.4 6.5 6"/><path d="M16 4.6a3.5 3.5 0 0 1 0 6.8M18 14.3c2.2.8 3.5 2.6 3.5 5.7"/>',
  clip: '<rect x="5" y="4" width="14" height="17" rx="2"/><path d="M9 4h6v3H9zM9 12h6M9 16h4"/>',
  wallet: '<path d="M3 7a2 2 0 0 1 2-2h13v4"/><rect x="3" y="7" width="18" height="13" rx="2"/><circle cx="16.5" cy="13.5" r="1.2"/>',
  till: '<rect x="4" y="3" width="16" height="7" rx="1.6"/><path d="M6 10v10h12V10M9 14h6M9 17h6"/>',
  building: '<path d="M4 21V9l8-6 8 6v12zM9 21v-6h6v6"/>',
  logout: '<path d="M9 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4M16 8l4 4-4 4M20 12H9"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>',
  moon: '<path d="M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4 3.6-6.5 8-6.5s8 2.5 8 6.5"/>',
  lock: '<rect x="4" y="10" width="16" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3"/>',
  eye: '<path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
  eyeoff: '<path d="M3 3l18 18M10.6 6.1A10 10 0 0 1 12 5c6.4 0 10 7 10 7a17 17 0 0 1-3 3.9M6.6 6.6C3.7 8.4 2 12 2 12s3.6 7 10 7c1.7 0 3.2-.4 4.5-1.1"/>',
  alert: '<path d="M12 3 2 20h20zM12 10v5M12 17.5v.5"/>',
  check: '<circle cx="12" cy="12" r="9"/><path d="M8 12.5l3 3 5-6"/>',
  cap: '<path d="M2 9l10-5 10 5-10 5z"/><path d="M6 11.5V16c0 1.5 3 3 6 3s6-1.5 6-3v-4.5"/>',
  trend: '<path d="M3 17l6-6 4 4 8-8M15 7h6v6"/>',
  menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
  left: '<path d="m15 6-6 6 6 6"/>', right: '<path d="m9 6 6 6-6 6"/>',
  cal: '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4M9 15l2 2 4-4"/>',
  book: '<path d="M4 5a2 2 0 0 1 2-2h13v16H6a2 2 0 0 0-2 2z"/><path d="M4 19V5M8 8h7M8 12h5"/>',
  coins: '<ellipse cx="9" cy="7" rx="6" ry="3"/><path d="M3 7v5c0 1.7 2.7 3 6 3M3 12v5c0 1.7 2.7 3 6 3M21 12c0 1.7-2.7 3-6 3s-6-1.3-6-3 2.7-3 6-3 6 1.3 6 3zM9 17c0 1.7 2.7 3 6 3s6-1.3 6-3v-5"/>'
};
const icon = (n, s = 18) => `<svg class="ic" width="${s}" height="${s}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${IC[n] || ''}</svg>`;

/* tooltip global: cualquier elemento con data-tip (HTML escapado) */
(function () {
  const tip = document.createElement('div'); tip.id = 'tip'; document.body.append(tip);
  document.addEventListener('mousemove', e => {
    const t = e.target.closest && e.target.closest('[data-tip]');
    if (!t) { tip.style.opacity = 0; return; }
    tip.innerHTML = t.dataset.tip; tip.style.opacity = 1;
    const w = tip.offsetWidth; let x = e.clientX + 16; if (x + w > innerWidth - 8) x = e.clientX - w - 16;
    tip.style.left = x + 'px'; tip.style.top = Math.min(e.clientY + 18, innerHeight - tip.offsetHeight - 8) + 'px';
  });
  document.addEventListener('mouseleave', () => { tip.style.opacity = 0; });
})();
const tipRows = (title, rows) => `<b>${h(title)}</b>` + rows.map(r => `<div class="tr"><div>${r.c ? `<i style="background:${r.c}"></i>` : ''}${h(r.k)}</div><span>${h(r.v)}</span></div>`).join('');
const moneyK = v => v >= 1000 ? 'S/ ' + (v / 1000).toLocaleString('es-PE', { maximumFractionDigits: 1 }) + ' k' : 'S/ ' + Math.round(v);
const niceMax = v => { if (v <= 0) return 1; const p = Math.pow(10, Math.floor(Math.log10(v))); const n = v / p; return (n <= 1 ? 1 : n <= 2 ? 2 : n <= 2.5 ? 2.5 : n <= 5 ? 5 : 10) * p; };
const legendRow = items => `<div class="lg-row">${items.map(i => `<span><i style="background:${i.color}"></i>${h(i.name)}</span>`).join('')}</div>`;

/* barras verticales apiladas: rows=[{label, v:[n1,n2,..]}], series=[{name,color}] */
function chartStacked(rows, series, { fmt = money } = {}) {
  const W = 640, H = 250, L = 52, R = 8, T = 12, B = 28, pw = W - L - R, ph = H - T - B;
  const max = niceMax(Math.max(...rows.map(r => r.v.reduce((a, b) => a + b, 0)), 1));
  const band = pw / Math.max(rows.length, 1), bw = Math.min(38, band * 0.58);
  let s = `<svg class="chart" viewBox="0 0 ${W} ${H}" role="img" aria-label="Grafico de barras apiladas por mes">`;
  for (let i = 0; i <= 4; i++) {
    const y = T + ph - ph * i / 4;
    s += `<line class="gl" x1="${L}" x2="${W - R}" y1="${y}" y2="${y}"/><text class="ax" x="${L - 8}" y="${y + 4}" text-anchor="end">${moneyK(max * i / 4)}</text>`;
  }
  rows.forEach((r, i) => {
    const x = L + band * i + (band - bw) / 2; let acc = 0;
    r.v.forEach((val, k) => {
      if (val <= 0) return; const hh = ph * val / max, y = T + ph - ph * acc / max - hh; acc += val;
      s += `<rect class="seg" x="${x}" y="${y}" width="${bw}" height="${Math.max(hh, 1)}" rx="4" fill="${series[k].color}"/>`;
    });
    s += `<text class="ax" x="${L + band * i + band / 2}" y="${H - 8}" text-anchor="middle">${h(r.label)}</text>`;
    s += `<rect class="hit" x="${L + band * i}" y="${T}" width="${band}" height="${ph}" data-tip="${h(tipRows(r.full || r.label, r.v.map((val, k) => ({ k: series[k].name, v: fmt(val), c: series[k].color }))))}"/>`;
  });
  return s + '</svg>' + legendRow(series);
}

/* dona: segs=[{name,value,color}], centro {big,sub} */
function chartDonut(segs, centro, { fmt = money } = {}) {
  const R = 70, C = 2 * Math.PI * R, tot = segs.reduce((a, b) => a + b.value, 0), gap = 2.5;
  let off = 0, arcs = '';
  if (tot > 0) segs.forEach(g => {
    if (g.value <= 0) return; const len = C * g.value / tot, vis = Math.max(len - gap, 0.5);
    arcs += `<circle class="arc" cx="89" cy="89" r="${R}" stroke="${g.color}" stroke-dasharray="${vis} ${C - vis}" stroke-dashoffset="${-off}" transform="rotate(-90 89 89)" data-tip="${h(tipRows(g.name, [{ k: 'Monto', v: fmt(g.value), c: g.color }, { k: 'Participacion', v: (100 * g.value / tot).toFixed(1) + '%' }]))}"/>`;
    off += len;
  });
  else arcs = `<circle class="arc" cx="89" cy="89" r="${R}" stroke="var(--line)"/>`;
  return `<div class="donut-wrap"><svg class="donut" viewBox="0 0 178 178" role="img" aria-label="Grafico de dona">${arcs}
    <text class="big" x="89" y="90">${h(centro.big)}</text><text class="sub" x="89" y="108">${h(centro.sub)}</text></svg>
    <div class="legend">${segs.map(g => `<div class="it"><i style="background:${g.color}"></i><span>${h(g.name)}</span><b>${fmt(g.value)}</b><small>${tot ? Math.round(100 * g.value / tot) : 0}%</small></div>`).join('')}</div></div>`;
}

/* barras horizontales HTML: rows=[{label,sub,value,max,text,color,tip}] */
function chartHBars(rows, { color = 'var(--s1)' } = {}) {
  if (!rows.length) return '<div class="empty">Sin datos todavia</div>';
  const max = Math.max(...rows.map(r => r.max != null ? r.max : r.value), 1);
  return `<div class="hbars">${rows.map(r => `<div class="hb" data-tip="${h(r.tip || tipRows(r.label, [{ k: 'Valor', v: r.text }]))}"><div class="hb-l">${h(r.label)}${r.sub ? `<small>${h(r.sub)}</small>` : ''}</div>
    <div class="hb-t"><i style="width:${Math.min(100, 100 * r.value / max)}%;background:${r.color || color}"></i></div><div class="hb-v">${h(r.text)}</div></div>`).join('')}</div>`;
}

/* ilustracion del banner: pizarra con ABC, bus escolar, libro abierto y manzana (dibujo propio) */
function heroArt() {
  return `<svg viewBox="0 0 440 270" role="img" aria-label="Ilustracion escolar" xmlns="http://www.w3.org/2000/svg">
  <defs><linearGradient id="hb" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffd75e"/><stop offset="1" stop-color="#f0a91c"/></linearGradient>
  <linearGradient id="hv" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1f8a6c"/><stop offset="1" stop-color="#176b55"/></linearGradient></defs>
  <ellipse cx="225" cy="252" rx="200" ry="11" fill="#04142f" opacity=".35"/>
  <g fill="#fff"><path d="M30 60l2 6 6 2-6 2-2 6-2-6-6-2 6-2z" opacity=".8"/><path d="M410 40l3 7 7 3-7 3-3 7-3-7-7-3 7-3z" opacity=".9"/></g>
  <g stroke="#fff" stroke-width="2" fill="none" opacity=".5"><circle cx="300" cy="22" r="6"/><circle cx="18" cy="150" r="4"/></g>
  <g><path d="M92 182l-22 66M178 182l22 66" stroke="#8a5a26" stroke-width="9" stroke-linecap="round"/>
     <rect x="30" y="28" width="230" height="154" rx="12" fill="#c58a45"/><rect x="40" y="38" width="210" height="134" rx="7" fill="url(#hv)"/>
     <text x="62" y="98" font-family="Segoe UI,Arial,sans-serif" font-size="46" font-weight="800" fill="#fff" opacity=".92">A B C</text>
     <text x="62" y="138" font-family="Segoe UI,Arial,sans-serif" font-size="22" font-weight="700" fill="#ffe08a" opacity=".95">2 + 3 = 5</text>
     <path d="M62 152q40 -8 80 0t60 -2" stroke="#fff" stroke-width="2.5" fill="none" opacity=".6" stroke-linecap="round"/>
     <rect x="70" y="182" width="150" height="9" rx="3" fill="#a56d2f"/><rect x="84" y="178" width="20" height="5" rx="2" fill="#fff"/><rect x="110" y="178" width="14" height="5" rx="2" fill="#ff8aa1"/></g>
  <g transform="translate(236 166)"><rect x="0" y="22" width="186" height="64" rx="16" fill="url(#hb)"/><path d="M14 22v-10a12 12 0 0 1 12-12h104a16 16 0 0 1 14 8l18 14z" fill="#f5b82e"/>
     <g fill="#cfe6ff"><rect x="16" y="6" width="28" height="20" rx="4"/><rect x="52" y="6" width="28" height="20" rx="4"/><rect x="88" y="6" width="28" height="20" rx="4"/><path d="M124 6h12l14 20h-26z"/></g>
     <rect x="0" y="52" width="186" height="7" fill="#1b1b1f" opacity=".75"/><rect x="170" y="44" width="16" height="12" rx="3" fill="#fff6c9"/>
     <text x="40" y="49" font-family="Segoe UI,Arial,sans-serif" font-size="12" font-weight="800" fill="#7a4b00">ESCOLAR</text>
     <g><circle cx="44" cy="88" r="15" fill="#1b1b1f"/><circle cx="44" cy="88" r="6" fill="#cfd5df"/><circle cx="144" cy="88" r="15" fill="#1b1b1f"/><circle cx="144" cy="88" r="6" fill="#cfd5df"/></g></g>
  <g transform="translate(300 52) rotate(-6)"><path d="M0 14q36-14 66 4v52q-30-18-66-4z" fill="#fff"/><path d="M132 14q-36-14-66 4v52q30-18 66-4z" fill="#e6eefb"/><path d="M66 18v52" stroke="#9db6e6" stroke-width="2"/>
     <path d="M10 28q24-8 46 4M10 40q24-8 46 4M76 32q22-12 46-4M76 44q22-12 46-4" stroke="#9db6e6" stroke-width="2" fill="none" stroke-linecap="round"/></g>
  <g transform="translate(36 206)"><ellipse cx="18" cy="26" rx="19" ry="17" fill="#ef4a3c"/><ellipse cx="30" cy="26" rx="17" ry="16" fill="#e53a2c"/><path d="M24 10q2-8 8-10" stroke="#6b3d12" stroke-width="3" stroke-linecap="round" fill="none"/><path d="M26 8q10-8 18 0q-8 8-18 0z" fill="#3fbf6a"/></g>
  </svg>`;
}

/* tarjeta KPI con degradado: color = blue|green|amber|red */
function kpi2(color, ic, label, value, chip, text) {
  return `<div class="kpi2 ${color}"><div class="k2-ic">${icon(ic, 20)}</div><div class="k2-l">${h(label)}</div><div class="k2-n">${h(value)}</div><div class="k2-s"><span>${h(chip)}</span>${h(text)}</div></div>`;
}
