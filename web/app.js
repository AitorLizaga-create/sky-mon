// Sky-Mon web: interfaz (misma app que la de Android, para iPhone y cualquier navegador)
'use strict';
const $ = s => document.querySelector(s);
const el = (tag, cls, html) => { const e = document.createElement(tag); if (cls) e.className = cls; if (html !== undefined) e.innerHTML = html; return e; };
const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const store = {
  get(k, d) { try { const v = localStorage.getItem('sky.' + k); return v === null ? d : JSON.parse(v); } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem('sky.' + k, JSON.stringify(v)); } catch (e) { } },
  del(k) { try { localStorage.removeItem('sky.' + k); } catch (e) { } },
};
let game = new Pet();
const save = () => { store.set('pet', game.toJson()); store.set('localAt', Date.now()); schedulePush(); cloudSoon(); };

// ------------------------------------------------------------------ sonidos 8 bits
let actx = null;
function play(notes) {
  if (!store.get('sounds', true)) return;
  try {
    actx = actx || new (window.AudioContext || window.webkitAudioContext)();
    let t = actx.currentTime;
    for (const [f, ms] of notes) {
      if (f) {
        const o = actx.createOscillator(), g = actx.createGain();
        o.type = 'square'; o.frequency.value = f; g.gain.value = 0.06;
        g.gain.setValueAtTime(0.06, t + ms / 1000 - 0.005); g.gain.linearRampToValueAtTime(0, t + ms / 1000);
        o.connect(g); g.connect(actx.destination); o.start(t); o.stop(t + ms / 1000);
      }
      t += ms / 1000;
    }
  } catch (e) { }
}
const Sfx = {
  tap: () => play([[1320, 35]]), ok: () => play([[880, 60], [1175, 60], [1568, 110]]), error: () => play([[220, 120], [165, 160]]),
  tab: () => play([[988, 30], [1319, 40]]), fanfare: () => play([[523, 70], [659, 70], [784, 70], [1047, 160]]),
};
const vib = ms => { try { navigator.vibrate && navigator.vibrate(ms); } catch (e) { } };

// ------------------------------------------------------------------ ventanas
const overlay = $('#overlay');
let overlayBusy = false;
function openOverlay(node, dim = true) {
  overlayBusy = true;
  overlay.innerHTML = ''; overlay.appendChild(node);
  overlay.className = 'on' + (dim ? ' dim' : '');
  overlay.onclick = dim ? (e => { if (e.target === overlay) closeOverlay(); }) : null;
}
function closeOverlay() { overlay.innerHTML = ''; overlay.className = ''; overlayBusy = false; stopAnim(); }
let dlgStack = null;
function dialog(title, body, buttons, items) {
  return new Promise(res => {
    const wrap = el('div'); wrap.style.cssText = 'position:fixed;inset:0;z-index:20;display:flex;align-items:center;justify-content:center;padding:20px;background:rgba(0,0,0,.6)';
    const d = el('div', 'dlg');
    d.appendChild(el('h3', '', esc(title)));
    if (body) d.appendChild(typeof body === 'string' ? el('p', '', esc(body)) : body);
    (items || []).forEach((it, i) => { const x = el('div', 'item', esc(it)); x.onclick = () => { Sfx.tap(); done(i); }; d.appendChild(x); });
    const bb = el('div', 'btns');
    (buttons || []).forEach(([label, val, pri]) => { const b = el('button', pri ? 'pri' : '', esc(label)); b.onclick = () => done(val); bb.appendChild(b); });
    if ((buttons || []).length) d.appendChild(bb);
    wrap.appendChild(d);
    wrap.onclick = e => { if (e.target === wrap && !buttons) done(-1); };
    document.body.appendChild(wrap);
    function done(v) { wrap.remove(); res(v); }
  });
}
const menu = (title, items) => dialog(title, null, [['Cancelar', -1]], items);
const ask = (title, msg, yes = 'Sí', no = 'No') => dialog(title, msg, [[no, false], [yes, true, 1]]);

let bannerT = 0;
function say(msg, good) {
  (good ? Sfx.ok : Sfx.error)();
  const b = $('#banner');
  b.textContent = (good ? '✅ ' : '⚠️ ') + msg;
  b.classList.add('on');
  clearTimeout(bannerT); bannerT = setTimeout(() => b.classList.remove('on'), 2000);
}

// ------------------------------------------------------------------ dibujo pixelado
function drawIcon(cv, rows, color) {
  const c = cv.getContext('2d'); cv.width = 16; cv.height = 16;
  c.clearRect(0, 0, 16, 16); c.fillStyle = color;
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) if ((rows[y] >> (15 - x)) & 1) c.fillRect(x, y, 1, 1);
}
const HEART = ['.##...##.', '####.####', '#########', '#########', '.#######.', '..#####..', '...###...', '....#....'];
const MINI_HEART = ['.##.##.', '#######', '#######', '.#####.', '..###..', '...#...'];
function pixHeart(c, pat, x, y, cell, color, shine) {
  for (let yy = 0; yy < pat.length; yy++) for (let xx = 0; xx < pat[yy].length; xx++) {
    if (pat[yy][xx] !== '#') continue;
    c.fillStyle = shine && yy === 1 && xx === 1 ? '#fff' : color;
    c.fillRect(x + xx * cell, y + yy * cell, cell + 0.5, cell + 0.5);
  }
}
function fitCanvas(cv) {
  const r = cv.getBoundingClientRect(), dpr = Math.min(3, window.devicePixelRatio || 1);
  const w = Math.round(r.width * dpr), h = Math.round(r.height * dpr);
  if (cv.width !== w || cv.height !== h) { cv.width = w; cv.height = h; }
  const c = cv.getContext('2d'); c.imageSmoothingEnabled = false;
  return [c, w, h, dpr];
}
function drawImg(c, im, x, y, w, h, flip) {
  if (!im) return;
  c.save();
  if (flip) { c.translate(x + w, y); c.scale(-1, 1); c.drawImage(im, 0, 0, w, h); }
  else c.drawImage(im, x, y, w, h);
  c.restore();
}
function cover(c, im, w, h) {
  if (!im) return;
  const sc = Math.max(w / im.width, h / im.height), bw = im.width * sc, bh = im.height * sc;
  c.drawImage(im, (w - bw) / 2, (h - bh) / 2, bw, bh);
}

