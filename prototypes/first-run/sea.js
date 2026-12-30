// PROTOTYPE. A canvas copy of PaperSea.kt, so the first run is judged against Sip's real sea.
const hex = h => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16));
const mix = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
const css = (c, a = 1) => `rgba(${c.map(Math.round).join(',')},${a})`;
const BLACK = [0, 0, 0], MIST = hex('#AFCAD0'), SEA = hex('#366576'), DEEP = hex('#17333F'), NIGHT = hex('#0A202A'), SAND = hex('#F1DDB8');
const DAWN_SKY = [mix(NIGHT, BLACK, .4), NIGHT, mix(DEEP, SEA, .3)];
const WIN_SKY = [mix(NIGHT, BLACK, .4), NIGHT, mix(DEEP, SAND, .28)];
const DUSK_SKY = [mix(NIGHT, BLACK, .45), mix(NIGHT, BLACK, .25), mix(NIGHT, DEEP, .3)];
const STOPS = [[0, mix(SEA, MIST, .18)], [.3, SEA], [.65, DEEP], [.88, NIGHT], [1, mix(NIGHT, BLACK, .35)]];

const seaSheets = n => Array.from({ length: n }, (_, i) => {
  const at = i / (n - 1), end = Math.max(1, STOPS.findIndex(s => s[0] >= at));
  const [f, a] = STOPS[end - 1], [t, b] = STOPS[end];
  return mix(a, b, (at - f) / (t - f));
});
const nightSheets = n => Array.from({ length: n }, (_, i) => mix(mix(DEEP, SEA, .12), mix(NIGHT, BLACK, .3), i / (n - 1)));

const scene = (sky, sheets, top, bottom, small, large, rise, motion, seed, disc, boat) => ({ sky, sheets, top, bottom, small, large, rise, motion, seed, disc, boat });
const SEAS = {
  welcome: scene(DAWN_SKY, seaSheets(9), .42, .93, 7, 38, 30, 1, 5, [.52, .41, 62, SAND], [3, .36]),
  dawn: scene(DAWN_SKY, seaSheets(10), .6, .95, 7, 38, 40, 1, 0, [.8, .585, 34, SAND], [3, .24]),
  morning: scene(DAWN_SKY, seaSheets(8), .15, .43, 5, 24, 12, .7, 1, [.74, .15, 24, SAND], [3, .3]),
  night: scene(DUSK_SKY, nightSheets(7), .68, .95, 6, 26, 14, .55, 2, [.86, .655, 16, mix(SAND, MIST, .5)], [2, .3]),
  low: scene(DAWN_SKY, seaSheets(5), .84, .96, 6, 18, 10, .6, 4),
  dusk: scene(DUSK_SKY, nightSheets(3), .9, .97, 5, 14, 0, 0, 6),
  win: scene(WIN_SKY, seaSheets(11).map((c, i) => mix(c, SAND, Math.max(0, .3 - i * .1))), .42, .93, 7, 40, 30, .9, 3, [.5, .4, 72, SAND], [4, .5]),
};

const PAGE = 440, SIDE = 90;
const breath = ms => { const at = ms % 10000, p = at < 4000 ? at / 4000 : 1 - (at - 4000) / 6000; return p * p * (3 - 2 * p); };
const sheetOf = (w, h) => { const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(w)); c.height = Math.max(1, Math.round(h)); return c; };

const grain = (() => {
  const c = sheetOf(256, 256), g = c.getContext('2d'), d = g.createImageData(256, 256);
  for (let i = 0; i < d.data.length; i += 4) {
    const v = Math.random() < .5 ? 255 : 0;
    d.data[i] = d.data[i + 1] = d.data[i + 2] = v;
    d.data[i + 3] = Math.random() * 13 + (Math.random() < 1 / 30 ? 24 : 0);
  }
  g.putImageData(d, 0, 0);
  return c;
})();
function paper(g, w, h) {
  g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.globalCompositeOperation = 'source-atop';
  g.fillStyle = g.createPattern(grain, 'repeat'); g.fillRect(0, 0, w, h); g.restore();
}

