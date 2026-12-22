// Film jest czystą funkcją czasu: render(t) ustawia cały kadr dla sekundy t (bez zegarów), więc render jest powtarzalny.
const $ = id => document.getElementById(id), DUR = 29;
const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x)), mix = (a, b, k) => a + (b - a) * k;
function bez(x1, y1, x2, y2) {
  const f = (a, b, s) => ((1 - 3 * b + 3 * a) * s + (3 * b - 6 * a)) * s * s + 3 * a * s;
  return x => { if (x <= 0) return 0; if (x >= 1) return 1; let lo = 0, hi = 1, s = x;
    for (let i = 0; i < 24; i++) { s = (lo + hi) / 2; f(x1, x2, s) < x ? lo = s : hi = s; } return f(y1, y2, s); };
}
const IO = bez(.72, 0, .14, 1), OUT = bez(.16, 1, .3, 1), IN = bez(.6, 0, .9, .35), SOFT = bez(.4, 0, .2, 1);
const P = (t, a, d, e = OUT) => e(clamp((t - a) / d));
const back = x => x <= 0 ? 0 : x >= 1 ? 1 : 1 - Math.exp(-6.2 * x) * Math.cos(9 * x) * (1 - x);   // sprężyna z lekkim odbiciem
const show = (el, o) => { el.style.display = o > .002 ? "block" : "none"; el.style.opacity = o; };

// --- kamera: każde ujęcie ma własny powolny dryf, a przejście miesza dwa dryfy (prędkość nigdy nie skacze) ---
// cx,cy – punkt okna (px logiczne), z – powiększenie, sx,sy – gdzie ten punkt leży w kadrze, rx,ry,rz – pochylenie
const S = (t, d, end, a, b) => ({ t, d, end, a: { cx: 450, cy: 0, z: 1.14, sx: 540, sy: 610, rx: 0, ry: 0, rz: 0, ...a }, b });
const SHOTS = [
  S(2.3, 0, 3.9, { cx: 28, cy: 27, z: 30, sy: 800, rz: -9 }, { z: 25, rz: -3 }),
  S(3.35, 1.25, 5.0, { cy: 0, z: 1.12, sy: 620, rx: 7 }, { z: 1.16, rx: 4 }),
  S(4.5, 1.0, 6.2, { cx: 757, cy: 250, z: 2.8, sx: 540, sy: 1130, ry: -9 }, { cy: 300, z: 3.0, ry: -3 }),
  S(5.85, .85, 7.2, { cx: 400, cy: 30, z: 2.05, sx: 540, sy: 900, rx: 5 }, { cx: 470, z: 2.15 }),
  S(7.2, 1.15, 8.7, { z: 1.12, sy: 620, ry: -7, rx: 3 }, { z: 1.14, ry: -4 }),
  S(8.5, 1.0, 10.6, { z: 1.13, sy: 610, ry: 4 }, { z: 1.25, ry: -3, sy: 590 }),
  S(10.15, .95, 11.8, { cx: 706, cy: 64, z: 5.4, sy: 1020, rz: 2 }, { z: 6.0, rz: 0 }),
  S(11.55, .85, 14, { cx: 524, cy: 262, z: 2.62, sy: 1160, ry: -8, rx: 3 }, { z: 2.78, ry: 1, cy: 240 }),
  S(13.85, .9, 15.8, { cx: 690, cy: 440, z: 2.15, sx: 540, sy: 1180, ry: 11 }, { z: 2.28, ry: 3 }),
  S(15.5, .8, 17.4, { cx: 736, cy: 320, z: 2.95, sx: 540, sy: 1290, ry: -7 }, { z: 3.08, ry: 1 }),
  S(17.1, .95, 20.4, { cx: 450, cy: 205, z: 1.55, sy: 1010, rx: 9 }, { z: 1.68, rx: 2 }),
  S(20.15, .95, 22.9, { cx: 438, cy: 300, z: 1.34, sy: 1010, rx: 0 }, { cy: 580, z: 1.42 }),
  S(22.55, .95, 24, { cx: 450, cy: 650, z: .5, sy: -520, rx: -38 }, { sy: -640 }),
];
const KEYS = ["cx", "cy", "z", "sx", "sy", "rx", "ry", "rz"];
function path(s, t) { const k = (t - s.t) / (s.end - s.t), o = {};
  for (const q of KEYS) o[q] = s.b && s.b[q] != null ? mix(s.a[q], s.b[q], clamp(k, -.5, 1.35)) : s.a[q]; return o; }