// ------------------------------------------------------------------ escena de casa
const scene = { walkX: 0.45, dir: 1, pauseUntil: 0, reaction: null, item: null, rStart: 0, rUntil: 0, hearts: [], bubble: null, bubbleUntil: 0, petRect: [0, 0, 0, 0], pets: 0, last: 0 };
function react(anim, item, ms) {
  const now = performance.now();
  Object.assign(scene, { reaction: anim, item, rStart: now, rUntil: now + ms });
  if (item) scene.walkX = 0.62;
}
function makeBubble(text) {
  const lines = []; let cur = '';
  for (const w of text.split(' ')) { if (cur && (cur + ' ' + w).length > 22) { lines.push(cur); cur = ''; } cur = cur ? cur + ' ' + w : w; }
  if (cur) lines.push(cur);
  const m = document.createElement('canvas').getContext('2d'); m.font = '8px SkyMonPixel, monospace';
  const maxW = Math.max(...lines.map(l => Math.ceil(m.measureText(l).width)));
  const lh = 9, bw = maxW + 8, bh = lines.length * lh + 6;
  const cv = document.createElement('canvas'); cv.width = bw; cv.height = bh + 4;
  const c = cv.getContext('2d');
  c.fillStyle = '#10182B'; c.fillRect(1, 0, bw - 2, bh); c.fillRect(0, 1, bw, bh - 2);
  c.fillStyle = '#fff'; c.fillRect(2, 1, bw - 4, bh - 2); c.fillRect(1, 2, bw - 2, bh - 4);
  c.fillStyle = '#10182B'; c.fillRect(bw / 2 - 2 | 0, bh - 1, 4, 2); c.fillRect(bw / 2 - 1 | 0, bh + 1, 2, 2);
  c.fillStyle = '#fff'; c.fillRect(bw / 2 - 1 | 0, bh - 1, 2, 2);
  c.font = '8px SkyMonPixel, monospace'; c.fillStyle = '#10182B'; c.textBaseline = 'alphabetic';
  // texto sin suavizar: se dibuja y luego se umbraliza el alfa para que quede pixelado
  lines.forEach((l, i) => c.fillText(l, 4, 3 + (i + 1) * lh - 2));
  const d = c.getImageData(0, 0, cv.width, cv.height);
  for (let i = 0; i < d.data.length; i += 4) {
    const dark = d.data[i] < 140;
    if (d.data[i + 3] > 0) { d.data[i + 3] = 255; const v = dark ? [16, 24, 43] : [255, 255, 255]; d.data[i] = v[0]; d.data[i + 1] = v[1]; d.data[i + 2] = v[2]; }
  }
  c.putImageData(d, 0, 0);
  scene.bubble = cv; scene.bubbleUntil = performance.now() + 4500;
}
function loreLine() {
  if (Math.random() < 1 / 3) { const ex = D.lore.extra; return ex[rnd(ex.length)]; }
  return D.lore.lore[game.id] || '...';
}
const sceneCv = $('#scene');
sceneCv.addEventListener('pointerdown', e => {
  if (!game.hasPet() || game.dead) return;
  const r = sceneCv.getBoundingClientRect(), dpr = sceneCv.width / r.width;
  const x = (e.clientX - r.left) * dpr, y = (e.clientY - r.top) * dpr, [l, t, rr, b] = scene.petRect, pad = 20 * dpr;
  if (x < l - pad || x > rr + pad || y < t - pad || y > b + pad) return;
  const now = performance.now();
  if (game.isAsleep()) { makeBubble('Zzz... (está durmiendo)'); return; }
  for (let i = 0; i < 3; i++) scene.hearts.push([x + (Math.random() - 0.5) * (rr - l) * 0.6, t + (b - t) * 0.3, now + i * 120]);
  scene.pauseUntil = now + 1800; Sfx.tap(); vib(15);
  scene.pets++;
  if (now > scene.bubbleUntil && (scene.pets === 1 || Math.random() < 0.3)) makeBubble(loreLine());
});
function bubble(c, x, y, s, color, now, h) {
  const r = h * 0.06, yy = y - r - Math.abs(Math.sin(now / 200)) * r * 0.3;
  c.fillStyle = '#fff'; c.beginPath(); c.arc(x, yy, r, 0, 7); c.fill();
  c.beginPath(); c.moveTo(x - r * .3, yy + r * .8); c.lineTo(x - r * .6, yy + r * 1.5); c.lineTo(x + r * .2, yy + r * .9); c.fill();
  c.fillStyle = color; c.font = (s.length > 1 ? r * .75 : r * 1.4) + 'px SkyMonPixel, system-ui'; c.textAlign = 'center'; c.textBaseline = 'middle';
  c.fillText(s, x, yy + 1);
}
function zz(c, x, y, now, h) {
  c.fillStyle = '#fff'; c.textAlign = 'center';
  for (let i = 0; i < 3; i++) {
    const ph = (now / 1600 + i / 3) % 1;
    c.globalAlpha = 1 - ph; c.font = h * (0.05 + 0.02 * i) + 'px SkyMonPixel, system-ui';
    c.fillText('z', x + ph * 40, y - ph * h * 0.15);
  }
  c.globalAlpha = 1;
}
function drawScene(now) {
  const [c, w, h] = fitCanvas(sceneCv);
  const dt = Math.min(100, now - (scene.last || now)); scene.last = now;
  c.fillStyle = '#1E2A44'; c.fillRect(0, 0, w, h);
  cover(c, img('bg/home_' + pad2(((game.homeBg % 5) + 5) % 5) + '.png'), w, h);
  const ground = h * 0.86, poop = img('items/poop.png'), ps = Math.max(1, Math.round(h * 0.12 / 16));
  for (let i = 0; i < Math.min(game.poops, 6) && poop; i++) {
    const x = w - (i + 1) * (16 * ps + 6) - 8, wob = Math.sin(now / 300 + i) * 2;
    c.drawImage(poop, x, ground - 16 * ps + wob, 16 * ps, 16 * ps);
  }
  const reacting = scene.reaction && now < scene.rUntil, asleep = game.isAsleep(), dead = !!game.dead;
  let anim = dead ? 'idle' : reacting ? scene.reaction : asleep ? 'sleep' : now > scene.pauseUntil ? 'walk' : 'idle';
  if (!reacting && !asleep && !dead && now > scene.pauseUntil) {
    scene.walkX += scene.dir * dt / 1000 * 0.06;
    if (scene.walkX < 0.25) { scene.walkX = 0.25; scene.dir = 1; }
    if (scene.walkX > 0.62) { scene.walkX = 0.62; scene.dir = -1; }
    if (rnd(350) === 0) { scene.pauseUntil = now + 1200 + rnd(2500); if (Math.random() < .5) scene.dir = -scene.dir; }
  }
  const b = game.hasPet() ? frame(game.id, anim, now) : null;
  const cx = w * scene.walkX, bottom = ground + h * 0.02;
  if (b) {
    const pl = place(game.id, b, cx, bottom, h * 0.30 * stageSize(game.id)), sc = pl.sc;
    const bw = (pl.body[2] - pl.body[0]) * 1.2, bh = (pl.body[3] - pl.body[1]) * 1.1;
    c.fillStyle = 'rgba(0,0,0,.2)'; c.beginPath(); c.ellipse(cx, bottom, bw * .33, bh * .05, 0, 0, 7); c.fill();
    if (dead) c.filter = 'grayscale(1) opacity(.8)';
    drawPlaced(c, b, pl, cx, (reacting ? false : scene.dir > 0) !== facesRight(game.id));
    c.filter = 'none';
    scene.petRect = [cx - bw * .4, bottom - bh * .9, cx + bw * .4, bottom];
    const head = bottom - bh;
    if (reacting && scene.item) {
      const it = img('items/' + scene.item + '.png');
      if (it) {
        const f = (now - scene.rStart) / (scene.rUntil - scene.rStart), isz = Math.max(1, Math.round(h * .13 / Math.max(it.width, it.height)));
        const iw = it.width * isz, ih = it.height * isz, ix = Math.max(6, cx - bw * .42 - iw), iy = Math.min(bottom - bh * .5, h * .1 + f * 3 * h * .4);
        const bites = f * 3 | 0;
        if (bites < 3) { c.save(); c.beginPath(); c.rect(ix, iy - ih, iw * (1 - bites / 3), ih); c.clip(); c.drawImage(it, ix, iy - ih, iw, ih); c.restore(); }
      }
    }
    if (!dead && game.calling && game.calling !== 3) bubble(c, cx + bw * .35, head, '!', '#E53935', now, h);
    if (game.calling === 3 && !asleep) bubble(c, cx + bw * .35, head, 'Zz?', '#3949AB', now, h);
    if (asleep) zz(c, cx + bw * .3, head, now, h);
    if (game.sick) bubble(c, cx - bw * .45, head, '+', '#2E7D32', now, h);
    if (dead) bubble(c, cx, head, 'RIP', '#555', 0, h);
  }
  const hc = Math.max(2, Math.round(h / 70));
  scene.hearts = scene.hearts.filter((hh, i) => {
    const f = (now - hh[2]) / 1300;
    if (f < 0) return true;
    if (f > 1) return false;
    c.globalAlpha = 1 - f;
    pixHeart(c, MINI_HEART, hh[0] + Math.sin(f * 9 + i) * hc * 2, hh[1] - f * h * .35, hc, '#FF4D7A', true);
    c.globalAlpha = 1;
    return true;
  });
  if (scene.bubble && now < scene.bubbleUntil && game.hasPet()) {
    const bb = scene.bubble, sc = Math.max(2, Math.floor(Math.min(w * .92 / bb.width, h * .45 / bb.height)));
    const bw2 = bb.width * sc, bh2 = bb.height * sc, mid = (scene.petRect[0] + scene.petRect[2]) / 2;
    c.drawImage(bb, Math.max(4, Math.min(w - bw2 - 4, mid - bw2 / 2)), Math.max(4, scene.petRect[1] - bh2), bw2, bh2);
  }
  if (!game.lightsOn) { c.fillStyle = 'rgba(5,8,26,.69)'; c.fillRect(0, 0, w, h); if (asleep) zz(c, cx + h * .1, h * .45, now, h); }
}

// ------------------------------------------------------------------ estadisticas
function drawStats() {
  const cv = $('#stats'), [c, w, h, dpr] = fitCanvas(cv), d = dpr;
  c.clearRect(0, 0, w, h);
  c.fillStyle = '#1E2A44'; c.beginPath(); c.roundRect(2 * d, 6 * d, w - 4 * d, h - 12 * d, 22 * d); c.fill();
  if (!game.hasPet()) return;
  const rows = [[game.hunger, 4, '#FF9F1C', '#2C3650'], [game.strength, 4, '#FF3B5C', '#2C3650'], [game.effort || 0, 4, '#3D9BFF', '#2C3650'],
    [Math.min(game.careMistakes, 10), 10, '#AB47BC', '#3B2A4A'], [Math.min(game.training / 10 | 0, 20), 20, '#42A5F5', '#243A55']];
  const names = ['Hambre', 'Fuerza', 'Esfuerzo', 'Errores ' + game.careMistakes, 'Entr. ' + G.trainingText(game.training)];
  c.textBaseline = 'alphabetic'; c.textAlign = 'left';
  for (let r = 0; r < 5; r++) {
    const y = (34 + r * 38) * d;
    c.fillStyle = '#fff'; c.font = 15 * d + 'px SkyMonPixel, system-ui'; c.fillText(names[r], 18 * d, y + 6 * d);
    if (r < 3) { for (let i = 0; i < 4; i++) pixHeart(c, HEART, 120 * d + i * 40 * d, y - 12 * d, 3 * d, i < rows[r][0] ? rows[r][2] : rows[r][3], i < rows[r][0]); continue; }
    const max = rows[r][1], x0 = 120 * d, x1 = w - 20 * d, gap = (max > 10 ? 2 : 5) * d, seg = (x1 - x0 - gap * (max - 1)) / max;
    for (let i = 0; i < max; i++) { c.fillStyle = i < rows[r][0] ? rows[r][2] : rows[r][3]; c.beginPath(); c.roundRect(x0 + i * (seg + gap), y - 10 * d, seg, 20 * d, 6 * d); c.fill(); }
  }
  const tn = G.TIER_NAME[G.tier(game.id)], pct = game.battlesTotal ? game.winsTotal * 100 / game.battlesTotal | 0 : 0;
  c.font = 13 * d + 'px SkyMonPixel, system-ui';
  c.fillStyle = '#FFE066'; c.fillText('⚡ Poder ' + game.power() + (tn ? '  (' + tn + ')' : '') + '  ·  Nv ' + Math.min(game.level, game.levelCap()) + '/' + game.levelCap(), 18 * d, h - 68 * d);
  c.fillStyle = '#9FB3D9';
  c.fillText((game.atLevelCap() ? 'Nivel máximo de su etapa' : 'Exp ' + game.xp + ' / ' + game.xpForNext()) + '  ·  ' + game.weight + ' g  ·  ' + game.age + ' días', 18 * d, h - 46 * d);
  c.fillText('Combates ' + game.battlesTotal + ' (' + pct + '% victorias)  ·  ' + STAGES[game.st()], 18 * d, h - 24 * d);
}

function refreshHead() {
  if (!game.hasPet()) { $('#headName').textContent = 'Elige un huevo'; $('#headEvo').textContent = ''; return; }
  $('#headName').textContent = dname(game.id);
  const rem = game.evolutionRemaining();
  let evo;
  if (game.dead) evo = 'Ha muerto…';
  else if (rem < 0) evo = '✨ Forma final';
  else if (rem === 0) evo = '✨ ¡Va a digievolucionar!';
  else { const m = rem / 60 | 0, dd = m / 1440 | 0, hh = (m % 1440) / 60 | 0; evo = '⏳ Digievoluciona en ' + (dd ? dd + ' d ' : '') + (hh || dd ? hh + ' h ' : '') + m % 60 + ' min'; }
  if (game.frozen) evo = '❄ Congelado: el tiempo no corre';
  else if (game.calling === 1) evo = '❗ Tiene hambre';
  else if (game.calling === 2) evo = '❗ Le falta fuerza';
  else if (game.calling === 3) evo = '💤 Tiene sueño: apaga la luz';
  $('#headEvo').textContent = evo;
}

// ------------------------------------------------------------------ botonera
const BUTTONS = [['status', 'Estado', () => showStatus()], ['food', 'Comer', () => doFood()], ['train', 'Entrena', () => doTrain()],
  ['battle', 'Pelear', () => doBattleMenu()], ['clean', 'Limpiar', () => doClean()], ['light', 'Luz', () => doLight()], ['heal', 'Curar', () => doHeal()],
  ['album', 'Álbum', () => select(3)], ['online', 'Online', () => doOnline()], ['alert', 'Aviso', () => doAlert()]];
