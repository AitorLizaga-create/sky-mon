// Sky-Mon web: logica del vpet (la misma que la app Android y el firmware del ESP32)
'use strict';
const D = { digis: [], byId: {}, areas: [], armor: [], jogress: [], eggs: [], atk: null, idx: {}, lore: {}, img: {} };
const STAGES = ['Bebé I', 'Bebé II', 'Infantil', 'Adulto', 'Perfecto', 'Definitivo', 'Super Definitivo'];

async function loadData() {
  const [d, idx, lore] = await Promise.all(['assets/data.json', 'assets/sprites/index.json', 'assets/lore.json'].map(u => fetch(u).then(r => r.json())));
  D.digis = d.digi.map(g => ({ id: g.id, name: g.n, stage: g.s, size: g.sz || 1, attr: g.a || '', evo: g.ev.map(e => ({ to: e.to, c: e.c, text: e.t })), from: [] }));
  for (const g of D.digis) D.byId[g.id] = g;
  for (const g of D.digis) for (const e of g.evo) if (D.byId[e.to]) D.byId[e.to].from.push(g.id);
  D.areas = d.areas; D.armor = d.armor; D.jogress = d.jogress; D.eggs = d.eggs;
  const c565 = c => [((c >> 11) * 255 / 31) | 0, (((c >> 5) & 63) * 255 / 63) | 0, ((c & 31) * 255 / 31) | 0];
  D.atk = { icons: d.attack.icons, colors: d.attack.colors565.map(e => e.map(c => 'rgb(' + c565(c).join(',') + ')')), digi: d.attack.digi };
  D.idx = idx; D.lore = lore;
}
const digi = id => D.byId[id];
const dname = id => (D.byId[id] ? D.byId[id].name : '?');

function img(path) {
  let i = D.img[path];
  if (!i) { i = new Image(); i.src = 'assets/' + path; D.img[path] = i; }
  return i.complete && i.naturalWidth ? i : null;
}
function durations(id, anim) { const e = D.idx[id]; return e && e[anim] ? e[anim].map(x => Math.max(50, x)) : []; }
function frame(id, anim, ms) {
  let du = durations(id, anim);
  if (!du.length && anim !== 'idle') { anim = 'idle'; du = durations(id, anim); }
  if (!du.length) return null;
  const total = du.reduce((a, b) => a + b, 0);
  let t = ms % Math.max(1, total), k = 0;
  while (k < du.length - 1 && t >= du[k]) { t -= du[k]; k++; }
  return img('sprites/' + id + '/' + anim + '_' + k + '.png');
}
const sprite = id => img('sprites/' + id + '/idle_0.png');
// sprites de dos origenes (vpet: miran a la izquierda; "Digimon Up": a la derecha y con hueco para el ataque):
// se colocan por su CUERPO, lo visible del primer fotograma quieto
const facesRight = id => !!(D.idx[id] && (D.idx[id].src === 'up' || D.idx[id].face === 'r'));
const bodyCache = {};
function bodyBox(id) {
  if (bodyCache[id]) return bodyCache[id];
  const im = sprite(id); if (!im) return null;
  const cv = document.createElement('canvas'); cv.width = im.width; cv.height = im.height;
  const x = cv.getContext('2d'); x.drawImage(im, 0, 0);
  const a = x.getImageData(0, 0, im.width, im.height).data;
  let x0 = im.width, y0 = im.height, x1 = -1, y1 = -1;
  for (let y = 0; y < im.height; y++) for (let xx = 0; xx < im.width; xx++) if (a[(y * im.width + xx) * 4 + 3] >= 160) { if (xx < x0) x0 = xx; if (xx > x1) x1 = xx; if (y < y0) y0 = y; y1 = y; }
  return bodyCache[id] = x1 < 0 ? [0, 0, im.width - 1, im.height - 1] : [x0, y0, x1, y1];
}
const STAGE_SIZE = [0.40, 0.52, 0.66, 0.80, 0.90, 1.0, 1.08];
const stageSize = id => { const g = digi(id); return STAGE_SIZE[g ? Math.max(0, Math.min(6, g.stage)) : 2] * (g ? g.size : 1); };
/** {x, y, w, h, body:[l,t,r,b]}: el cuerpo mide bodyH, centrado en cx y con los pies en ground. */
function place(id, im, cx, ground, bodyH) {
  const bb = bodyBox(id) || [0, 0, im.width - 1, im.height - 1], sc = bodyH / Math.max(1, bb[3] - bb[1] + 1);
  const x = cx - (bb[0] + bb[2] + 1) / 2 * sc, y = ground - (bb[3] + 1) * sc;
  return { x, y, w: im.width * sc, h: im.height * sc, sc, body: [x + bb[0] * sc, y + bb[1] * sc, x + (bb[2] + 1) * sc, y + (bb[3] + 1) * sc] };
}
function drawPlaced(c, im, p, cx, flip) {
  c.save();
  if (flip) { c.translate(cx, 0); c.scale(-1, 1); c.translate(-cx, 0); }
  c.drawImage(im, p.x, p.y, p.w, p.h);
  c.restore();
}
const pad2 = n => String(n).padStart(2, '0');