function cam(t) {
  let c = path(SHOTS[0], t);
  for (const s of SHOTS.slice(1)) {
    if (t <= s.t) break;
    const n = path(s, t), w = IO(clamp((t - s.t) / s.d)), z = Math.exp(mix(Math.log(c.z), Math.log(n.z), w)), o = {};
    // przy dużej zmianie skali środek podąża za zoomem (jak prawdziwy najazd), przy małej – zwykłe przejście
    const r = Math.abs(Math.log(n.z / c.z)), wz = r > .02 ? (1 / z - 1 / c.z) / (1 / n.z - 1 / c.z) : w, wp = mix(w, wz, clamp(r / 1.2));
    for (const q of KEYS) o[q] = mix(c[q], n[q], q === "cx" || q === "cy" ? wp : w);
    o.z = z; c = o;
  }
  return c;
}

// --- napisy: [od, do, y, rozmiar, linie, klasa]; słowa wchodzą zza maski jedno po drugim; * = przygaszone ---
const CAPS = [
  [-.3, 1.26, 232, 158, ["Ile masz", "otwartych", "kart?"], ""],
  [1.56, 2.2, 262, 214, ["Za dużo."], ""],
  [2.66, 3.4, 1310, 168, ["To jest Luna."], "c"],
  [3.95, 5.95, 262, 122, ["Cały dzień", "w jednym oknie."], ""],
  [6.25, 8.3, 262, 132, ["Przeciągnij", "kartę."], ""],
  [8.62, 10.25, 262, 132, ["Dwie strony", "naraz."], ""],
  [10.55, 11.95, 262, 132, ["*Reklamy", "*i śledzenie?"], ""],
  [12.05, 13.85, 300, 150, ["Zablokowane."], ""],
  [14.15, 15.6, 262, 132, ["Asystent AI", "obok strony."], ""],
  [15.72, 17.2, 262, 132, ["Komunikatory", "też."], ""],
  [18.35, 20.15, 470, 84, ["Kilka liter i gotowe."], ""],
  [20.5, 22.6, 262, 132, ["Zero", "rozpraszaczy."], ""],
  [23.0, 25.25, 270, 108, ["Na Androidzie też."], ""],
  [23.3, 25.25, 400, 44, ["*wersja testowa"], ""],
  [26.0, 99, 930, 210, ["Luna"], "c"],
  [26.55, 99, 1175, 70, ["Za darmo. Bez konta."], "c"],
];
const capEls = CAPS.map(([a, b, y, size, lines, cls]) => {
  const d = document.createElement("div"); d.className = "cap " + cls; d.style.top = y + "px"; d.style.fontSize = size + "px"; const ws = [];
  for (let l of lines) { const dim = l[0] === "*"; if (dim) l = l.slice(1);
    const ln = document.createElement("span"); ln.className = "ln" + (dim ? " dim" : "");
    l.split(" ").forEach((w, i) => { if (i) ln.append(" "); const o = document.createElement("span"); o.className = "w"; const n = document.createElement("i"); n.textContent = w; o.append(n); ln.append(o); ws.push(n); });
    d.append(ln); }
  $("caps").append(d); return { a, b, d, ws };
});
const keys = document.createElement("div"); keys.className = "cap"; keys.style.top = "255px"; keys.innerHTML = '<span class="key">Ctrl</span><span class="key">K</span>'; $("caps").append(keys);
const keyEls = [...keys.querySelectorAll(".key")];