let alertBtn = null;
for (const [icon, label, fn] of BUTTONS) {
  const b = el('div', 'pbtn'), cv = el('canvas');
  drawIcon(cv, ICONS[icon], '#fff');
  b.appendChild(cv); b.appendChild(el('span', '', label));
  const on = () => { b.classList.add('on'); drawIcon(cv, ICONS[icon], '#3D9BFF'); };
  const off = () => { b.classList.remove('on'); drawIcon(cv, ICONS[icon], '#fff'); };
  b.addEventListener('pointerdown', on);
  b.addEventListener('pointerleave', off);
  b.addEventListener('pointerup', () => { setTimeout(off, 180); vib(10); Sfx.tap(); fn(); });
  if (icon === 'alert') alertBtn = b;
  $('#buttons').appendChild(b);
}

function alive() { if (!game.hasPet() || game.dead) { say('Primero elige un huevo', false); return false; } return true; }
async function doFood() {
  if (!alive()) return;
  const i = await menu('Comer', ['🍖 Carne (llena el hambre)', '💊 Vitamina (llena la fuerza)']);
  if (i === 0) { if (game.feedMeat()) { react('eat', 'meat', 2400); say('¡Ñam ñam!', true); } else say(game.isAsleep() ? 'Está durmiendo' : 'Está lleno', false); }
  if (i === 1) { if (game.feedProtein()) { react('eat', 'protein', 2400); say('+ fuerza', true); } else say(game.isAsleep() ? 'Está durmiendo' : 'Tiene la fuerza al máximo', false); }
  save();
}
function doHeal() { if (!alive()) return; if (game.heal()) { react('eat', 'medicine', 2000); say('¡Curado!', true); } else say('No está enfermo', false); save(); }
function doLight() { if (!alive()) return; game.toggleLight(); say(game.lightsOn ? 'Luz encendida' : 'Luz apagada: a dormir', true); save(); }
function doClean() { if (!alive()) return; if (!game.poops) { say('No hay cacas', false); return; } game.clean(); react('win', null, 1200); say('¡Limpio!', true); save(); }
function doAlert() {
  if (!game.hasPet()) { say('Elige un huevo', false); return; }
  let m = null;
  if (game.dead) m = 'Ha muerto…';
  else if (game.calling === 1) m = 'Tiene hambre: dale carne';
  else if (game.calling === 2) m = 'Le falta fuerza: vitamina o entrena';
  else if (game.calling === 3) m = 'Tiene sueño: apaga la luz';
  else if (game.sick) m = 'Está enfermo: cúralo';
  else if (game.poops >= 4) m = 'Hay muchas cacas: limpia';
  if (m) say(m, false); else say('Todo bien, no necesita nada', true);
}

// ------------------------------------------------------------------ animaciones a pantalla completa
let animId = 0;
function stopAnim() { cancelAnimationFrame(animId); animId = 0; }
function runAnim(cv, draw) {
  stopAnim();
  const loop = t => { if (!cv.isConnected) return; if (draw(t) !== false) animId = requestAnimationFrame(loop); };
  animId = requestAnimationFrame(loop);
}

// ---- entrenamiento
const LAYOUT = [[4, 3, 3, 2, 2, 2, 1, 1], [1, 2, 3, 4, 3, 2, 1, 1], [1, 1, 2, 2, 2, 3, 3, 4], [2, 1, 3, 1, 4, 1, 2, 3], [1, 3, 1, 2, 1, 4, 1, 2]];
const TCOL = [0, '#3B7BFF', '#2EC27E', '#FFC93C', '#FF5A3C'], DOTC = ['#FF5A3C', '#FF8A2B', '#FFC93C', '#8BE04F', '#2EC27E', '#2DB6FF', '#3B7BFF', '#A05BFF'];
function doTrain() {
  if (!alive()) return;
  if (game.isAsleep()) { say('Está durmiendo', false); return; }
  if (game.stage() === 0) { say('Es muy pequeño para entrenar', false); return; }
  const st = game.stage(), L = LAYOUT[st < 2 ? 0 : st > 5 ? 4 : st - 1];
  const cv = el('canvas'); cv.style.cssText = 'width:100%;max-width:460px;height:380px;border-radius:24px';
  let phase = 0, dots = 0, chosen = -1, t0 = performance.now();
  // numero de X al azar (3, 4, 2, 1, 7...), sin repetir el mismo dos veces seguidas
  let lastSlot = -1, curN = 1;
  const curDots = now => { const sl = (now - t0) / 170 | 0; if (sl !== lastSlot) { lastSlot = sl; let v; do v = 1 + Math.floor(Math.random() * 8); while (v === curN); curN = v; } return curN; };
  const marker = now => { const pass = 450 + dots * 130, tt = (now - t0) % (2 * pass); return Math.min(.999, tt < pass ? tt / pass : (2 * pass - tt) / pass); };
  cv.onpointerdown = () => {
    const now = performance.now();
    if (phase === 0) { dots = curDots(now); phase = 1; t0 = now; Sfx.tap(); }
    else if (phase === 1) {
      chosen = Math.min(L.length - 1, marker(now) * L.length | 0); phase = 2; t0 = now;
      const power = L[chosen];
      (power === 4 ? Sfx.fanfare : Sfx.tap)();
      setTimeout(() => {
        closeOverlay();
        game.addTraining(power);
        react(power >= 3 ? 'win' : 'attack', null, 1500);
        const txt = ['', 'Flojo… +0,2', 'Regular +0,4', '¡Bien! +0,6', '¡PERFECTO! +1'];
        say(txt[power] + '  (entrenos ' + G.trainingText(game.training) + ')', power >= 2);
        save();
      }, 1200);
    }
  };
  openOverlay(cv, true);
  runAnim(cv, now => {
    const [c, w, h, d] = fitCanvas(cv);
    c.fillStyle = 'rgba(16,24,40,.95)'; c.fillRect(0, 0, w, h);
    c.fillStyle = '#fff'; c.textAlign = 'center'; c.font = 20 * d + 'px SkyMonPixel, system-ui';
    if (phase === 0) {
      const n = curDots(now), cx = w / 2, cy = h / 2 + 10 * d, r = Math.min(w, h) * .28;
      c.fillText('Velocidad: toca para fijarla', w / 2, 40 * d);
      for (let i = 0; i < 8; i++) {
        const a = -Math.PI / 2 + i * Math.PI / 4, x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r;
        c.fillStyle = i < n ? DOTC[i] : '#2A3550';
        const cell = 6 * d;                                   // X en pixel art de 5x5
        for (let k = 0; k < 5; k++) { c.fillRect(x + (k - 2.5) * cell, y + (k - 2.5) * cell, cell, cell); c.fillRect(x + (1.5 - k) * cell, y + (k - 2.5) * cell, cell, cell); }
      }
      c.fillStyle = '#fff'; c.font = 44 * d + 'px SkyMonPixel, system-ui'; c.fillText(n, cx, cy + 16 * d);
      c.font = 13 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#9FB3D9'; c.fillText('más X = flecha más lenta', w / 2, h - 18 * d);
      return;
    }
    const res = ['', 'Flojo…', 'Regular', '¡Bien! +fuerza', '¡PERFECTO! ++fuerza'];
    c.fillText(phase === 1 ? '¡Toca para golpear!' : res[L[chosen]], w / 2, 40 * d);
    const b = frame(game.id, phase === 2 ? 'attack' : 'idle', now);
    if (b) drawPlaced(c, b, place(game.id, b, 60 * d, 124 * d, 64 * d), 60 * d, facesRight(game.id));
    const x0 = 20 * d, x1 = w - 20 * d, base = h - 24 * d, maxH = h - 170 * d, cw = (x1 - x0) / L.length, cur = marker(now) * L.length | 0;
    for (let i = 0; i < L.length; i++) {
      const ch = maxH * L[i] / 4, lit = phase === 2 ? i === chosen : i === cur;
      c.fillStyle = lit ? '#fff' : TCOL[L[i]]; c.beginPath(); c.roundRect(x0 + i * cw + 4 * d, base - ch, cw - 8 * d, ch, 8 * d); c.fill();
    }
    if (phase === 1) {
      const mx = x0 + (x1 - x0) * marker(now), ay = base - maxH - 30 * d;
      c.fillStyle = '#FFE066'; c.beginPath(); c.moveTo(mx - 14 * d, ay); c.lineTo(mx + 14 * d, ay); c.lineTo(mx, ay + 20 * d); c.fill();
    }
  });
}