function cutSheet(color, wave, seed, line, band, reach, px) {
  const pad = Math.ceil(wave * 2 + 50), c = sheetOf((PAGE + SIDE * 2) * px, (pad + reach) * px), g = c.getContext('2d');
  const f = .0088 - .0035 * Math.min(1, wave / 46), ph = seed * 2.13;
  const crest = x0 => {
    const x = x0 + Math.sin(x0 * f + ph) * (.38 / f);
    return pad + wave * (.72 * Math.sin(x * f + ph) + .3 * Math.sin(x * f * 2.13 + ph * 1.7) + .07 * Math.sin(x * f * 4.7 + ph * .6)) + Math.sin(x0 * .07 + ph) * .35;
  };
  const p = new Path2D(), W = c.width, H = c.height;
  p.moveTo(0, crest(0) * px);
  for (let x = 3; x * px <= W + 3; x += 3) p.lineTo(x * px, crest(x) * px);
  p.lineTo(W, H); p.lineTo(0, H); p.closePath();
  g.fillStyle = css(color);
  g.shadowColor = 'rgba(4,14,20,.6)'; g.shadowBlur = 22 * px; g.shadowOffsetY = -9 * px;
  g.fill(p);
  g.shadowColor = 'transparent';
  g.save(); g.translate(0, -1.6 * px); g.fillStyle = css(mix(color, MIST, .2)); g.fill(p); g.restore();
  const l = g.createLinearGradient(0, (pad - wave) * px, 0, (pad + wave + band) * px);
  l.addColorStop(0, css(mix(color, MIST, .17))); l.addColorStop(.3, css(color)); l.addColorStop(1, css(mix(color, BLACK, .34)));
  g.fillStyle = l; g.fill(p);
  paper(g, W, H);
  return { c, top: line - pad, crest };
}

function cutBoat(px) {
  const s = 1.3 * px, c = sheetOf(80 * px, 52 * px), g = c.getContext('2d');
  const fold = (color, ...pts) => { g.beginPath(); for (let i = 0; i < pts.length; i += 2) g.lineTo(pts[i] * s, pts[i + 1] * s); g.closePath(); g.fillStyle = css(color); g.fill(); };
  fold(MIST, 29, 3, 29, 22, 15, 22);
  fold(mix(MIST, SEA, .45), 29, 3, 43, 22, 29, 22);
  fold(mix(MIST, SEA, .2), 4, 20, 29, 20, 29, 34, 13, 34);
  fold(mix(MIST, SEA, .7), 29, 20, 54, 20, 45, 34, 29, 34);
  return c;
}

function cutScene(sea, width, height) {
  const px = width / PAGE, H = PAGE * height / width, n = sea.sheets.length, span = sea.bottom - sea.top;
  const line = i => H * (sea.top + span * (i / (n - 1)) ** 1.25), wave = i => sea.small + i / (n - 1) * (sea.large - sea.small);
  const sheets = sea.sheets.map((color, i) => {
    const y = line(i), reach = i === n - 1 ? H - y + sea.rise + 60 : line(i + 1) - y + wave(i + 1) * 2 + sea.rise + 60;
    return cutSheet(color, wave(i), i + 1.3 + sea.seed, y, H * span / n * 1.9, reach, px);
  });
  const sky = sheetOf(width, height), g = sky.getContext('2d'), l = g.createLinearGradient(0, 0, 0, height * .6);
  sea.sky.forEach((c, i) => l.addColorStop(i / 2, css(c)));
  g.fillStyle = l; g.fillRect(0, 0, width, height); paper(g, width, height);
  let disc;
  if (sea.disc) {
    const [, , r, color] = sea.disc, m = r * 2.5 * px;
    disc = sheetOf(m * 2, m * 2);
    const d = disc.getContext('2d');
    for (let ring = 2; ring >= 0; ring--) { d.fillStyle = css(color, ring ? .07 / ring : 1); d.beginPath(); d.arc(m, m, r * (1 + .34 * ring) * px, 0, 7); d.fill(); }
    paper(d, disc.width, disc.height);
  }
  let rest = 0;
  if (sea.boat) { const next = sheets[sea.boat[0] + 1]; rest = next.top + next.crest(PAGE * sea.boat[1] + SIDE) - 30; }
  return { sea, px, H, sky, disc, boat: sea.boat && cutBoat(px), rest, sheets };
}