// --- hook: prawdziwa lista 18 otwartych kart, pocięta na wiersze ---
const RH = 100.6, ROWS = [...Array(18)].map((_, i) => { const d = document.createElement("div"); d.className = "row";
  const im = new Image(); im.src = "kadry/karty.jpg"; im.style.top = -(46 + 30 * i) * 1080 / 322 + "px"; d.append(im); $("rows").append(d); return d; });
const PHONES = [1, 3, 2, 4].map(n => { const d = document.createElement("div"); d.className = "ph"; const im = new Image();
  im.src = `../../mobile/fastlane/metadata/android/pl-PL/images/phoneScreenshots/${n}.jpg`; d.append(im); $("phones").append(d); return d; });

// --- kursor: [czas, x, y] w pikselach okna; kliknięcia ---
const CUR = [[5.9, 420, 420], [6.45, 330, 28], [6.75, 330, 28], [7.15, 545, 28], [7.3, 545, 28], [8.35, 455, 930], [8.6, 455, 930], [10.2, 640, 520], [11.2, 703, 70], [11.6, 703, 70],
  [13.6, 640, 200], [14.35, 778, 70], [14.7, 778, 70], [15.55, 800, 129], [15.95, 800, 129], [16.9, 850, 330]];
const CLICKS = [6.6, 11.42, 14.5, 15.72];
function curPos(t) { for (let i = CUR.length - 1; i >= 0; i--) if (t >= CUR[i][0]) { const a = CUR[i], b = CUR[i + 1] || a, k = b === a ? 0 : IO(clamp((t - a[0]) / (b[0] - a[0])));
  const arc = Math.sin(k * Math.PI) * Math.hypot(b[1] - a[1], b[2] - a[2]) * .06; return [mix(a[1], b[1], k) + arc, mix(a[2], b[2], k)]; } return [CUR[0][1], CUR[0][2]]; }

const PALH = [492, 492, 492, 288, 288, 288, 220], PALT = [17.7, 18.3, 18.46, 18.6, 18.76, 18.98, 19.14];
const T3 = (x, y, extra = "") => `translate3d(${x}px,${y}px,0) ${extra}`;