// ---- java.util.Random, para que un combate online se vea igual en Android y en la web
class JRandom {
  constructor(seed) { this.s = (BigInt(seed) ^ 0x5DEECE66Dn) & ((1n << 48n) - 1n); }
  next(bits) { this.s = (this.s * 0x5DEECE66Dn + 0xBn) & ((1n << 48n) - 1n); let v = Number(this.s >> BigInt(48 - bits)); if (bits === 32 && v >= 2 ** 31) v -= 2 ** 32; return v; }
  nextInt(bound) {
    if ((bound & -bound) === bound) return Number((BigInt(bound) * BigInt(this.next(31))) >> 31n);
    let bits, val;
    do { bits = this.next(31); val = bits % bound; } while (bits - val + (bound - 1) > 2147483647);
    return val;
  }
}
// ---- combate
function battle(me, enemy, win, bg, title, lvMe, lvEn, r1, r2, seed = -1, guest = false) {
  return new Promise(resolve => {
    const STEP = 1300, meSt = digi(me) ? digi(me).stage : 0, enSt = digi(enemy) ? digi(enemy).stage : 0;
    const hit = [], dmg = []; let steps = 0;
    const r = seed >= 0 ? new JRandom(seed) : { nextInt: n => rnd(n) };
    (function plan(w, mS, eS) {
      for (let tries = 0; tries < 400; tries++) {
        let hpMe = 100, hpEn = 100; steps = 0;
        for (let i = 0; i < 8; i++) {
          const mine = i % 2 === 0, good = mine === w ? 75 : 45;
          hit[steps] = r.nextInt(100) < good ? 1 : 0;
          dmg[steps] = hit[steps] ? 14 + r.nextInt(17) + (mine ? mS : eS) : 0;
          if (mine) hpEn -= dmg[steps]; else hpMe -= dmg[steps];
          steps++;
          if (hpMe <= 0 || hpEn <= 0) break;
        }
        if (w ? (hpEn <= 0 || (hpMe > 0 && hpMe > hpEn)) : (hpMe <= 0 || (hpEn > 0 && hpEn > hpMe))) return;
      }
      steps = 8; for (let i = 0; i < 8; i++) { const ok = (i % 2 === 0) === w; hit[i] = ok ? 1 : 0; dmg[i] = ok ? 20 : 0; }
    })(guest ? !win : win, guest ? enSt : meSt, guest ? meSt : enSt);
    const hpAfter = n => { let a = 100, b = 100; for (let i = 0; i < n && i < steps; i++) { if ((i % 2 === 0) !== guest) b -= dmg[i]; else a -= dmg[i]; } return [Math.max(0, a), Math.max(0, b)]; };
    const cv = el('canvas', 'full');
    let phase = 0, t0 = performance.now(), finished = false;
    const finish = () => { if (finished) return; finished = true; closeOverlay(); resolve(); };
    cv.onpointerdown = () => { if (phase < 2) { phase = 2; t0 = performance.now(); Sfx.ok(); } else finish(); };
    openOverlay(cv, false);
    const hpBar = (c, x, y, w, hp, right, d) => {
      c.fillStyle = '#fff'; c.beginPath(); c.roundRect(x - 2, y - 2, w + 4, 14 * d + 4, 8 * d); c.fill();
      c.fillStyle = '#2A3550'; c.beginPath(); c.roundRect(x, y, w, 14 * d, 7 * d); c.fill();
      c.fillStyle = hp > 50 ? '#2EC27E' : hp > 25 ? '#FFC93C' : '#FF5A3C';
      const fw = w * hp / 100; if (fw > 0) { c.beginPath(); c.roundRect(right ? x + w - fw : x, y, fw, 14 * d, 7 * d); c.fill(); }
    };
    const on = (ic, x, y) => x >= 0 && y >= 0 && x < 16 && y < 16 && ((ic[y] >> (15 - x)) & 1);
    const drawAttack = (c, id, cx, cy, sc, mirror) => {
      const da = D.atk.digi[id]; if (!da) return;
      const ic = D.atk.icons[da[0]], col = D.atk.colors[da[1]], x0 = cx - 8 * sc, y0 = cy - 8 * sc;
      for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
        if (!on(ic, x, y)) continue;
        c.fillStyle = (!on(ic, x - 1, y) || !on(ic, x + 1, y) || !on(ic, x, y - 1) || !on(ic, x, y + 1)) ? col[0]
          : (!on(ic, x - 1, y - 1) || !on(ic, x - 2, y) || !on(ic, x, y - 2)) ? col[2] : col[1];
        const dx = mirror ? 15 - x : x; c.fillRect(x0 + dx * sc, y0 + y * sc, sc + .5, sc + .5);
      }
    };
    const digiDraw = (c, id, anim, cx, ground, h, stg, mirror, flash, now) => {
      const b = frame(id, anim, now); if (!b) return;
      if (flash) c.filter = 'brightness(0) invert(1)';
      drawPlaced(c, b, place(id, b, cx, ground, h * 0.29 * stageSize(id)), cx, mirror !== facesRight(id));
      c.filter = 'none';
    };
    runAnim(cv, now => {
      const [c, w, h, d] = fitCanvas(cv);
      let el2 = now - t0;
      if (phase === 0 && el2 > 1500) { phase = 1; t0 = now; el2 = 0; }
      if (phase === 1 && el2 > steps * STEP + 400) { phase = 2; t0 = now; el2 = 0; (win ? Sfx.fanfare : Sfx.error)(); }
      if (phase === 2 && el2 > 5000) { finish(); return false; }
      c.fillStyle = '#101828'; c.fillRect(0, 0, w, h); cover(c, bg, w, h);
      const step = phase === 1 ? el2 / STEP | 0 : phase === 2 ? steps : 0, sub = el2 % STEP, active = phase === 1 && step < steps;
      const mineTurn = (step % 2 === 0) !== guest, impact = active && sub >= 650 && sub < 1050;
      const hp = hpAfter(step + (active && sub >= 650 ? 1 : 0));
      const flashMe = impact && hit[step] && !mineTurn && (sub / 80 | 0) % 2, flashEn = impact && hit[step] && mineTurn && (sub / 80 | 0) % 2;
      const ground = h * .86;
      const aMe = phase === 2 ? (win ? 'win' : 'idle') : active && mineTurn && sub < 650 ? 'attack' : 'idle';
      const aEn = phase === 2 ? (win ? 'idle' : 'win') : active && !mineTurn && sub < 650 ? 'attack' : 'idle';
      digiDraw(c, me, aMe, w * .27, ground, h, meSt, true, flashMe, now);
      digiDraw(c, enemy, aEn, w * .73, ground, h, enSt, false, flashEn, now);
      c.fillStyle = 'rgba(16,24,40,.8)'; c.fillRect(0, 0, w, 86 * d);
      c.textAlign = 'center'; c.font = 20 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = phase === 2 ? (win ? '#FFE066' : '#FF6B6B') : '#fff';
      c.fillText(phase === 0 ? title : phase === 1 ? 'Ronda ' + Math.min(4, (step / 2 | 0) + 1) + '/4' : win ? '¡Has ganado!' : 'Has perdido…', w / 2, 32 * d);
      hpBar(c, 16 * d, 50 * d, w / 2 - 24 * d, hp[0], false, d); hpBar(c, w / 2 + 8 * d, 50 * d, w / 2 - 24 * d, hp[1], true, d);
      c.font = 12 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#fff';
      c.textAlign = 'left'; c.fillText(dname(me) + '  ⚡' + G.power(me, lvMe), 16 * d, 80 * d);
      c.textAlign = 'right'; c.fillText('⚡' + G.power(enemy, lvEn) + '  ' + dname(enemy), w - 16 * d, 80 * d);
      c.textAlign = 'center';
      if (active && sub < 650) {
        const who = mineTurn ? me : enemy, st = mineTurn ? meSt : enSt, fromX = mineTurn ? w * .36 : w * .64;
        let toX = mineTurn ? w * .73 : w * .27; if (!hit[step]) toX += mineTurn ? w * .3 : -w * .3;
        drawAttack(c, who, fromX + (toX - fromX) * sub / 650, ground - h * .2 - (hit[step] ? 0 : h * .15 * sub / 650), (2.2 + st * .5) * d, !mineTurn);
      }
      if (impact) { c.font = 26 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = hit[step] ? '#FF5252' : '#fff'; c.fillText(hit[step] ? '-' + dmg[step] : 'Fallo', mineTurn ? w * .73 : w * .27, h * .4); }
      if (phase === 2) {
        if (hp[0] === 0 || hp[1] === 0) { c.font = 34 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#FFE066'; c.fillText('KO', hp[1] === 0 ? w * .73 : w * .27, h * .4); }
        c.fillStyle = 'rgba(16,24,40,.8)'; c.fillRect(0, h - 70 * d, w, 70 * d);
        c.font = 18 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#FFE066'; c.fillText(r1, w / 2, h - 42 * d);
        c.font = 14 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#fff'; c.fillText(r2, w / 2, h - 18 * d);
      }
    });
  });
}
// ---- eclosion y digievolucion
function fx(kind, from, to, egg, title) {
  return new Promise(resolve => {
    const cv = el('canvas', 'full'), t0 = performance.now();
    let done = false;
    const finish = () => { if (!done) { done = true; closeOverlay(); resolve(); } };
    cv.onpointerdown = () => { if (performance.now() - t0 > 2500) finish(); };
    openOverlay(cv, false);
    const centered = (c, im, cx, cy, th, white) => {
      if (!im) return;
      const sc = Math.max(1, Math.round(th / im.height)), bw = im.width * sc, bh = im.height * sc;
      if (white) c.filter = 'brightness(0) invert(1)';
      c.drawImage(im, cx - bw / 2, cy - bh / 2, bw, bh); c.filter = 'none';
    };
    runAnim(cv, now => {
      const [c, w, h, d] = fitCanvas(cv), e = now - t0;
      c.fillStyle = '#0B1020'; c.fillRect(0, 0, w, h);
      c.save(); c.translate(w / 2, h / 2); c.rotate(e / 40 * Math.PI / 180); c.fillStyle = 'rgba(255,255,255,.13)';
      for (let i = 0; i < 12; i++) { c.rotate(Math.PI / 6); c.fillRect(-6 * d, -h * 1.5, 12 * d, h * 1.5); }
      c.restore();
      const cx = w / 2, cy = h * .48; c.textAlign = 'center';
      if (kind === 'hatch') {
        if (e < 2600) {
          const wob = Math.sin(e / (e > 1600 ? 40 : 120)) * (e / 2600) * 14;
          c.save(); c.translate(cx, cy + h * .1); c.rotate(wob * Math.PI / 180); c.translate(-cx, -cy - h * .1);
          centered(c, img('items/egg_' + pad2(egg) + '.png?v=2'), cx, cy, h * .28, false); c.restore();
        } else {
          if (e < 2900) { c.fillStyle = '#fff'; c.fillRect(0, 0, w, h); }
          centered(c, frame(to, 'win', e), cx, cy, h * .24, false);
          c.font = 26 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#FFE066'; c.fillText('¡Ha nacido ' + dname(to) + '!', cx, h * .78);
        }
      } else {
        if (e <= 3600) centered(c, sprite(((e / 450 | 0) % 2 === 0 || e < 1200) ? from : to), cx, cy, h * .26, ((e / (e > 2200 ? 90 : 220)) | 0) % 2 === 1);
        else {
          if (e < 3900) { c.fillStyle = '#fff'; c.fillRect(0, 0, w, h); }
          centered(c, frame(to, 'win', e), cx, cy, h * .3, false);
          c.font = 22 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#fff'; c.fillText(dname(from) + '  →  ' + dname(to), cx, h * .8);
        }
        c.font = 28 * d + 'px SkyMonPixel, system-ui'; c.fillStyle = '#FFE066'; c.fillText(title, cx, h * .16);
      }
      if (e > 7000) { finish(); return false; }
    });
  });
}
async function showEvolution(title) {
  const from = game.id, to = game.pendingEvolution;
  Sfx.fanfare();
  await fx('evolve', from, to, 0, title);
  game.applyEvolution(); game.lastWasArmor = false; save(); markGot(game.id); refreshAll();
}
function showEggPicker() {
  const p = el('div', 'panel');
  p.appendChild(el('h1', '', game.dead ? esc(dname(game.id)) + ' se ha ido… Elige otro huevo' : 'Elige tu huevo'));
  const g = el('div', 'eggs');
  D.eggs.forEach((baby, i) => {
    const im = el('img'); im.src = 'assets/items/egg_' + pad2(i) + '.png?v=2';
    im.onclick = async () => {
      Sfx.ok(); game.newEgg(baby); save(); closeOverlay();
      await fx('hatch', -1, baby, i, ''); markGot(game.id); refreshAll();
    };
    g.appendChild(im);
  });
  p.appendChild(g);
  p.appendChild(el('div', 'note', 'Cada huevo esconde un Digimon bebé. ¡Cuídalo bien para que evolucione en algo fuerte!'));
  openOverlay(p, false);
}

