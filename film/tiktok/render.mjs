// node render.mjs <katalog klatek> [--kadry 0.3,1.2,...]  – klatki 1080×1920 (z podklatkami do rozmycia ruchu)
import { createRequire } from "module"; import fs from "fs"; import path from "path"; import { fileURLToPath } from "url";
const { chromium } = createRequire(import.meta.url)("playwright");
const here = path.dirname(fileURLToPath(import.meta.url)), out = path.resolve(process.argv[2] || "klatki"), FPS = 60, SHUTTER = .5;
const only = process.argv[3] === "--kadry" ? process.argv[4].split(",").map(Number) : null, W = +(process.env.WATKI || 4);
const [A, B] = (process.env.ZAKRES || "0,1e9").split(",").map(Number);
fs.mkdirSync(out, { recursive: true });
const br = await chromium.launch({ args: ["--allow-file-access-from-files", "--font-render-hinting=none", "--force-color-profile=srgb"] });
let jobs = [], next = 0;
await Promise.all([...Array(only ? Math.min(W, only.length) : W)].map(async (_, w) => {
  const pg = await br.newPage({ viewport: { width: 1080, height: 1920 } }); pg.on("pageerror", e => { console.error(e); process.exit(1); });
  await pg.goto("file://" + path.join(here, "film.html")); await pg.evaluate("ready"); const cdp = await pg.context().newCDPSession(pg);
  if (w === 0) { if (only) jobs = only.map((t, i) => [`k${String(i).padStart(2, "0")}`, t]);
    else { const ns = await pg.evaluate(f => [...Array(DUR * f)].map((_, i) => subs(i / f)), FPS);
      ns.forEach((n, i) => { if (i < A || i >= B) return; for (let k = 0; k < n; k++) jobs.push([`${String(i).padStart(5, "0")}_${k}`, (i + SHUTTER * k / n) / FPS]); }); } console.log("zadań:", jobs.length); }
  else while (!jobs.length) await new Promise(r => setTimeout(r, 50));
  while (next < jobs.length) { const [name, t] = jobs[next++], f = path.join(out, name + ".jpg"); if (!only && fs.existsSync(f)) continue;
    await pg.evaluate(t => { render(t); return new Promise(r => requestAnimationFrame(() => r())); }, t);
    const { data } = await cdp.send("Page.captureScreenshot", { format: "jpeg", quality: 96, optimizeForSpeed: true }); fs.writeFileSync(f + ".tmp", Buffer.from(data, "base64")); fs.renameSync(f + ".tmp", f);
    if (next % 500 === 0) console.log(next, "/", jobs.length); }
}));
await br.close();