// ------------------------------------------------------------------ juego
const G = {
  CALL_TIMEOUT: 7200, RECALL_AFTER: 3600, MAX_POOPS: 8,
  SLEEP_HOUR: [0, 21, 21, 22, 23, 1, 1], WAKE_HOUR: [0, 8, 8, 8, 8, 8, 8],
  EVO_TIME: [600, 6 * 3600, 24 * 3600, 36 * 3600, 48 * 3600, 72 * 3600, 96 * 3600],
  HUNGER_TIME: [180, 2880, 3840, 4320, 4800, 5760, 5760],
  STR_TIME: [180, 3840, 4800, 5760, 5760, 6720, 6720],
  EFFORT_TIME: [360, 5760, 7680, 8640, 9600, 11520, 11520],
  POOP_TIME: [180, 2880, 5760, 7200, 8640, 8640, 8640],
  MIN_WEIGHT: [5, 10, 20, 30, 40, 50, 60],
  LEVEL_CAP: [5, 10, 20, 35, 50, 70, 99],
  BASE_POWER: [50, 120, 300, 700, 1500, 3000, 5200],
  TIER_PCT: [100, 125, 155, 190],
  TIER: [0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,0,0,1,1,1,0,0,0,0,0,0,0,0,1,0,1,0,1,0,0,1,1,0,0,1,1,0,0,1,0,0,0,0,1,1,0,0,1,0,0,0,1,0,0,2,0,0,1,2,1,0,1,0,0,0,1,0,1,0,1,1,1,2,1,3,3,2,1,0,1,2,1,1,2,1,1,0,0,2,2,0,0,1,0,2,2,1,1,1,2,1,1,2,2,2,3,3,2,2,2,2,3,2,3,3,3,1,2],
  TIER_NAME: ['', 'Fuerte', 'Muy fuerte', 'Legendario'],
  EV_NONE: 0, EV_POOP: 1, EV_WAKE: 2, EV_CALL: 3, EV_CARE_MISTAKE: 4, EV_EVOLVED: 5, EV_DIED: 6,
  clockOffset: 0,
};
G.tier = id => G.TIER[id] || 0;
G.levelCap = id => G.LEVEL_CAP[Math.min(digi(id) ? digi(id).stage : 0, 6)];
G.power = (id, lvl) => {
  const st = Math.min(digi(id) ? digi(id).stage : 0, 6);
  lvl = Math.max(1, Math.min(lvl, G.LEVEL_CAP[st]));
  return Math.round(G.BASE_POWER[st] * G.TIER_PCT[G.tier(id)] / 100 * (1 + (lvl - 1) * 0.05));
};
G.xpFor = l => l <= 20 ? 100 * l : l <= 50 ? 2000 + (l - 20) * 200 : 8000 + (l - 50) * 500;
G.realClockSec = () => { const d = new Date(); return d.getHours() * 3600 + d.getMinutes() * 60 + d.getSeconds(); };
G.clockSec = () => (((G.realClockSec() + G.clockOffset) % 86400) + 86400) % 86400;
G.trainingText = t => t % 10 === 0 ? String(t / 10 | 0) : (t / 10 | 0) + ',' + (t % 10);
G.attrBonus = (a, b) => {
  const beats = { Vaccine: 'Virus', Virus: 'Data', Data: 'Vaccine' };
  if (beats[a] === b) return 15;
  if (beats[b] === a) return -15;
  return 0;
};
G.winChance = (idA, strA, lvlA, trA, sickA, idB, strB, lvlB, bonusB) => {
  const a = digi(idA), b = digi(idB);
  if (!a || !b) return 50;
  const pA = G.power(idA, lvlA), pB = G.power(idB, lvlB);
  if (pA >= pB * 1.10) return 100;     // un 10% mas de poder: gana siempre
  if (pB >= pA * 1.10) return 0;
  const c = 50 + Math.round(90 * (pA - pB) / (pA + pB)) + 3 * (strA - strB) + (b.stage <= 1 && a.stage > b.stage ? 10 : 0)
    + G.attrBonus(a.attr, b.attr) + (trA > 160 ? 5 : 0) - (sickA ? 20 : 0) - bonusB;
  return Math.max(5, Math.min(95, c));
};
G.jogressTarget = (a, b) => { for (const j of D.jogress) if ((j[0] === a && j[1] === b) || (j[0] === b && j[1] === a)) return j[2]; return -1; };
const rnd = n => Math.floor(Math.random() * n);