// ------------------------------------------------------------------ combates
async function doBattleMenu() {
  if (!alive()) return;
  if (game.isAsleep()) { say('Está durmiendo: enciende la luz para despertarlo', false); return; }
  if (!game.canBattle()) { say('Aún es muy pequeño para pelear', false); return; }
  if (game.sick) { say('Está enfermo: cúralo primero', false); return; }
  const a = D.areas[Math.min(game.areaCur, D.areas.length - 1)];
  const i = await menu('¿Contra quién?', ['Combate libre', 'Aventura: ' + a.name + (game.areaWins >= 3 ? ' (¡JEFE!)' : ' (' + game.areaWins + '/3)'),
    '🌐 Online: crear sala (te da un código)', '🌐 Online: unirme con un código']);
  if (i === 0) startBattle(false); else if (i === 1) startBattle(true); else if (i === 2) onlineHost(); else if (i === 3) onlineJoin();
}
async function startBattle(area) {
  let enemy, level, bonus = 0, drop, boss = false;
  const a = D.areas[Math.min(game.areaCur, D.areas.length - 1)];
  if (area) {
    const prog = game.areaCur / Math.max(1, D.areas.length - 1);
    if (game.areaWins >= 3) { boss = true; enemy = a.boss; const cap = G.levelCap(enemy); level = Math.min(cap, 1 + Math.round((cap - 1) * prog) + (cap / 5 | 0)); bonus = 10; drop = 40; }
    else { enemy = a.pool[rnd(a.pool.length)]; const cap = G.levelCap(enemy); level = Math.min(cap, 1 + Math.round((cap - 1) * prog) + rnd(3)); drop = 8; }
  } else {
    const same = D.digis.filter(g => g.stage === game.stage() && g.id !== game.id);
    enemy = same.length ? same[rnd(same.length)].id : game.id;
    level = Math.max(1, Math.min(G.levelCap(enemy), game.level + rnd(5) - 2)); drop = 5;
  }
  markSeen(enemy);
  const win = game.battleAgainst(enemy, level, bonus, area);
  let r1, r2 = '';
  if (area && win) {
    if (boss) { game.areaUnlocked = Math.max(game.areaUnlocked, Math.min(game.areaCur + 1, D.areas.length - 1)); game.areaWins = 0; r1 = '¡Zona superada!'; }
    else { game.areaWins++; r1 = '+' + game.lastXp + ' exp  ·  ' + game.areaWins + '/3 hasta el jefe'; }
  } else r1 = game.lastLevelUp ? '¡Sube a nivel ' + game.level + '!' : '+' + game.lastXp + ' exp';
  if (win) r2 = game.rollDigimental(drop) >= 0 ? '¡Has conseguido un Digimental!' : area ? '+0,5 entrenos' : '';
  else r2 = game.sick ? 'Se ha puesto enfermo' : '';
  save();
  const bg = area ? img('bg/area_' + pad2(game.areaCur) + '.png') : img('bg/battle_' + pad2(rnd(13)) + '.png');
  await battle(game.id, enemy, win, bg, (boss ? '¡JEFE! ' : 'VS ') + dname(enemy), game.level, level, r1, r2);
  refreshAll();
}

// ------------------------------------------------------------------ online (codigo de 6 cifras, mismo servidor)
async function api(method, path, body, auth) {
  try {
    const headers = body ? { 'Content-Type': 'application/json' } : {};
    if (auth) headers.Authorization = 'Bearer ' + auth;
    const r = await fetch(path, { method, headers, body: body ? JSON.stringify(body) : undefined, keepalive: true });
    const j = await r.json().catch(() => ({}));
    if (!r.ok) return [null, j.error || 'Error ' + r.status];
    return [j, null];
  } catch (e) { return [null, 'No conecto con el servidor']; }
}
const sleep = ms => new Promise(r => setTimeout(r, ms));
let online = false;
const petInfo = () => ({ id: game.id, level: game.level, strength: game.strength, training: game.training, sick: game.sick, name: dname(game.id) });
function onlinePanel(head, big, foot) {
  const p = el('div', 'panel');
  p.style.textAlign = 'center';
  p.appendChild(el('h1', '', esc(head)));
  p.appendChild(el('div', 'code', esc(big)));
  p.appendChild(el('div', 'note', esc(foot)));
  const b = el('button', 'btn', 'Cancelar'); b.style.background = '#8A2B2B'; b.onclick = () => { online = false; closeOverlay(); };
  p.appendChild(b);
  openOverlay(p, false); overlay.classList.add('dim');
}
async function doOnline() {
  if (!alive()) return;
  if (game.isAsleep()) { say('Está durmiendo: enciende la luz para despertarlo', false); return; }
  const i = await menu('Online', ['🌐 Crear sala (te da un código)', '🔢 Unirme con un código']);
  if (i === 0) onlineHost(); else if (i === 1) onlineJoin();
}
async function onlineHost() {
  online = true; onlinePanel('Creando sala…', '······', 'Conectando con el servidor');
  const [ok, err] = await api('POST', '/api/room', { pet: petInfo(), mode: 'battle' });
  if (!online) return;
  if (err) { online = false; closeOverlay(); say(err, false); return; }
  const code = ok.code;
  onlinePanel('Pásale este código', code.slice(0, 3) + ' ' + code.slice(3), 'Tu amigo elige «Unirme con un código» y lo escribe. Esperando…');
  while (online) {
    const [r, e2] = await api('GET', '/api/room/' + code);
    if (!online) return;
    if (e2 && e2.includes('caducado')) { online = false; closeOverlay(); say('La sala ha caducado', false); return; }
    const g = r && r.guest;
    if (g) {
      if (G.jogressTarget(game.id, g.id) >= 0) return jogressAsk(code, 'host', g);
      return hostBattle(code, g);
    }
    await sleep(1500);
  }
}
async function hostBattle(code, g) {
  online = true;
  const wc = G.winChance(game.id, game.strength, game.level, game.training, !!game.sick, g.id, g.strength ?? 2, g.level || 1, g.sick ? -20 : 0);
  const chance = wc >= 100 || wc <= 0 ? wc : Math.min(95, wc + game.trainBoost);
  const hostWins = rnd(100) < chance, seed = rnd(2147483647);
  const [, err] = await api('POST', '/api/result', { code, result: { hostWins, seed } });
  if (!online) return;
  online = false;
  if (err) { closeOverlay(); say(err, false); return; }
  playOnline(g.id, g.level || 1, hostWins, seed, false);
}
async function onlineJoin() {
  const inp = el('input'); inp.inputMode = 'numeric'; inp.maxLength = 6; inp.placeholder = '123456';
  setTimeout(() => inp.focus(), 50);
  const ok = await dialog('Código de la sala', inp, [['Cancelar', false], ['Unirme', true, 1]]);
  if (!ok) return;
  const code = inp.value.replace(/\D/g, '');
  if (code.length !== 6) { say('El código tiene 6 números', false); return; }
  online = true; onlinePanel('Uniéndome…', code.slice(0, 3) + ' ' + code.slice(3), 'Conectando con la sala');
  const [r, err] = await api('POST', '/api/join', { code, pet: petInfo() });
  if (!online) return;
  if (err) { online = false; closeOverlay(); say(err, false); return; }
  const host = r.host;
  if (host && G.jogressTarget(game.id, host.id) >= 0) return jogressAsk(code, 'guest', host);
  pollGuest(code, host);
}
async function pollGuest(code, host) {
  online = true;
  while (online) {
    const [r, err] = await api('GET', '/api/room/' + code);
    if (!online) return;
    const res = r && r.result;
    if (res) { online = false; return playOnline(host.id, host.level || 1, !res.hostWins, res.seed, true); }
    if (err && err.includes('caducado')) { online = false; closeOverlay(); say('La sala ha caducado', false); return; }
    await sleep(1200);
  }
}
function continueBattle(code, role, partner) {
  if (role === 'host') hostBattle(code, partner);
  else { onlinePanel('Combate', '⚔', 'Esperando el combate…'); pollGuest(code, partner); }
}
async function jogressAsk(code, role, partner) {
  online = false; closeOverlay();
  const target = G.jogressTarget(game.id, partner.id);
  markSeen(partner.id);
  const yes = await dialog('¡Podéis hacer Jogress!', dname(game.id) + ' + ' + dname(partner.id) + '  →  ' + dname(target) +
    '\n\n¿Quieres hacer Jogress? Los dos os convertiréis en ' + dname(target) + ' (si tu amigo también acepta).\nSi no, peleáis normal.',
    [['No, pelear', false], ['Sí, Jogress', true, 1]]);
  await api('POST', '/api/accept', { code, role, accept: !!yes });
  if (!yes) return continueBattle(code, role, partner);
  online = true; onlinePanel('Jogress', '✓', 'Esperando a que tu amigo acepte…');
  const other = role === 'host' ? 'guest' : 'host';
  while (online) {
    const [r, err] = await api('GET', '/api/room/' + code);
    if (!online) return;
    const acc = r && r.accept;
    if (acc && other in acc) {
      online = false; closeOverlay();
      if (!acc[other]) { say('Tu amigo prefiere pelear', false); return continueBattle(code, role, partner); }
      game.pendingEvolution = target; save();
      return showEvolution('¡Jogress!');
    }
    if (err && err.includes('caducado')) { online = false; closeOverlay(); say('La sala ha caducado', false); return; }
    await sleep(1200);
  }
}
async function playOnline(enemy, level, win, seed, guest) {
  closeOverlay(); markSeen(enemy);
  game.battleResult(enemy, level, 0, false, win);
  const r1 = game.lastLevelUp ? '¡Sube a nivel ' + game.level + '!' : '+' + game.lastXp + ' exp';
  const r2 = win ? (game.rollDigimental(10) >= 0 ? '¡Has conseguido un Digimental!' : '¡Victoria online!') : game.sick ? 'Se ha puesto enfermo' : 'Combate online';
  save();
  await battle(game.id, enemy, win, img('bg/battle_' + pad2(seed % 13) + '.png'), '🌐 VS ' + dname(enemy), game.level, level, r1, r2, seed, guest);
  refreshAll();
}