function drawScene(g, art, ms) {
  const { sea, px, H } = art, w = ms / 1000 * 4, b = sea.motion ? breath(ms) : .3, m = sea.motion, last = art.sheets.length - 1;
  const place = (c, x, y, deg = 0, sx = 0, sy = 0) => {
    g.save(); g.scale(px, px); g.translate(x, y); g.rotate(deg * Math.PI / 180); g.translate(sx, sy); g.scale(1 / px, 1 / px); g.drawImage(c, 0, 0); g.restore();
  };
  g.drawImage(art.sky, 0, 0);
  if (art.disc) { const [x, y, r] = sea.disc; place(art.disc, PAGE * x - r * 2.5, H * y - r * 2.5 - b * sea.rise * .3); }
  art.sheets.forEach((s, i) => {
    const d = i / last, sx = Math.sin(w * (.17 + .05 * (i % 3)) + i * 1.7) * (7 + d * 30) * m;
    const sy = Math.sin(w * .42 + i * .9) * (1 + d * 3) * m + (.5 - b) * sea.rise * (.25 + .75 * d);
    place(s.c, PAGE / 2 + sx, s.top + sy, Math.sin(w * .2 + i * 1.3) * .2 * m, -(PAGE / 2 + SIDE));
    if (sea.boat && i === sea.boat[0]) place(art.boat, PAGE * sea.boat[1] + sx * .6, art.rest + sy + Math.sin(w * .8) * 1.8 + 22, Math.sin(w * .6) * 3.4, -40, -34);
  });
}

/** Shows one sea behind the phone and melts into the next. */
class SeaView {
  constructor(canvas) {
    this.canvas = canvas; this.g = canvas.getContext('2d'); this.arts = {}; this.still = matchMedia('(prefers-reduced-motion: reduce)').matches;
    new ResizeObserver(() => this.size()).observe(canvas);
    let last = 0;
    const loop = at => { requestAnimationFrame(loop); if (at - last < 30 || document.hidden) return; last = at; this.draw(at); };
    requestAnimationFrame(loop);
  }
  size() {
    const r = Math.min(devicePixelRatio || 1, 1.6), w = Math.round(this.canvas.clientWidth * r), h = Math.round(this.canvas.clientHeight * r);
    // A phone's address bar sliding away shouldn't recut the whole sea.
    if (!w || (w === this.canvas.width && Math.abs(h - this.canvas.height) < 2)) return;
    this.canvas.width = w; this.canvas.height = h; this.arts = {};
  }
  art(name) { return this.arts[name] ||= cutScene(SEAS[name], this.canvas.width, this.canvas.height); }
  /** Cuts scenes ahead, one at a time, so no page waits for its sea. */
  warm(names) { names.forEach((n, i) => setTimeout(() => this.canvas.width > 1 && this.art(n), 300 + i * 160)); }
  show(name) { if (name === this.now) return; this.before = this.now; this.now = name; this.since = performance.now(); }
  draw(at) {
    if (!this.now || this.canvas.width < 2) return;
    const ms = this.still ? 2500 : performance.timeOrigin + at, t = Math.min(1, (performance.now() - this.since) / 1100);
    if (this.before && t < 1) drawScene(this.g, this.art(this.before), ms);
    const top = this.art(this.now);
    if (this.before && t < 1) {
      this.mid ||= sheetOf(1, 1);
      if (this.mid.width !== this.canvas.width || this.mid.height !== this.canvas.height) { this.mid.width = this.canvas.width; this.mid.height = this.canvas.height; }
      drawScene(this.mid.getContext('2d'), top, ms);
      this.g.globalAlpha = t * t * (3 - 2 * t); this.g.drawImage(this.mid, 0, 0); this.g.globalAlpha = 1;
    } else drawScene(this.g, top, ms);
  }
}