const FIELDS = ['id', 'hunger', 'strength', 'poops', 'sick', 'lightsOn', 'careMistakes', 'overfeed', 'training', 'battlesStage', 'winsStage',
  'battlesTotal', 'winsTotal', 'age', 'weight', 'evoTimer', 'hungerTimer', 'strengthTimer', 'poopTimer', 'ageTimer', 'callTimer', 'calling',
  'dead', 'homeBg', 'areaUnlocked', 'areaCur', 'areaWins', 'digimentals', 'level', 'xp', 'pendingEvolution', 'frozen', 'lastRealMs', 'effort', 'effortTimer'];

class Pet {
  constructor() {
    Object.assign(this, { id: -1, hunger: 0, strength: 0, poops: 0, sick: 0, lightsOn: 1, careMistakes: 0, overfeed: 0, training: 0,
      battlesStage: 0, winsStage: 0, battlesTotal: 0, winsTotal: 0, age: 0, weight: 0, evoTimer: 0, hungerTimer: 0, strengthTimer: 0,
      poopTimer: 0, ageTimer: 0, callTimer: 0, calling: 0, dead: 0, homeBg: 9, areaUnlocked: 0, areaCur: 0, areaWins: 0, digimentals: 0,
      level: 1, xp: 0, pendingEvolution: -1, frozen: 0, lastRealMs: 0, effort: 0, effortTimer: 0, lastXp: 0, lastLevelUp: false, trainBoost: 0, lastWasArmor: false });
  }
  hasPet() { return this.id >= 0; }
  stage() { const d = digi(this.id); return d ? d.stage : 0; }
  st() { return Math.min(this.stage(), 6); }
  power() { return G.power(this.id, this.level); }
  levelCap() { return G.levelCap(this.id); }
  atLevelCap() { return this.level >= this.levelCap(); }
  xpForNext() { return G.xpFor(this.level); }
  gainXp(n) {
    this.lastLevelUp = false;
    if (this.atLevelCap()) { this.xp = 0; return; }
    this.xp += n;
    while (!this.atLevelCap() && this.xp >= this.xpForNext()) { this.xp -= this.xpForNext(); this.level++; this.lastLevelUp = true; }
    if (this.atLevelCap()) this.xp = 0;
  }
  newEgg(eggId) {
    const keep = this.id >= 0 || this.lastRealMs !== 0;
    const bg = keep ? this.homeBg : 9, areaU = keep ? this.areaUnlocked : 0, ments = keep ? this.digimentals : 0;
    Object.assign(this, { id: eggId, hunger: 4, strength: 4, poops: 0, sick: 0, lightsOn: 1, careMistakes: 0, overfeed: 0, training: 0,
      battlesStage: 0, winsStage: 0, battlesTotal: 0, winsTotal: 0, age: 0, weight: G.MIN_WEIGHT[0], evoTimer: 0, hungerTimer: 0,
      strengthTimer: 0, poopTimer: 0, ageTimer: 0, callTimer: 0, calling: 0, dead: 0, homeBg: bg, areaUnlocked: areaU, areaCur: 0,
      areaWins: 0, digimentals: ments, level: 1, xp: 0, pendingEvolution: -1, frozen: 0, lastRealMs: Date.now(), effort: 0, effortTimer: 0 });
  }
  evolutionSeconds() { return G.EVO_TIME[this.st()]; }
  evolutionRemaining() {
    const d = digi(this.id);
    if (this.dead || !d || !d.evo.length) return -1;
    return Math.max(0, this.evolutionSeconds() - this.evoTimer);
  }
  isSleepTime(clock) {
    if (clock === undefined) clock = G.clockSec();
    if (this.stage() === 0) return false;
    const h = clock / 3600 | 0, sl = G.SLEEP_HOUR[this.st()], wk = G.WAKE_HOUR[this.st()];
    return sl < wk ? (h >= sl && h < wk) : (h >= sl || h < wk);
  }
  isAsleep() { return this.isSleepTime() && !this.lightsOn; }
  canBattle() { return this.stage() >= 1; }
  startCall(why) { if (this.calling) return; this.calling = why; this.callTimer = 0; }
  evolutionCandidate() {
    const d = digi(this.id);
    if (!d) return -1;
    const win = this.battlesStage > 0 ? (this.winsStage * 100 / this.battlesStage | 0) : 0;
    for (const e of d.evo) {
      const [minCM, maxCM, minTr, maxTr, minB, minW] = e.c, minE = e.c[6] || 0;
      if (this.careMistakes < minCM) continue;
      if (maxCM >= 0 && this.careMistakes > maxCM) continue;
      if (this.training < minTr * 10) continue;
      if (maxTr >= 0 && this.training >= (maxTr + 1) * 10) continue;
      if (this.battlesStage < minB) continue;
      if (minB > 0 && win < minW) continue;
      if (this.effort < minE) continue;
      return e.to;
    }
    return -1;
  }
  applyEvolution() {
    if (this.pendingEvolution < 0) return;
    this.id = this.pendingEvolution; this.pendingEvolution = -1;
    Object.assign(this, { careMistakes: 0, training: 0, overfeed: 0, battlesStage: 0, winsStage: 0, evoTimer: 0, hunger: 4, strength: 4, calling: 0, sick: 0, level: 1, xp: 0, effort: 0, effortTimer: 0 });
    this.weight = Math.max(this.weight, G.MIN_WEIGHT[this.st()]);
    if (this.isSleepTime()) { this.lightsOn = 0; this.callTimer = 0; }
  }
  secondTick(clock) {
    if (this.dead || this.id < 0) return G.EV_NONE;
    let ev = G.EV_NONE;
    const asleep = this.isSleepTime(clock), st = this.st();
    if (asleep && this.lightsOn && !this.calling && this.callTimer < G.CALL_TIMEOUT) { this.startCall(3); ev = G.EV_CALL; }
    if (!asleep && this.calling === 3) this.calling = 0;
    if (!asleep && !this.calling) this.callTimer = 0;
    if (!asleep && !this.lightsOn && clock === G.WAKE_HOUR[st] * 3600) { this.lightsOn = 1; ev = Math.max(ev, G.EV_WAKE); }
    if (!asleep) {
      if (++this.hungerTimer >= G.HUNGER_TIME[st]) {
        this.hungerTimer = 0;
        if (this.hunger > 0) this.hunger--;
        if (this.hunger === 0) { this.startCall(1); ev = Math.max(ev, G.EV_CALL); }
      }
      if (++this.strengthTimer >= G.STR_TIME[st]) {
        this.strengthTimer = 0;
        if (this.strength > 0) this.strength--;
        if (this.strength === 0) { this.startCall(2); ev = Math.max(ev, G.EV_CALL); }
      }
      if (++this.effortTimer >= G.EFFORT_TIME[st]) { this.effortTimer = 0; if (this.effort > 0) this.effort--; }
      if (++this.poopTimer >= G.POOP_TIME[st]) {
        this.poopTimer = 0;
        if (this.poops < G.MAX_POOPS) this.poops++;
        if (this.weight > G.MIN_WEIGHT[st]) this.weight--;
        ev = Math.max(ev, G.EV_POOP);
      }
    }
    this.evoTimer++;
    if (this.calling && ++this.callTimer >= G.CALL_TIMEOUT) {
      this.careMistakes++;
      const why = this.calling;
      this.calling = 0;
      ev = Math.max(ev, G.EV_CARE_MISTAKE);
      if (why === 1) this.hungerTimer = Math.max(0, G.HUNGER_TIME[st] - G.RECALL_AFTER);
      if (why === 2) this.strengthTimer = Math.max(0, G.STR_TIME[st] - G.RECALL_AFTER);
    }
    if (++this.ageTimer >= 86400) { this.ageTimer = 0; this.age++; }
    const evoT = this.evolutionSeconds();
    if (evoT > 0 && this.evoTimer >= evoT && this.pendingEvolution < 0) {
      const to = this.evolutionCandidate();
      if (to >= 0) { this.pendingEvolution = to; ev = G.EV_EVOLVED; }
      else { this.evoTimer = 0; this.careMistakes = 0; }
    }
    if (this.careMistakes >= 20) { this.dead = 1; ev = G.EV_DIED; }
    return ev;
  }
  catchUp() {
    const now = Date.now();
    if (!this.lastRealMs || this.id < 0 || this.frozen) { this.lastRealMs = now; return G.EV_NONE; }
    let secs = Math.floor((now - this.lastRealMs) / 1000);
    if (secs <= 0) return G.EV_NONE;
    secs = Math.min(secs, 14 * 86400);
    let clock = ((G.clockSec() - secs % 86400) + 86400) % 86400, ev = G.EV_NONE, done = 0;
    for (; done < secs; done++) {
      clock = (clock + 1) % 86400;
      ev = Math.max(ev, this.secondTick(clock));
      if (this.pendingEvolution >= 0 || this.dead) { done++; break; }
    }
    this.lastRealMs += done * 1000;
    if (done >= secs) this.lastRealMs = now;
    return ev;
  }
  feedMeat() { if (this.isAsleep() || this.dead || this.hunger >= 4) return false; this.hunger++; this.weight++; if (this.calling === 1) this.calling = 0; return true; }
  feedProtein() { if (this.isAsleep() || this.dead || this.strength >= 4) return false; this.strength++; this.weight += 2; if (this.calling === 2) this.calling = 0; return true; }
  clean() { this.poops = 0; }
  heal() { if (!this.sick) return false; this.sick = 0; return true; }
  toggleLight() { this.lightsOn = this.lightsOn ? 0 : 1; if (!this.lightsOn && this.calling === 3) this.calling = 0; }
  addTraining(power) {
    const STR = [0, 0, 1, 1, 2], EFF = [0, 2, 4, 6, 10], BOOST = [0, 0, 4, 8, 12];
    power = Math.max(1, Math.min(4, power));
    this.training += EFF[power];
    this.strength = Math.min(4, this.strength + STR[power]);
    this.trainBoost = BOOST[power];
    this.gainXp(power * G.BASE_POWER[this.st()] / 20 | 0);
    if (this.weight > G.MIN_WEIGHT[this.st()] + 1) this.weight -= 2;
    if (this.calling === 2 && this.strength > 0) this.calling = 0;
  }
  battleAgainst(enemyId, enemyLevel, bonus, area) {
    const wc = G.winChance(this.id, this.strength, this.level, this.training, !!this.sick, enemyId, 2, enemyLevel, bonus);
    const chance = wc >= 100 || wc <= 0 ? wc : Math.min(95, wc + this.trainBoost);
    return this.battleResult(enemyId, enemyLevel, bonus, area, rnd(100) < chance);
  }
  battleResult(enemyId, enemyLevel, bonus, area, win) {
    this.trainBoost = 0;
    this.battlesStage++; this.battlesTotal++;
    if (win) { this.winsStage++; this.winsTotal++; }
    if (this.effort < 4) { this.effort++; this.effortTimer = 0; }
    if (this.weight > G.MIN_WEIGHT[this.st()] + 3) this.weight -= 4;
    if (this.strength > 0) this.strength--;
    if (!win && (this.battlesStage - this.winsStage) % 3 === 0) this.sick = 1;
    if (area) this.training += 5;
    const ep = G.power(enemyId, enemyLevel);
    this.lastXp = win ? (ep * 3 / 10 | 0) + bonus * 5 : Math.max(1, ep / 30 | 0);
    this.gainXp(this.lastXp);
    return win;
  }
  rollDigimental(pct) {
    if (rnd(100) >= pct) return -1;
    const miss = []; for (let i = 0; i < 14; i++) if (!(this.digimentals & (1 << i))) miss.push(i);
    if (!miss.length) return -1;
    const got = miss[rnd(miss.length)];
    this.digimentals |= 1 << got;
    return got;
  }
  armorTarget() { for (const a of D.armor) if (a[0] === this.id && (this.digimentals & (1 << a[1]))) return a[2]; return -1; }
  armorEvolve() {
    for (const a of D.armor) if (a[0] === this.id && (this.digimentals & (1 << a[1]))) {
      this.digimentals &= ~(1 << a[1]); this.pendingEvolution = a[2]; this.lastWasArmor = true; return true;
    }
    return false;
  }
  toJson() { const o = {}; for (const f of FIELDS) o[f] = this[f]; return o; }
  fromJson(o) { for (const f of FIELDS) if (o && o[f] !== undefined) this[f] = o[f]; return this; }
  clone() { return new Pet().fromJson(this.toJson()); }
}