// ------------------------------------------------------------------ estado (backup, congelar, hora)
const hhmm = s => pad2(s / 3600 | 0) + ':' + pad2((s / 60 | 0) % 60);
function btn(label, color, fn) { const b = el('button', 'btn', esc(label)); if (color) b.style.background = color; b.onclick = () => { Sfx.tap(); fn(b); }; return b; }
function showStatus() {
  const p = el('div', 'panel');
  p.appendChild(el('h1', '', 'Estado'));
  if (game.hasPet() && !game.dead) {
    const tn = G.TIER_NAME[G.tier(game.id)], pct = game.battlesStage ? game.winsStage * 100 / game.battlesStage | 0 : 0;
    p.appendChild(el('div', 'note', esc(dname(game.id) + '  ·  ' + STAGES[game.st()] + (tn ? '  ·  ' + tn : '')) + '<br>⚡ Poder ' + game.power() + '  ·  Nv ' +
      Math.min(game.level, game.levelCap()) + '/' + game.levelCap() + '<br>' + game.age + ' días  ·  ' + game.weight + ' g<br>🏋 Entrenos ' +
      G.trainingText(game.training) + '  ·  errores de cuidado ' + game.careMistakes + '<br>En esta etapa: ' + game.battlesStage + ' combates, ' + pct +
      '% victorias<br>Combates totales ' + game.battlesTotal + '  ·  victorias ' + game.winsTotal));
    p.appendChild(el('div', 'note', 'Entrenos: PERFECTO +1 · Bien +0,6 · Regular +0,4 · Flojo +0,2 · combate en zona +0,5. Vuelven a 0 al digievolucionar.'));
  }
  p.appendChild(el('h2', '', 'Hora del juego: ' + hhmm(G.clockSec()) + (G.clockOffset ? '  (móvil ' + hhmm(G.realClockSec()) + ')' : '')));
  const t = el('input'); t.type = 'time'; t.value = hhmm(G.clockSec()); t.style.cssText = 'width:100%;font-size:22px;padding:10px;border-radius:14px;border:0;background:#0B1222;color:#fff';
  t.onchange = () => {
    const [h, m] = t.value.split(':').map(Number);
    let off = ((h * 3600 + m * 60 - (G.realClockSec() / 60 | 0) * 60) % 86400 + 86400) % 86400; if (off > 43200) off -= 86400;
    G.clockOffset = off; store.set('clockOffset', off); save(); say('Hora del juego: ' + hhmm(G.clockSec()), true); closeOverlay(); showStatus();
  };
  p.appendChild(t);
  if (G.clockOffset) p.appendChild(btn('Usar la hora del móvil', '', () => { G.clockOffset = 0; store.del('clockOffset'); save(); closeOverlay(); showStatus(); }));
  const sst = game.st();
  p.appendChild(el('div', 'note', sst === 0 ? 'Los Bebé I no duermen.' : 'En su etapa duerme de ' + G.SLEEP_HOUR[sst] + ':00 a ' + G.WAKE_HOUR[sst] +
    ':00 (hora del juego). Bebé II 21-8 · Infantil 21-8 · Adulto 22-8 · Perfecto 23-8 · Definitivo 1-8 · Super 1-8.'));
  p.appendChild(el('h2', '', 'Congelar'));
  const fz = !!game.frozen;
  p.appendChild(btn(fz ? '🔥 Descongelar (el tiempo vuelve a correr)' : '❄ Congelar (pausa el tiempo)', fz ? '#B5751B' : '#2B7FB5', () => {
    if (!game.hasPet() || game.dead) { say('No hay Digimon', false); return; }
    game.catchUp(); game.frozen = fz ? 0 : 1; game.lastRealMs = Date.now(); save(); closeOverlay(); showStatus();
    say(fz ? 'Descongelado' : 'Congelado: no pasará hambre ni hará caca', true);
  }));
  p.appendChild(el('div', 'note', 'Mientras está congelado no pasa el tiempo: ni hambre, ni cacas, ni evolución, ni avisos.'));
  p.appendChild(el('h2', '', 'Backup (2 huecos)'));
  for (let i = 0; i < 2; i++) {
    const raw = store.get('bk' + i, null), st = raw ? new Pet().fromJson(raw) : null, ok = st && st.hasPet() && !st.dead;
    p.appendChild(btn(ok ? 'Sacar ' + (i + 1) + ': ' + dname(st.id) + '  Nv ' + st.level : 'Guardar en hueco ' + (i + 1) + ' (vacío)', ok ? '#2E5B8A' : '', async () => {
      const q = ok ? '¿Sacar a ' + dname(st.id) + '?' + (game.hasPet() && !game.dead ? ' ' + dname(game.id) + ' se guardará en su lugar.' : '')
        : '¿Guardar a ' + dname(game.id) + '? Empezarás con un huevo nuevo.';
      if (await ask('Backup', q)) { closeOverlay(); backup(i, ok ? st : null); }
    }));
  }
  p.appendChild(el('div', 'note', 'En el backup el tiempo no corre: tu Digimon queda tal cual hasta que lo saques.'));
  p.appendChild(btn('Cerrar', '', () => closeOverlay()));
  openOverlay(p, true);
}
function backup(slot, stored) {
  if (!stored) {
    if (!game.hasPet() || game.dead) { Sfx.error(); return; }
    store.set('bk' + slot, game.toJson());
    game.id = -1; save();
  } else {
    if (game.hasPet() && !game.dead) store.set('bk' + slot, game.toJson()); else store.del('bk' + slot);
    stored.lastRealMs = Date.now();
    game = stored; save();
  }
  Sfx.ok(); select(0); refreshAll();
}

// ------------------------------------------------------------------ library (vistos y conseguidos)
const setOf = k => new Set(store.get(k, []));
const addTo = (k, id) => { if (id < 0) return; const s = setOf(k); if (!s.has(id)) { s.add(id); store.set(k, [...s]); } };
const markGot = id => addTo('got', id), markSeen = id => addTo('seen', id);

// ------------------------------------------------------------------ mapa
function buildMap() {
  const p = $('#p-map'); p.innerHTML = '<h1>Mapa</h1><div class="note">Toca una zona para llevar a tu Digimon. Gana 3 combates en ella y aparecerá el jefe: si lo vences, se abre la siguiente.</div>';
  D.areas.forEach((a, i) => {
    const here = i === game.areaCur, open = i <= game.areaUnlocked;
    const r = el('div', 'row' + (here ? ' here' : ''));
    r.innerHTML = '<img class="thumb" src="assets/bg/area_' + pad2(i) + '.png" style="opacity:' + (open ? 1 : .35) + '">' +
      '<div class="tx" style="color:' + (open ? '#fff' : '#9FB3D9') + '">' + (i + 1) + '. ' + esc(a.name) + '\nJefe: ' + esc(dname(a.boss)) + (here ? '  ·  ' + game.areaWins + '/3' : '') + '</div>' +
      '<img class="spr" src="assets/sprites/' + a.boss + '/idle_0.png" style="width:46px;height:46px;opacity:' + (open ? 1 : .3) + '">' +
      '<b style="width:40px;text-align:center;color:' + (here ? '#7FE3B0' : '#fff') + '">' + (here ? 'Aquí' : open ? 'Ir' : '🔒') + '</b>';
    r.onclick = () => {
      if (i > game.areaUnlocked) { Sfx.error(); return; }
      if (here) { select(0); if (alive() && !game.isAsleep() && game.canBattle() && !game.sick) startBattle(true); else doBattleMenu(); return; }
      game.areaCur = i; game.areaWins = 0; save(); Sfx.ok(); buildMap();
    };
    p.appendChild(r);
  });
}

// ------------------------------------------------------------------ guia
let guideFocus = -1, guideFilter = true;
function digiRow(g, sub, big) {
  const known = setOf('got').has(g.id) || setOf('seen').has(g.id);
  const tn = G.TIER_NAME[G.tier(g.id)];
  const r = el('div', 'row' + (big ? ' big' : ''));
  r.innerHTML = '<img class="spr' + (big ? ' big' : '') + (known ? '' : ' sil') + '" src="assets/sprites/' + g.id + '/idle_0.png">' +
    '<div class="tx"><b>' + esc(g.name) + '</b>  ·  ⚡' + G.power(g.id, 1) + '–' + G.power(g.id, 99) + (tn ? ' ' + tn : '') + '\n' + esc(sub) + '</div>';
  r.onclick = () => { guideFocus = g.id; buildGuide(); $('#p-guide').scrollTop = 0; };
  return r;
}
function buildGuide() {
  const p = $('#p-guide'); p.innerHTML = '<h1>Guía de evoluciones</h1>';
  const sw = el('label', 'switch', '<span>Solo mi Digimon (y su línea)</span>');
  const cb = el('input'); cb.type = 'checkbox'; cb.checked = guideFilter; cb.onchange = () => { guideFilter = cb.checked; guideFocus = -1; buildGuide(); };
  sw.appendChild(cb); p.appendChild(sw);
  const me = game.hasPet() ? game.id : -1;
  if (guideFilter || guideFocus >= 0) {
    const id = guideFocus >= 0 ? guideFocus : me, g = digi(id);
    if (!g) { p.appendChild(el('div', 'note', 'Elige un huevo o quita el filtro para ver todos.')); return; }
    if (guideFocus >= 0 && guideFocus !== me && me >= 0) p.appendChild(btn('← Volver a mi Digimon', '', () => { guideFocus = -1; buildGuide(); }));
    p.appendChild(digiRow(g, STAGES[Math.min(g.stage, 6)] + (g.attr ? ' · ' + g.attr : '') + (id === me ? '  (el tuyo)' : ''), true));
    const known = setOf('got').has(id) || setOf('seen').has(id) || id === me, desc = D.lore.desc[id];
    if (desc) { const dv = el('div', 'desc', esc(known ? desc : '??? Aún no lo has visto. Encuéntralo en combate o consíguelo para leer su historia.')); if (!known) dv.style.color = '#9FB3D9'; p.appendChild(dv); }
    p.appendChild(el('h2', '', 'Viene de'));
    if (!g.from.length) p.appendChild(el('div', 'note', g.stage === 0 ? 'Sale de un huevo.' : '—'));
    for (const f of g.from) { const pd = digi(f), e = pd.evo.find(x => x.to === id); p.appendChild(digiRow(pd, e ? e.text : '', false)); }
    for (const j of D.jogress) {
      if (j[0] !== id && j[1] !== id) continue;
      p.appendChild(el('h2', '', 'Jogress (al pelear online con un amigo)'));
      p.appendChild(digiRow(digi(j[2]), 'Con ' + dname(j[0] === id ? j[1] : j[0]) + ' de un amigo', false));
    }
    p.appendChild(el('h2', '', 'Evoluciona a'));
    if (!g.evo.length) p.appendChild(el('div', 'note', 'Es su forma final.'));
    const next = id === me && !game.dead ? game.evolutionCandidate() : -1;
    if (id === me && g.evo.length) p.appendChild(el('div', 'note', next >= 0 ? 'En azul: a lo que digievolucionaría ahora mismo con sus errores, entrenos y combates actuales.' : 'Ahora mismo no cumple ninguna condición: seguirá igual si no cambia nada.'));
    for (const e of g.evo) { const r = digiRow(digi(e.to), (e.to === next ? '▶ AHORA: ' : '') + e.text, false); if (e.to === next) r.classList.add('hl'); p.appendChild(r); }
  } else {
    for (let st = 0; st <= 6; st++) {
      const list = D.digis.filter(g => g.stage === st);
      if (!list.length) continue;
      p.appendChild(el('h2', '', STAGES[st]));
      for (const g of list) p.appendChild(digiRow(g, g.evo.length ? g.evo.length + ' evoluciones' : 'Forma final', false));
    }
  }
}