function render(t) {
  // hook: wiersze wpadają na zmianę z lewej i prawej, potem zapadają się w jeden punkt (z którego powstaje księżyc)
  const rows = $("rows"); rows.style.display = t < 2.5 ? "block" : "none";
  if (t < 2.5) {
    const push = 1.16 - .1 * SOFT(clamp(t / 2.4)); rows.style.transform = `rotateX(${mix(24, 5, OUT(clamp((t + .2) / 1.7)))}deg) rotateZ(${mix(-7, -1.5, OUT(clamp((t + .2) / 2)))}deg) scale(${push})`;
    const light = P(t, 1.42, .16, SOFT);
    ROWS.forEach((r, i) => { const k = P(t, -.5 + i * .075, .55), s = i % 2 ? 1 : -1;
      const g = P(t, 1.68 + Math.abs(i - 7) * .012, .56, bez(.5, 0, .75, .6)), y0 = 770 + i * RH - 640 * SOFT(clamp((t + .1) / 1.9));
      r.style.transform = `translate3d(${s * (1 - k) * 1250}px,${mix(y0, 800 - 50, g)}px,${mix((1 - k) * 500, 0, g)}px) scale(${1 - g * .985},${1 - g * .8}) `;
      r.style.opacity = k > .01 ? mix(.85, 1, light) * (1 - P(t, 2.3, .06, SOFT)) : 0; });
  }
  // okno i kamera
  const win = $("win"), on = t >= 2.28 && t < 23.6; win.style.display = on ? "block" : "none";
  $("scrim").style.opacity = t < 2.6 ? 1 - P(t, 2.2, .2, SOFT) : t < 23 ? P(t, 3.9, .5, SOFT) : 1 - P(t, 23, .3, SOFT);
  $("scrim").style.transform = t < 2.6 ? "translateY(140px)" : "none";
  if (on) {
    const c = cam(t), flat = clamp((9 - c.z) / 5), pop = t < 3.3 ? mix(.02, 1, back(clamp((t - 2.28) / .75))) : 1;
    win.style.transform = `translate3d(${c.sx / 3}px,${c.sy / 3}px,0) rotateX(${c.rx * flat}deg) rotateY(${c.ry * flat}deg) rotateZ(${c.rz}deg) scale(${c.z * pop / 3}) translate(${-c.cx}px,${-c.cy}px)`;
    // makro: na start widać tylko logo na czerni – reszta okna wyłania się podczas odjazdu
    const w = P(t, 3.3, .45, SOFT); win.style.background = w > 0 ? "#0c0c0c" : "transparent"; win.style.boxShadow = w > .5 ? "" : "none";
    const lg = $("logo"); show(lg, t < 4.6 ? 1 : 0);
    // ekran główny → widgety z lewej
    const h = P(t, 4.35, .7, IO);
    show($("home"), t < 6.8 ? w * (1 - clamp(h * 1.6)) : 0); $("home").style.transform = T3(-150 * h, 0); $("home").style.clipPath = h > 0 ? "inset(94px 0 0 0)" : "none";
    show($("home_r"), h > 0 && t < 6.8 ? clamp(h * 1.8 - .5) : 0); $("home_r").style.transform = T3(150 * (1 - h), 0); $("home_r").style.clipPath = "inset(94px 292px 0 0)";
    show($("side_r"), h > 0 && t < 6.8 ? 1 : 0); $("side_r").style.transform = T3(300 * (1 - P(t, 4.4, .75)), 0); $("side_r").style.clipPath = "inset(94px 0 0 608px)";
    show($("top_h"), h > 0 && t < 6.8 ? 1 : 0); $("top_h").style.clipPath = "inset(0 0 1206px 0)";
    // karta „Księżyc”
    const m = P(t, 6.6, .22, SOFT); show($("moon"), t < 8.9 ? m : 0);
    // przeciąganie karty: prawdziwa nakładka Luny
    const drop = 8.5; show($("drag0"), t < drop ? P(t, 7.5, .16, SOFT) : 0); show($("drag1"), t < drop ? P(t, 7.88, .14, SOFT) : 0);
    const [cx, cy] = curPos(t), gh = $("ghost"), lift = P(t, 7.3, .25);
    show(gh, t >= 7.3 && t < drop + .16 ? 1 - P(t, drop, .14, SOFT) : 0);
    const vx = curPos(t + .02)[0] - curPos(t - .02)[0];
    gh.style.transform = T3(cx - mix(70, 105, lift), cy - 17 + 0, `rotate(${clamp(vx * .8, -7, 7) - 2.5 * lift}deg) scale(${mix(1, 1.35, lift) * (1 - .25 * P(t, drop, .14, SOFT))})`);
    // podział: górna strona zostaje, Słońce wjeżdża od dołu
    show($("split"), t >= drop && t < 20.6 ? P(t, drop, .14, SOFT) : 0); $("split").style.clipPath = t < 9.3 ? "inset(0 0 604px 0)" : "none";
    const sn = P(t, drop + .04, .75); show($("sun"), t >= drop && t < 9.6 ? 1 : 0); $("sun").style.clipPath = "inset(696px 0 0 0)"; $("sun").style.transform = T3(0, 612 * (1 - sn));
    // tarcza
    const mo = P(t, 11.44, .28) * (1 - P(t, 13.95, .16, SOFT)); show($("menu"), mo); $("menu").style.clipPath = "inset(89px 183px 855px 331px round 12px)";
    $("menu").style.transformOrigin = "703px 89px"; $("menu").style.transform = `scale(${mix(.86, 1, P(t, 11.44, .4))})`;
    // panel AI, potem komunikatory
    const cl = P(t, 17.15, .45, IO), pn = P(t, 14.52, .6) * (1 - cl); const pan = t >= 14.52 && t < 17.62;
    show($("ai"), pan ? Math.min(P(t, 14.52, .14, SOFT), 1 - P(t, 17.3, .2, SOFT)) : 0); $("ai").style.clipPath = "inset(0 326px 0 0)";
    const sw = P(t, 15.74, .42); show($("aip"), pan ? 1 : 0); $("aip").style.clipPath = `inset(92px 0 0 574px)`; $("aip").style.transform = T3(326 * (1 - pn), 0);
    show($("apps"), pan && t > 15.74 ? 1 : 0); $("apps").style.clipPath = `inset(92px 0 0 ${mix(900, 574, sw)}px)`; $("apps").style.transform = T3(326 * (1 - pn), 0);
    // paleta Ctrl+K: każdy klawisz to osobny, prawdziwy stan aplikacji
    let pi = 0; PALT.forEach((x, i) => { if (t >= x) pi = i; }); const pl = $("pal"), po = P(t, 17.7, .3) * (1 - P(t, 20.2, .14, SOFT));
    PAL.forEach((im, i) => show(im, i === pi ? po : 0)); const im = PAL[pi];
    im.style.clipPath = `inset(80px 130px ${1300 - 80 - PALH[pi]}px 130px round 16px)`; im.style.transformOrigin = "450px 80px"; im.style.transform = `scale(${mix(.9, 1, P(t, 17.7, .45))})`;
    // tryb czytania
    const rd = P(t, 20.24, .3, SOFT); show($("reader"), rd); $("reader").style.transform = T3(0, 40 * (1 - P(t, 20.24, .7)));
    // kursor
    const co = P(t, 5.95, .2, SOFT) * (1 - P(t, 8.62, .2, SOFT)) + P(t, 10.4, .2, SOFT) * (1 - P(t, 16.4, .25, SOFT)), cu = $("cur"), sc = 1.75 / Math.pow(c.z, .62);
    let press = 0; for (const k of CLICKS) press = Math.max(press, Math.exp(-Math.pow((t - k) / .06, 2))); if (t > 7.25 && t < drop) press = Math.max(press, P(t, 7.25, .1));
    show(cu, clamp(co)); cu.style.transform = T3(cx - 3, cy - 2, `scale(${sc * (1 - .16 * press)})`);
    const rg = $("ring"); let r = 0; for (const k of CLICKS) if (t >= k && t < k + .5) r = (t - k) / .5; show(rg, r > 0 ? .7 * (1 - r) : 0); rg.style.transform = T3(cx - 20, cy - 20, `scale(${sc * mix(.15, 1.3, OUT(r))})`);
  }
  // telefon: karuzela prawdziwych ekranów z Androida
  const pv = t > 22.7 && t < 26.1; $("phones").style.display = pv ? "block" : "none";
  if (pv) {
    const inn = P(t, 22.75, 1.0), out = P(t, 25.4, .55, IN), u = P(t, 23.75, .75, IO) + P(t, 24.6, .75, IO) + .05 * (t - 23.5);
    PHONES.forEach((d, i) => { const x = i - u, a = Math.min(Math.abs(x), 2.2), s = Math.sign(x);
      d.style.zIndex = 10 - Math.round(a * 3); d.style.filter = `brightness(${clamp(1 - a * .5, .12, 1)})`;
      d.style.transform = `translate3d(${s * (1 - Math.pow(1 - Math.min(a, 1), 1.6)) * 560 + s * Math.max(0, a - 1) * 400}px,${(1 - inn) * 1500 + out * 260 + a * 30}px,${-a * 330 - out * 900}px) rotateY(${-s * Math.min(a, 1) * 34}deg) rotateX(${(1 - inn) * 40}deg)`;
      d.style.opacity = 1 - out; });
  }
  // zakończenie: księżyc wraca
  const en = $("end"); en.style.display = t > 25.6 ? "block" : "none";
  if (t > 25.6) { const k = back(clamp((t - 25.75) / .9)), lg = en.children[0]; lg.style.transform = `scale(${mix(.1, 1, k) * (1 + .012 * (t - 26))}) rotate(${mix(-50, 0, P(t, 25.75, 1))}deg)`; lg.style.opacity = P(t, 25.75, .12, SOFT);
    const b = back(clamp((t - 27.05) / .7)); $("pill").style.opacity = P(t, 27.05, .12, SOFT); $("pill").style.transform = `translateX(-50%) scale(${mix(.7, 1, b)})`; }
  // napisy
  for (const { a, b, d, ws } of capEls) { const vis = t > a - .02 && t < b + .3; d.style.display = vis ? "block" : "none"; if (!vis) continue;
    ws.forEach((w, i) => { const k = P(t, a + i * .075, .55), x = P(t, b + i * .02, .24, IN); w.style.transform = `translateY(${mix(118, 0, k) - 118 * x}%) rotate(${mix(5, 0, k)}deg)`; w.style.transformOrigin = "0 100%"; }); }
  const kv = t > 17.35 && t < 20.5; keys.style.display = kv ? "block" : "none";
  if (kv) keyEls.forEach((e, i) => { const k = back(clamp((t - 17.4 - i * .12) / .5)), pr = Math.exp(-Math.pow((t - 17.68 - i * .03) / .07, 2)), x = P(t, 20.12, .25, IN);
    e.style.transform = `translateY(${mix(90, 0, k) + 10 * pr - 200 * x}px) scale(${mix(.6, 1, k) * (1 - .05 * pr)})`; e.style.opacity = P(t, 17.4 + i * .12, .1, SOFT) * (1 - x); });
  $("glow").style.transform = `translateY(${Math.sin(t * .5) * 60}px)`;
}
// osobne warstwy palety (bez podmiany src, żeby klatka była gotowa od razu)
const PAL = [$("pal")]; for (let i = 1; i < 7; i++) { const im = $("pal").cloneNode(); im.id = "pal_" + i; im.src = `kadry/pal${i}.jpg`; $("pal").after(im); PAL.push(im); }
// ile podklatek potrzeba na rozmycie ruchu: z prędkości kamery i okien szybkiego ruchu elementów
const FAST = [[0, .95], [1.7, 2.75], [4.35, 5.0], [7.3, 8.5], [8.5, 9.1], [14.5, 14.95], [15.7, 16], [17.1, 17.6], [22.6, 25.4], [25.4, 26.2]];
function subs(t) { let v = 0; if (t > 2.28 && t < 23.6) { const a = cam(t), b = cam(t + 1 / 60); for (const [x, y] of [[540, 700], [80, 1800], [1000, 1800]]) {
    const lx = (x - a.sx) / a.z + a.cx, ly = (y - a.sy) / a.z + a.cy; v = Math.max(v, Math.hypot(b.sx + (lx - b.cx) * b.z - x, b.sy + (ly - b.cy) * b.z - y)); } }
  let n = v > 34 ? 8 : v > 14 ? 6 : v > 5 ? 4 : 1; if (FAST.some(([a, b]) => t >= a && t < b)) n = Math.max(n, 5);
  if (CAPS.some(([a, b]) => (t > a && t < a + .32) || (t > b && t < b + .25))) n = Math.max(n, 4); return n; }
window.ready = Promise.all([document.fonts.ready, ...[...document.images].map(i => i.decode())]);
if (!navigator.webdriver) ready.then(() => { const t0 = performance.now(); (function f() { render(((performance.now() - t0) / 1000) % DUR); requestAnimationFrame(f); })(); });
