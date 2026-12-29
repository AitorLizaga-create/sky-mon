// Portal de Sky-Mon: inicio, descarga, noticias, tutoriales, blog y redes.
// El contenido vive en contenido/entradas.json y contenido/redes.json (se edita sin tocar este archivo).
'use strict';
const REPO = 'AitorLizaga-create/sky-mon';
const APK = 'https://github.com/' + REPO + '/releases/latest/download/SkyMon.apk';
const TIPOS = { noticia: 'Noticia', tutorial: 'Tutorial', blog: 'Blog' };
const SECC = { noticias: 'noticia', tutoriales: 'tutorial', blog: 'blog' };
const MESES = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre'];
const ICON_DL = '<svg viewBox="0 0 16 16" fill="currentColor" aria-hidden="true"><path d="M7 1h2v7h2l-3 4-3-4h2zM2 12h2v1h8v-1h2v3H2z"/></svg>';

let posts = [], redes = [], release = null;
const view = document.getElementById('view');
const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const fecha = f => { const [y, m, d] = String(f).split('-').map(Number); return d + ' de ' + MESES[(m || 1) - 1] + ' de ' + y; };

// ---- texto de las entradas: ## titulos, listas, **negrita**, *cursiva*, [enlace](url), ![imagen](ruta), > nota
function inline(s) {
  return esc(s)
    .replace(/!\[([^\]]*)\]\(([^)\s]+)\)/g, (m, a, u) => '<img src="' + u + '" alt="' + a + '" loading="lazy">')
    .replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, (m, t, u) => '<a href="' + u + '"' + (/^https?:/.test(u) ? ' target="_blank" rel="noopener"' : '') + '>' + t + '</a>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
    .replace(/\*([^*]+)\*/g, '<em>$1</em>');
}
function md(src) {
  const out = []; let list = null, para = [];
  const flush = () => { if (para.length) { out.push('<p>' + inline(para.join(' ')) + '</p>'); para = []; } if (list) { out.push('</' + list + '>'); list = null; } };
  for (const raw of String(src).split('\n')) {
    const l = raw.trim();
    let m;
    if (!l) { flush(); continue; }
    if ((m = l.match(/^(#{2,3})\s+(.*)/))) { flush(); out.push('<h' + m[1].length + '>' + inline(m[2]) + '</h' + m[1].length + '>'); continue; }
    if ((m = l.match(/^>\s?(.*)/))) { flush(); out.push('<blockquote>' + inline(m[1]) + '</blockquote>'); continue; }
    const ul = l.match(/^[-*]\s+(.*)/), ol = l.match(/^\d+[.)]\s+(.*)/);
    if (ul || ol) {
      if (para.length) { out.push('<p>' + inline(para.join(' ')) + '</p>'); para = []; }
      const want = ul ? 'ul' : 'ol';
      if (list !== want) { if (list) out.push('</' + list + '>'); out.push('<' + want + '>'); list = want; }
      out.push('<li>' + inline((ul || ol)[1]) + '</li>');
      continue;
    }
    if (list) { out.push('</' + list + '>'); list = null; }
    para.push(l);
  }
  flush();
  return out.join('');
}

// ---- piezas
const card = p => '<a class="card" href="#/entrada/' + encodeURIComponent(p.id) + '"><span class="tag ' + p.tipo + '">' + TIPOS[p.tipo] + '</span>' +
  '<h3>' + esc(p.titulo) + '</h3><p>' + esc(p.resumen || '') + '</p><time>' + fecha(p.fecha) + '</time></a>';
const de = (tipo, n) => posts.filter(p => p.tipo === tipo).slice(0, n || 999);
const cards = list => list.length ? '<div class="cards">' + list.map(card).join('') + '</div>' : '<p class="empty">Todavía no hay nada por aquí. ¡Vuelve pronto!</p>';
const block = (t, href, list) => '<section class="blk wrap"><div class="h2"><h2>' + t + '</h2>' + (href ? '<a href="' + href + '">Ver todo ▸</a>' : '') + '</div>' + list + '</section>';
const dlBtn = () => '<a class="btn" href="' + APK + '">' + ICON_DL + 'Descargar para Android</a>';
function verText() {
  if (!release) return 'Última versión para Android 8 o superior';
  const a = (release.assets || []).find(x => /\.apk$/i.test(x.name));
  const d = release.published_at ? new Date(release.published_at) : null;
  return esc(release.name || release.tag_name) + (d ? ' · ' + d.getDate() + ' de ' + MESES[d.getMonth()] + ' de ' + d.getFullYear() : '') +
    (a ? ' · ' + (a.size / 1048576).toFixed(1).replace('.', ',') + ' MB' : '');
}

// ---- paginas
function home() {
  const ultimas = de('noticia', 3);
  view.innerHTML =
    '<section class="hero"><div class="hero-in">' +
      '<h1>SKY<span>-</span>MON</h1>' +
      '<p class="lead">Tu Digimon virtual, en el bolsillo. Cuídalo, entrénalo, hazlo digievolucionar y lucha contra tus amigos.</p>' +
      '<div class="cta">' + dlBtn() + '<a class="btn alt" href="#/entrada/instalar-sky-mon">Cómo instalarla</a></div>' +
      '<div class="ver" id="ver">' + verText() + '</div>' +
    '</div><div class="ground" id="ground"></div></section>' +
    '<section class="blk wrap"><div class="feats">' +
      feat('assets/items/meat.png', 'Cuídalo', 'Dale de comer, límpialo, apágale la luz por la noche y cúralo si enferma. Cada error cuenta.') +
      feat('assets/items/egg_00.png', 'Digievoluciona', 'Más de 130 Digimon. Según cómo lo cuides, llegará a uno u otro.') +
      feat('assets/items/digimental_00.png', 'Explora', 'Recorre las zonas del mapa, vence a sus jefes y consigue Digimentals.') +
      feat('assets/items/heart_red.png', 'Lucha online', 'Combates con amigos con un código, fusiones Jogress y chat de Guild.') +
    '</div></section>' +
    block('Últimas novedades', '#/noticias', cards(ultimas)) +
    block('Tutoriales', '#/tutoriales', cards(de('tutorial', 3))) +
    block('Blog', '#/blog', cards(de('blog', 3))) +
    '<section class="blk wrap"><div class="h2"><h2>Redes</h2></div>' + redesHtml() + '</section>';
  walkers();
  loadRelease();
}
const feat = (img, t, p) => '<div class="feat"><img class="ico" src="' + img + '" alt=""><h3>' + t + '</h3><p>' + p + '</p></div>';

function descargar() {
  view.innerHTML =
    '<div class="wrap pagehead"><h1>Descargar</h1><p>Sky-Mon se instala con un archivo APK. Es gratis y se actualiza sola.</p></div>' +
    '<section class="blk wrap" style="padding-top:26px"><div class="dl">' +
      '<div class="box"><h3>Para Android</h3>' + dlBtn() +
        '<dl class="meta"><dt>Versión</dt><dd id="ver">' + (release ? esc(release.name || release.tag_name) : '…') + '</dd>' +
        '<dt>Requisitos</dt><dd>Android 8 o superior</dd><dt>Precio</dt><dd>Gratis</dd></dl>' +
        '<p class="alt-link">Abre esta página desde el móvil para descargarla directamente.</p></div>' +
      '<div class="box"><h3>Cómo instalarla</h3><ol class="steps">' +
        '<li><b>Descarga</b> el archivo SkyMon.apk.</li>' +
        '<li><b>Ábrelo</b> y, si Android lo pide, permite <b>instalar apps desconocidas</b> para tu navegador.</li>' +
        '<li>Pulsa <b>Instalar</b>. Si Play Protect avisa, elige <b>Instalar de todas formas</b>.</li>' +
        '<li><b>Crea tu cuenta</b> con un nombre y una contraseña. ¡Elige tu huevo!</li></ol>' +
        '<a href="#/entrada/instalar-sky-mon">Ver el tutorial completo ▸</a></div>' +
    '</div></section>';
  loadRelease();
}

function lista(sec) {
  const tipo = SECC[sec];
  const titulos = { noticias: ['Noticias', 'Todo lo nuevo de cada actualización.'], tutoriales: ['Tutoriales', 'Guías para sacarle todo el partido a tu Digimon.'], blog: ['Blog', 'Cómo avanza el proyecto, ideas y más.'] }[sec];
  view.innerHTML = '<div class="wrap pagehead"><h1>' + titulos[0] + '</h1><p>' + titulos[1] + '</p></div><section class="blk wrap" style="padding-top:26px">' + cards(de(tipo)) + '</section>';
}

function redesHtml() {
  if (!redes.length) return '<div class="soon"><b>Muy pronto</b>Aquí estarán mis redes para que no te pierdas nada.</div>';
  return '<div class="socials">' + redes.map(r => '<a class="btn alt" href="' + esc(r.url) + '" target="_blank" rel="noopener">' + esc(r.nombre) + '</a>').join('') + '</div>';
}
function redesPage() {
  view.innerHTML = '<div class="wrap pagehead"><h1>Redes</h1><p>Sígueme para enterarte de todo.</p></div><section class="blk wrap" style="padding-top:26px">' + redesHtml() + '</section>';
}

function entrada(id) {
  const p = posts.find(x => x.id === id);
  if (!p) { view.innerHTML = '<div class="post"><a class="back" href="#/">◂ Inicio</a><h1>No encuentro esa página</h1></div>'; return; }
  const sec = Object.keys(SECC).find(k => SECC[k] === p.tipo);
  view.innerHTML = '<article class="post"><a class="back" href="#/' + sec + '">◂ ' + ({ noticias: 'Noticias', tutoriales: 'Tutoriales', blog: 'Blog' }[sec]) + '</a>' +
    '<div style="margin-top:18px"><span class="tag ' + p.tipo + '">' + TIPOS[p.tipo] + '</span></div>' +
    '<h1>' + esc(p.titulo) + '</h1><div class="when">' + fecha(p.fecha) + '</div>' +
    '<div class="prose">' + md(p.cuerpo) + '</div>' +
    (p.tipo === 'tutorial' && p.id === 'instalar-sky-mon' ? '<p style="margin-top:30px">' + dlBtn() + '</p>' : '') +
    '</article>';
  document.title = p.titulo + ' · Sky-Mon';
}

// ---- Digimon andando por la portada (sprites de la app; cada uno anda hacia donde mira)
let walkTimer = 0, spriteIdx = null;
function walkers() {
  clearInterval(walkTimer);
  const g = document.getElementById('ground');
  if (!g || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  if (!spriteIdx) { fetch('assets/sprites/index.json').then(r => r.json()).then(j => { spriteIdx = j; walkers(); }).catch(() => { spriteIdx = {}; walkers(); }); return; }
  const crew = [17, 28, 36, 54, 46];
  const W = () => g.clientWidth;
  const ws = crew.map((id, i) => {
    const e = spriteIdx[id] || {};
    const right = e.src === 'up' || e.face === 'r';                        // hacia donde mira el sprite
    const n = Array.isArray(e.walk) ? e.walk.length : (e.walk || 4);
    const im = new Image(); im.className = 'walker'; im.alt = ''; im.src = 'assets/sprites/' + id + '/walk_0.png';
    g.appendChild(im);
    return { im, id, n, f: i % n, x: W() * (0.08 + i * 0.2), v: (right ? 1 : -1) * (70 + i * 9), t: 0, dur: Array.isArray(e.walk) ? e.walk : null };
  });
  let last = performance.now();
  walkTimer = setInterval(() => {
    const now = performance.now(), dt = Math.min(0.1, (now - last) / 1000); last = now;
    for (const w of ws) {
      w.x += w.v * dt;
      if (w.v > 0 && w.x > W() + 40) w.x = -140 - Math.random() * 160;
      if (w.v < 0 && w.x < -140) w.x = W() + 40 + Math.random() * 160;
      w.im.style.transform = 'translateX(' + Math.round(w.x) + 'px)';
      w.t += dt * 1000;
      const fd = w.dur ? Math.max(40, w.dur[w.f] || 80) : 110;           // la duracion de cada fotograma, como en la app
      if (w.t >= fd) { w.t = 0; w.f = (w.f + 1) % w.n; w.im.src = 'assets/sprites/' + w.id + '/walk_' + w.f + '.png'; }
    }
  }, 33);
}

// ---- version publicada (GitHub)
function loadRelease() {
  if (release) return;
  fetch('https://api.github.com/repos/' + REPO + '/releases/latest').then(r => r.ok ? r.json() : null).then(j => {
    if (!j) return;
    release = j;
    const v = document.getElementById('ver');
    if (v) v.innerHTML = location.hash.startsWith('#/descargar') ? esc(j.name || j.tag_name) : verText();
  }).catch(() => {});
}

// ---- rutas
function route() {
  const h = location.hash.replace(/^#\/?/, '');
  const [sec, arg] = h.split('/');
  document.title = 'Sky-Mon · Tu Digimon virtual';
  for (const a of document.querySelectorAll('#menu a')) a.classList.toggle('on', a.dataset.r === (sec === 'entrada' ? (Object.keys(SECC).find(k => { const p = posts.find(x => x.id === decodeURIComponent(arg || '')); return p && SECC[k] === p.tipo; }) || '') : sec || ''));
  if (sec !== '' && sec !== undefined) clearInterval(walkTimer);
  if (!sec) home();
  else if (sec === 'descargar') descargar();
  else if (SECC[sec]) lista(sec);
  else if (sec === 'redes') redesPage();
  else if (sec === 'entrada') entrada(decodeURIComponent(arg || ''));
  else home();
  window.scrollTo(0, 0);
}

Promise.all([
  fetch('contenido/entradas.json', { cache: 'no-cache' }).then(r => r.json()).catch(() => ({ entradas: [] })),
  fetch('contenido/redes.json', { cache: 'no-cache' }).then(r => r.json()).catch(() => ({ redes: [] })),
]).then(([e, r]) => {
  posts = (e.entradas || []).filter(p => TIPOS[p.tipo]).sort((a, b) => String(b.fecha).localeCompare(String(a.fecha)));
  redes = (r.redes || []).filter(x => x && x.url);
  addEventListener('hashchange', route);
  route();
});