// ------------------------------------------------------------------ mas
function buildMore() {
  const p = $('#p-more'); p.innerHTML = '<h1>Más</h1><h2>Digimentales</h2>';
  const dg = el('div', 'grid'); dg.style.gridTemplateColumns = 'repeat(7, 1fr)';
  for (let i = 0; i < 14; i++) { const im = el('img'); im.src = 'assets/items/digimental_' + pad2(i) + '.png'; im.style.cssText = 'width:100%;image-rendering:pixelated;opacity:' + ((game.digimentals & (1 << i)) ? 1 : .2); dg.appendChild(im); }
  p.appendChild(dg);
  const armor = game.hasPet() ? game.armorTarget() : -1;
  if (armor >= 0) p.appendChild(btn('✨ Armor Digievolución → ' + dname(armor), '#B5751B', () => { if (game.armorEvolve()) { select(0); showEvolution('¡Armor Digievolución!'); } }));
  else p.appendChild(el('div', 'note', 'Salen al ganar combates. Algunos Digimon los usan para la Armor Digievolución.'));
  const got = setOf('got'), seen = setOf('seen');
  p.appendChild(el('h2', '', 'Library  ·  vistos ' + new Set([...got, ...seen]).size + '  ·  conseguidos ' + got.size + ' / ' + D.digis.length));
  const lib = el('div', 'grid'); lib.style.gridTemplateColumns = 'repeat(6, 1fr)';
  for (const g of D.digis) {
    const c = el('div', 'cell' + (got.has(g.id) ? ' got' : ''));
    c.innerHTML = '<img src="assets/sprites/' + g.id + '/idle_0.png" class="' + (!got.has(g.id) && !seen.has(g.id) ? 'sil' : '') + '" style="opacity:' + (got.has(g.id) || !seen.has(g.id) ? 1 : .55) + '"><small>' + String(g.id + 1).padStart(3, '0') + '</small>';
    c.onclick = () => { guideFilter = true; guideFocus = g.id; select(2); };
    lib.appendChild(c);
  }
  p.appendChild(lib);
  p.appendChild(el('h2', '', 'Fondo de casa'));
  const row = el('div'); row.style.cssText = 'display:flex;gap:8px';
  row.appendChild(btn('◀', '', () => { game.homeBg = (game.homeBg + 4) % 5; save(); }));
  row.appendChild(btn('▶', '', () => { game.homeBg = (game.homeBg + 1) % 5; save(); }));
  p.appendChild(row);
  p.appendChild(el('h2', '', 'Cuenta'));
  if (acct) {
    p.appendChild(el('div', 'note', 'Conectado como <b>' + esc(acct.name) + '</b>. Tu partida se guarda sola en el servidor y la recuperas en cualquier móvil entrando con tu nombre.'));
    p.appendChild(btn('☁ Guardar ahora', '#2E5B8A', async () => { await cloudUpload(); say('Partida guardada en la nube', true); }));
    p.appendChild(btn('Cambiar contraseña', '', async () => {
      const box = el('div'), a = el('input'), b2 = el('input'); a.type = b2.type = 'password'; a.placeholder = 'Actual'; b2.placeholder = 'Nueva';
      a.style.cssText = b2.style.cssText = 'font-size:20px;letter-spacing:0;margin-bottom:8px'; box.appendChild(a); box.appendChild(b2);
      if (!await dialog('Cambiar contraseña', box, [['Cancelar', false], ['Cambiar', true, 1]])) return;
      const [, err] = await api('POST', '/api/account/password', { old: a.value, new: b2.value }, acct.token);
      say(err || 'Contraseña cambiada', !err);
    }));
    p.appendChild(btn('Cerrar sesión', '#8A2B2B', async () => {
      if (await ask('Cerrar sesión', 'Tu partida queda guardada en tu cuenta y se borra de este móvil. Para volver a jugar tendrás que entrar otra vez.')) logout();
    }));
  }
  p.appendChild(el('h2', '', 'Avisos'));
  p.appendChild(el('div', 'note', 'Te avisa cuando empieza a llamarte (hambre, fuerza, sueño), otra vez a la hora si sigue esperando, si se lleva un error de cuidado, si enferma, si hay 3 cacas, si va a digievolucionar o si muere.' +
    (isIOS() && !standalone() ? '<br><b style="color:#FFE066">En iPhone, primero añade Sky-Mon a la pantalla de inicio (Compartir → Añadir a pantalla de inicio) y ábrelo desde ahí: solo así iOS deja enviar avisos.</b>' : '')));
  p.appendChild(btn(pushOn() ? '🔔 Avisos activados · probar' : '🔔 Activar avisos', pushOn() ? '#2E5B8A' : '#B5751B', async () => {
    const ok = await enablePush();
    if (ok) { const [, err] = await api('POST', '/api/push/test', { endpoint: pushEndpoint }); say(err || 'Te llega una notificación en unos segundos', !err); }
    buildMore();
  }));
  p.appendChild(el('h2', '', 'Ajustes'));
  const sw = el('label', 'switch', '<span>Sonidos 8 bits</span>'), cb = el('input'); cb.type = 'checkbox'; cb.checked = store.get('sounds', true);
  cb.onchange = () => store.set('sounds', cb.checked); sw.appendChild(cb); p.appendChild(sw);
  p.appendChild(btn('Copiar mi partida (para pasarla a otro móvil)', '', async () => {
    const data = btoa(unescape(encodeURIComponent(JSON.stringify({ pet: game.toJson(), got: [...setOf('got')], seen: [...setOf('seen')], bk0: store.get('bk0', null), bk1: store.get('bk1', null) }))));
    try { await navigator.clipboard.writeText(data); say('Partida copiada: pégala en el otro móvil', true); } catch (e) { await dialog('Tu partida', el('textarea', '', esc(data)), [['Cerrar', 0]]); }
  }));
  p.appendChild(btn('Pegar una partida', '', async () => {
    const ta = el('textarea'); ta.style.cssText = 'width:100%;height:120px;border-radius:12px;background:#0B1222;color:#fff;border:0;padding:8px';
    if (!await dialog('Pega aquí tu partida', ta, [['Cancelar', false], ['Cargar', true, 1]])) return;
    try {
      const o = JSON.parse(decodeURIComponent(escape(atob(ta.value.trim()))));
      game = new Pet().fromJson(o.pet); store.set('got', o.got || []); store.set('seen', o.seen || []);
      if (o.bk0) store.set('bk0', o.bk0); if (o.bk1) store.set('bk1', o.bk1);
      save(); select(0); refreshAll(); say('¡Partida cargada!', true);
    } catch (e) { say('Ese texto no es una partida válida', false); }
  }));
  p.appendChild(btn('Empezar de nuevo con un huevo', '#8A2B2B', async () => {
    if (await ask('¿Seguro?', 'Perderás a ' + dname(game.id) + ' (si no lo guardas en el Backup).')) { game.id = -1; save(); select(0); }
  }));
  p.appendChild(el('div', 'note', 'Sky-Mon web · misma partida en cualquier navegador de este móvil.'));
}

// ------------------------------------------------------------------ avisos (Web Push desde tu servidor)
const isIOS = () => /iPhone|iPad|iPod/.test(navigator.userAgent);
const standalone = () => window.matchMedia('(display-mode: standalone)').matches || navigator.standalone;
let pushEndpoint = store.get('pushEndpoint', null);
const pushOn = () => !!pushEndpoint && typeof Notification !== 'undefined' && Notification.permission === 'granted';
const b64 = s => { s = s.replace(/-/g, '+').replace(/_/g, '/'); const raw = atob(s + '='.repeat((4 - s.length % 4) % 4)); return Uint8Array.from(raw, c => c.charCodeAt(0)); };
async function enablePush() {
  if (!('serviceWorker' in navigator) || !('PushManager' in window)) { say(isIOS() ? 'Añade Sky-Mon a la pantalla de inicio y ábrelo desde ahí' : 'Este navegador no admite avisos', false); return false; }
  const perm = await Notification.requestPermission();
  if (perm !== 'granted') { say('Sin permiso de notificaciones', false); return false; }
  const reg = await navigator.serviceWorker.ready;
  const [k, err] = await api('GET', '/api/push/key');
  if (err) { say(err, false); return false; }
  let sub = await reg.pushManager.getSubscription();
  if (!sub) sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: b64(k.key) });
  pushEndpoint = sub.endpoint; store.set('pushEndpoint', pushEndpoint);
  await api('POST', '/api/push/subscribe', { sub: sub.toJSON() });
  schedulePush(true);
  return true;
}
// Simula hacia delante (como el vpet) y manda al servidor la lista de avisos con su hora
function predictEvents() {
  const out = [];
  if (!game.hasPet() || game.dead || game.frozen || game.pendingEvolution >= 0) return out;   // evolucion ya pendiente: ya se aviso
  const s = game.clone(), name = dname(s.id), now = Date.now();
  let clock = G.clockSec(), sick0 = s.sick, poops0 = s.poops, cm0 = s.careMistakes, was = s.calling;
  for (let t = 1; t <= 2 * 86400 && out.length < 16; t++) {
    clock = (clock + 1) % 86400;
    const ev = s.secondTick(clock), at = now + t * 1000;
    const left = () => Math.max(1, (G.CALL_TIMEOUT - s.callTimer) / 60 | 0);
    const call = { 1: [name + ' tiene hambre', 'Dale de comer'], 2: [name + ' necesita fuerza', 'Vitaminas o entrénalo'], 3: [name + ' tiene sueño', 'Apaga la luz'] };
    if (s.calling && s.calling !== was) out.push({ at, title: call[s.calling][0], body: call[s.calling][1] + ' · quedan ' + left() + ' min antes de un error' });
    else if (s.calling && s.callTimer === 3600) out.push({ at, title: call[s.calling][0], body: '¡Sigue esperando! Quedan ' + left() + ' min antes de un error' });
    if (s.careMistakes > cm0) { out.push({ at, title: name + ' se ha quedado sin atender', body: 'Error de cuidado (' + s.careMistakes + ' en total)' }); cm0 = s.careMistakes; }
    if (s.sick && !sick0) { out.push({ at, title: name + ' está enfermo', body: 'Dale la medicina' }); sick0 = 1; }
    if (s.poops >= 3 && poops0 < 3) { out.push({ at, title: name + ' ha hecho caca', body: 'Hay ' + s.poops + ' cacas: límpialas' }); }
    poops0 = s.poops; was = s.calling;
    // avisos muy seguidos (menos de 15 min): solo el primero
    while (out.length > 1 && out[out.length - 1].at - out[out.length - 2].at < 15 * 60000 && !/digievolucionar|muerto/.test(out[out.length - 1].title)) out.pop();
    if (s.pendingEvolution >= 0) { out.push({ at, title: '¡' + name + ' va a digievolucionar!', body: 'Abre Sky-Mon para verlo' }); break; }
    if (s.dead) { out.push({ at, title: name + ' ha muerto…', body: 'Empieza con un huevo nuevo' }); break; }
  }
  return out;
}
let pushTimer = 0;
function schedulePush(now) {
  if (!pushEndpoint) return;
  clearTimeout(pushTimer);
  pushTimer = setTimeout(() => {
    const body = JSON.stringify({ endpoint: pushEndpoint, events: predictEvents() });
    try { if (!now && navigator.sendBeacon && document.visibilityState === 'hidden') { navigator.sendBeacon('/api/push/schedule', new Blob([body], { type: 'application/json' })); return; } } catch (e) { }
    fetch('/api/push/schedule', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body, keepalive: true }).catch(() => { });
  }, now ? 0 : 800);
}

// ------------------------------------------------------------------ cuenta (guardar la partida en el servidor)
let acct = store.get('acct', null);          // {name, token}
const bundle = () => ({ v: 1, pet: game.toJson(), got: [...setOf('got')], seen: [...setOf('seen')], bk0: store.get('bk0', null), bk1: store.get('bk1', null), clockOffset: G.clockOffset });
function applyBundle(o) {
  game = new Pet().fromJson(o.pet); store.set('pet', game.toJson());
  store.set('got', o.got || []); store.set('seen', o.seen || []);
  o.bk0 ? store.set('bk0', o.bk0) : store.del('bk0'); o.bk1 ? store.set('bk1', o.bk1) : store.del('bk1');
  G.clockOffset = o.clockOffset || 0; store.set('clockOffset', G.clockOffset);
  schedulePush(true);
  if (overlayBusy && game.hasPet() && !game.dead) closeOverlay();
  refreshAll();
}
const serverTime = s => s ? Date.parse(s.endsWith('Z') ? s : s + 'Z') : 0;
let cloudT = 0;
function cloudSoon() { if (!acct) return; clearTimeout(cloudT); cloudT = setTimeout(cloudUpload, 4000); }
async function cloudUpload() {
  if (!acct) return;
  const [, err] = await api('POST', '/api/account/save', { data: bundle() }, acct.token);
  if (!err) store.set('syncAt', Date.now());
  else if (err.includes('sesión')) { acct = null; store.del('acct'); }
}
// al abrir: si la partida de la nube es mas nueva (jugaste en otro movil) la carga; si las dos cambiaron, pregunta
async function cloudCheck() {
  if (!acct) return;
  const [r, err] = await api('GET', '/api/account/data', null, acct.token);
  if (err) { if (err.includes('sesión') || err.includes('existe')) { acct = null; store.del('acct'); } return; }
  const sAt = serverTime(r.updated), syncAt = store.get('syncAt', 0), localAt = store.get('localAt', 0);
  if (!r.data || sAt <= syncAt + 2000) { if (localAt > syncAt) cloudUpload(); return; }
  if (localAt > syncAt) {
    const i = await menu('Tu partida cambió en otro sitio', ['☁ Usar la de la nube (' + dname(r.data.pet.id) + ' Nv ' + r.data.pet.level + ')', '📱 Quedarme con la de este móvil (' + dname(game.id) + ')']);
    if (i === 1) return cloudUpload();
    if (i !== 0) return;
  }
  applyBundle(r.data); store.set('syncAt', Date.now()); store.set('localAt', Date.now());
}
// Pantalla de entrada: hay que tener cuenta para jugar. Si ya tenias un Digimon en este movil, se sube a tu cuenta.
let loginShown = false;
function showLogin() {
  if (loginShown) return;
  loginShown = true;
  const p = el('div', 'panel');
  p.style.textAlign = 'center';
  p.innerHTML = '<img src="icon-192.png" style="width:96px;image-rendering:pixelated"><h1>Sky-Mon</h1>' +
    '<div class="note">Entra con tu cuenta para jugar. Si aún no tienes, créala: solo nombre y contraseña.' +
    (game.hasPet() ? '<br><b style="color:#7FE3B0">Tu ' + esc(dname(game.id)) + ' de este móvil se guardará en tu cuenta.</b>' : '') + '</div>';
  const n = el('input'); n.placeholder = 'Nombre'; n.autocapitalize = 'off'; n.autocomplete = 'username';
  const pw = el('input'); pw.type = 'password'; pw.placeholder = 'Contraseña'; pw.autocomplete = 'current-password';
  for (const i of [n, pw]) { i.style.cssText = 'width:100%;font-size:20px;padding:12px;border-radius:14px;border:0;background:#0B1222;color:#fff;margin:6px 0'; p.appendChild(i); }
  const go = path => async () => {
    Sfx.tap();
    const [r, err] = await api('POST', path, { name: n.value.trim(), pass: pw.value });
    if (err) { Sfx.error(); msg.textContent = '⚠️ ' + err; return; }
    acct = { name: r.name, token: r.token }; store.set('acct', acct);
    loginShown = false; closeOverlay();
    await afterLogin(r);
  };
  const msg = el('div'); msg.style.cssText = 'color:#FF8A8A;font-weight:700;min-height:20px;margin:4px';
  p.appendChild(msg);
  p.appendChild(btn('Entrar', '#2E8A5B', go('/api/account/login')));
  p.appendChild(btn('Crear cuenta nueva', '#2E5B8A', go('/api/account/register')));
  p.appendChild(el('div', 'note', 'El nombre es único: nadie más puede usarlo. Mínimo 6 caracteres de contraseña.'));
  openOverlay(p, false); overlay.classList.add('dim');
}
async function afterLogin(r) {
  const cloud = r.data && r.data.pet && r.data.pet.id >= 0 ? r.data : null;
  if (cloud && game.hasPet() && !store.get('syncAt', 0)) {
    const i = await dialog('Hola, ' + r.name, 'Tienes un Digimon en tu cuenta y otro en este móvil. ¿Con cuál sigues?', null,
      ['☁ El de mi cuenta (' + dname(cloud.pet.id) + ' Nv ' + cloud.pet.level + ')', '📱 El de este móvil (' + dname(game.id) + ' Nv ' + game.level + ')']);
    if (i === 1) await cloudUpload(); else { applyBundle(cloud); store.set('syncAt', Date.now()); store.set('localAt', Date.now()); }
  } else if (cloud) { applyBundle(cloud); store.set('syncAt', Date.now()); store.set('localAt', Date.now()); }
  else await cloudUpload();                               // cuenta nueva: se guarda lo que haya en este movil
  say('Hola, ' + r.name, true);
  refreshAll(); if (curTab === 3) buildMore();
}
async function logout() {
  await cloudUpload();
  acct = null; store.del('acct');
  for (const k of ['pet', 'got', 'seen', 'bk0', 'bk1', 'syncAt', 'localAt', 'clockOffset']) store.del(k);
  game = new Pet(); G.clockOffset = 0;
  select(0); refreshAll(); showLogin();
}

// ------------------------------------------------------------------ navegacion
const TABS = [['home', 'Inicio'], ['map', 'Mapa'], ['album', 'Guía'], ['gear', 'Más']];
const pages = ['#p-home', '#p-map', '#p-guide', '#p-more'];
let curTab = -1;
const navBtns = TABS.map(([icon, label], i) => {
  const b = el('button'), cv = el('canvas'); drawIcon(cv, ICONS[icon], '#9FB3D9');
  b.appendChild(cv); b.appendChild(el('span', '', label));
  b.onclick = () => { if (curTab !== i) Sfx.tab(); select(i); };
  $('#nav').appendChild(b);
  return [b, cv, icon];
});
function select(i) {
  curTab = i;
  if (i === 1) buildMap(); if (i === 2) buildGuide(); if (i === 3) buildMore();
  pages.forEach((p, k) => $(p).classList.toggle('on', k === i));
  navBtns.forEach(([b, cv, icon], k) => { b.classList.toggle('on', k === i); drawIcon(cv, ICONS[icon], k === i ? '#7FE3B0' : '#9FB3D9'); });
}
function refreshAll() { refreshHead(); drawStats(); if (curTab === 2 && guideFocus < 0) buildGuide(); }

// ------------------------------------------------------------------ bucle
let lastCalling = 0, ticks = 0, lastId = -2;
function tick() {
  const ev = game.catchUp();
  if (ev === G.EV_CALL && game.calling && game.calling !== lastCalling) { Sfx.error(); vib([100, 80, 100]); }
  lastCalling = game.calling;
  if (!acct) { if (!overlayBusy) showLogin(); }
  else if (!overlayBusy && !document.querySelector('.dlg')) {
    if (!game.hasPet() || game.dead) showEggPicker();
    else if (game.pendingEvolution >= 0) {
      const a = digi(game.id), b = digi(game.pendingEvolution);
      showEvolution(a && b && b.stage > a.stage + 1 ? '¡Warp Digievolución!' : '¡Digievolución!');
    }
  }
  if (game.id !== lastId) { lastId = game.id; markGot(game.id); }
  refreshHead(); drawStats();
  if (alertBtn) alertBtn.classList.toggle('alert', game.hasPet() && !game.dead && (game.calling || game.sick));
  if (++ticks % 10 === 0) store.set('pet', game.toJson());
  if (ticks % 60 === 0) schedulePush();
}
function frameLoop(t) { if (curTab === 0 && !overlayBusy) drawScene(t); requestAnimationFrame(frameLoop); }
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'hidden') { store.set('pet', game.toJson()); schedulePush(true); if (acct && store.get('localAt', 0) > store.get('syncAt', 0)) cloudUpload(); }
  else { game.catchUp(); refreshAll(); cloudCheck(); }
});
window.addEventListener('pagehide', () => { store.set('pet', game.toJson()); schedulePush(true); });
window.addEventListener('resize', () => drawStats());

(async function start() {
  try { await loadData(); } catch (e) { $('#headName').textContent = 'No he podido cargar los datos'; return; }
  G.clockOffset = store.get('clockOffset', 0);
  game = new Pet().fromJson(store.get('pet', null));
  if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => { });
  if (pushEndpoint && 'serviceWorker' in navigator) navigator.serviceWorker.ready.then(r => r.pushManager.getSubscription()).then(s => {
    if (!s) { pushEndpoint = null; store.del('pushEndpoint'); } else if (s.endpoint !== pushEndpoint) { pushEndpoint = s.endpoint; store.set('pushEndpoint', s.endpoint); api('POST', '/api/push/subscribe', { sub: s.toJSON() }); }
  }).catch(() => { });
  select(0);
  game.catchUp(); refreshAll();
  cloudCheck();
  setInterval(tick, 1000); tick();
  requestAnimationFrame(frameLoop);
})();
