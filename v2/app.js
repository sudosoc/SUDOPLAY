(() => {
const root = document.documentElement;
const BASE = new URL('..', document.currentScript.src).href;
const img = n => BASE + 'img/' + n;
const $ = (s, el = document) => el.querySelector(s);
const $$ = (s, el = document) => [...el.querySelectorAll(s)];
const store = { get(k) { try { return localStorage.getItem(k) } catch { return null } }, set(k, v) { try { localStorage.setItem(k, v) } catch {} } };
const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
const REPO = 'https://github.com/sudosoc/SUDOPLAY';
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));

let L = store.get('lang') || (navigator.language.startsWith('ar') ? 'ar' : 'en');
const t = (ar, en) => L === 'ar' ? ar : en;

/* ---------- themes ---------- */
const THEMES = [
  { id: 'aurora', ar: 'أورورا', en: 'Aurora', fx: 'aurora', c: ['#0b1026', '#1b0f3b', '#1e2140', '#7cf3e0', '#b07cff', '#f2f4ff'] },
  { id: 'sunset', ar: 'جمر الغروب', en: 'Sunset embers', fx: 'embers', c: ['#2a0f2e', '#6a2833', '#3a1b3f', '#ffb36b', '#ff6b9a', '#fff3ea'] },
  { id: 'sakeenah', ar: 'سكينة', en: 'Sakeenah', fx: 'fireflies', c: ['#06201a', '#0f3d31', '#12382e', '#e9d8a6', '#7fd1ae', '#f3fbf6'] },
  { id: 'ocean', ar: 'مطر المحيط', en: 'Ocean rain', fx: 'rain', c: ['#04202e', '#0b4a5e', '#0e3a4a', '#5eead4', '#38bdf8', '#e8fbff'] },
  { id: 'gold', ar: 'دهبي', en: 'Gold bokeh', fx: 'bokeh', c: ['#1a1408', '#3d2c0c', '#2a200c', '#ffd166', '#f4a261', '#fff6e0'] },
  { id: 'neon', ar: 'نبض نيون', en: 'Neon pulse', fx: 'pulse', c: ['#07010f', '#190433', '#1b0b33', '#39ffd2', '#ff3df0', '#fbf4ff'] },
  { id: 'snow', ar: 'تلج', en: 'Snowfall', fx: 'snow', c: ['#0d1624', '#26405c', '#1c2f45', '#cfe8ff', '#8fb8ff', '#f5faff'] },
  { id: 'frost', ar: 'ضباب فاتح', en: 'Frost', fx: 'aurora', light: true, c: ['#cfe8ff', '#ead7ff', '#ffffff', '#3a6bff', '#d9409a', '#14213d'] },
];
let theme = THEMES.find(x => x.id === store.get('theme')) || THEMES[0];
const css = n => theme.c[{ bg1: 0, bg2: 1, card: 2, a: 3, b: 4, ink: 5 }[n]];

/* ---------- demo songs (generated in the browser) ---------- */
const SONGS = [
  { ar: 'ليل المدينة', en: 'City at night', bpm: 92, root: 57, scale: [0, 2, 3, 5, 7, 8, 10], prog: [0, 5, 3, 4], lead: 'triangle', drums: 'lofi', cover: 'c0.webp' },
  { ar: 'طريق السويس', en: 'Open road', bpm: 112, root: 52, scale: [0, 2, 3, 5, 7, 8, 10], prog: [0, 0, 5, 6], lead: 'sawtooth', drums: 'four', cover: 'c3.webp' },
  { ar: 'حكاية حجاز', en: 'Hijaz story', bpm: 84, root: 50, scale: [0, 1, 4, 5, 7, 8, 10], prog: [0, 1, 0, 3], lead: 'pluck', drums: 'maqsum', cover: 'c5.webp' },
  { ar: 'فجر هادي', en: 'Quiet dawn', bpm: 70, root: 55, scale: [0, 2, 4, 7, 9, 11, 12], prog: [0, 3, 4, 0], lead: 'sine', drums: 'none', cover: 'c7.webp' },
];
const LYRICS = [
  ['النور بيهدى في الشبابيك', 'والمدينة بتغني ليك', 'سيب الزحمة ورا ضهرك', 'واسمع قلبك يناديك', 'الليل طويل والسكة ليك', 'وكل نغمة بتحكي فيك'],
  ['افتح الشباك للهوا', 'السكة فاضية لينا سوا', 'علّي الصوت على الآخر', 'وانسى اللي فات وانطوى', 'قدامنا لسه ألف باب', 'ولا يهمنا طول الغياب'],
  ['حكاية قديمة في المقام', 'بتعدّي من غير كلام', 'وتر بيحكي للي سامع', 'عن ليلة نامت في سلام', 'والحجاز ياخدك بعيد', 'ويرجّعك قلب جديد'],
  ['صباح هادي على مهله', 'والندى مغسّل أهله', 'خد نفس طويل وابدأ', 'كل صعب يهون سهله', 'النهار لسه في أوله', 'والخير جاي على أجمله'],
];
const freq = m => 440 * 2 ** ((m - 69) / 12);

async function render(i) {
  const s = SONGS[i], rate = 32000, beat = 60 / s.bpm, bars = 8, dur = bars * 4 * beat;
  const Ctx = window.OfflineAudioContext || window.webkitOfflineAudioContext;
  const c = new Ctx(2, Math.ceil(dur * rate), rate);
  const out = c.createDynamicsCompressor(); out.threshold.value = -16; out.connect(c.destination);
  let seed = 7 + i * 13; const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
  const noise = c.createBuffer(1, rate, rate); { const d = noise.getChannelData(0); for (let k = 0; k < d.length; k++) d[k] = rnd() * 2 - 1; }
  const note = (type, m, at, len, vol, pan = 0, cut = 0) => {
    const o = c.createOscillator(), g = c.createGain(); o.type = type === 'pluck' ? 'sawtooth' : type; o.frequency.value = freq(m);
    g.gain.setValueAtTime(0.0001, at); g.gain.exponentialRampToValueAtTime(vol, at + (type === 'pluck' ? 0.005 : Math.min(0.08, len / 3)));
    g.gain.exponentialRampToValueAtTime(0.0001, at + len);
    let node = o;
    if (cut || type === 'pluck') { const f = c.createBiquadFilter(); f.type = 'lowpass'; f.frequency.setValueAtTime(type === 'pluck' ? 3800 : cut, at); if (type === 'pluck') f.frequency.exponentialRampToValueAtTime(500, at + len); node.connect(f); node = f; }
    node.connect(g); let tail = g;
    if (c.createStereoPanner) { const p = c.createStereoPanner(); p.pan.value = pan; g.connect(p); tail = p; }
    tail.connect(out); o.start(at); o.stop(at + len + 0.05);
  };
  const hit = (at, len, vol, hp) => { const n = c.createBufferSource(); n.buffer = noise; const f = c.createBiquadFilter(); f.type = 'highpass'; f.frequency.value = hp; const g = c.createGain(); g.gain.setValueAtTime(vol, at); g.gain.exponentialRampToValueAtTime(0.001, at + len); n.connect(f); f.connect(g); g.connect(out); n.start(at, rnd() * 0.5); n.stop(at + len); };
  const kick = (at, vol = 0.8) => { const o = c.createOscillator(), g = c.createGain(); o.frequency.setValueAtTime(130, at); o.frequency.exponentialRampToValueAtTime(42, at + 0.16); g.gain.setValueAtTime(vol, at); g.gain.exponentialRampToValueAtTime(0.001, at + 0.28); o.connect(g); g.connect(out); o.start(at); o.stop(at + 0.3); };
  const deg = d => s.root + s.scale[((d % 7) + 7) % 7] + 12 * Math.floor(d / 7);
  let mel = 7;
  for (let bar = 0; bar < bars; bar++) {
    const at = bar * 4 * beat, d = s.prog[bar % 4];
    [0, 2, 4].forEach((x, k) => note(i === 1 ? 'sawtooth' : 'triangle', deg(d + x) + 0, at, 4 * beat, i === 3 ? 0.11 : 0.07, (k - 1) * 0.5, 1400));
    for (let b = 0; b < 4; b += i === 1 ? 0.5 : 2) note('sine', deg(d) - 12, at + b * beat, beat * (i === 1 ? 0.45 : 1.7), 0.28);
    for (let e = 0; e < 8; e++) {
      if (rnd() < (i === 3 ? 0.62 : 0.34)) continue;
      mel = clamp(mel + Math.round(rnd() * 4 - 2), 4, 13);
      if (e === 0) mel = d + 7;
      note(s.lead, deg(mel) + 12 * (i === 3 ? 1 : 0), at + e * beat / 2, beat * (i === 3 ? 1.6 : 0.75), i === 1 ? 0.07 : 0.14, rnd() - 0.5, i === 1 ? 2600 : 0);
    }
    for (let e = 0; e < 8; e++) {
      const x = at + e * beat / 2;
      if (s.drums === 'lofi') { if (e === 0 || e === 5) kick(x, 0.6); if (e === 2 || e === 6) hit(x, 0.16, 0.22, 1500); hit(x, 0.04, 0.07, 7000); }
      if (s.drums === 'four') { if (e % 2 === 0) kick(x); if (e === 2 || e === 6) hit(x, 0.18, 0.3, 1200); if (e % 2) hit(x, 0.06, 0.14, 8000); }
      if (s.drums === 'maqsum') { if (e === 0 || e === 4) kick(x, 0.7); if (e === 1 || e === 3 || e === 6) hit(x, 0.09, 0.26, 3200); }
    }
  }
  return c.startRendering();
}

/* ---------- player ---------- */
const BANDS = [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000];
const PRESETS = [['flat', 'عادي', 'Flat', [0,0,0,0,0,0,0,0,0,0]], ['bass', 'باص', 'Bass', [8,7,5,3,0,-1,0,0,1,1]], ['vocal', 'صوت واضح', 'Vocal', [-4,-3,-1,1,3,5,5,3,1,0]], ['quran', 'تلاوة', 'Recitation', [-6,-4,-1,2,3,4,3,2,-1,-3]], ['party', 'حفلة', 'Party', [6,5,2,0,-2,0,2,4,6,6]], ['soft', 'هادي', 'Soft', [1,1,2,1,0,-1,-2,-4,-5,-6]]];
const P = { i: 0, playing: false, offset: 0, started: 0, buf: {}, gains: [...PRESETS[0][3]], preset: 'flat', reverb: false, speed: 1, token: 0 };
let ac, filters, analyser, wet, src, spec = new Uint8Array(512);

function audio() {
  if (ac) { if (ac.state !== 'running') ac.resume(); return ac; }
  ac = new (window.AudioContext || window.webkitAudioContext)();
  filters = BANDS.map((f, k) => { const n = ac.createBiquadFilter(); n.type = k === 0 ? 'lowshelf' : k === 9 ? 'highshelf' : 'peaking'; n.frequency.value = f; n.Q.value = 1.2; n.gain.value = P.gains[k]; return n; });
  filters.reduce((a, b) => (a.connect(b), b));
  const trim = ac.createGain(); trim.gain.value = 0.75;
  analyser = ac.createAnalyser(); analyser.fftSize = 1024; analyser.smoothingTimeConstant = 0.78;
  const rv = ac.createConvolver(), ir = ac.createBuffer(2, ac.sampleRate * 2.2, ac.sampleRate);
  for (let ch = 0; ch < 2; ch++) { const d = ir.getChannelData(ch); for (let k = 0; k < d.length; k++) d[k] = (Math.random() * 2 - 1) * (1 - k / d.length) ** 3; }
  rv.buffer = ir; wet = ac.createGain(); wet.gain.value = P.reverb ? 0.34 : 0;
  filters[9].connect(trim); trim.connect(analyser); filters[9].connect(rv); rv.connect(wet); wet.connect(analyser);
  analyser.connect(ac.destination);
  ac.resume();
  return ac;
}
const buffer = i => P.buf[i] || (P.buf[i] = render(i));
const length = i => 8 * 4 * 60 / SONGS[i].bpm;
function position() {
  if (!P.playing || !src) return P.offset;
  const raw = P.offset + (ac.currentTime - P.started) * P.speed;
  if (P.range) return P.range[0] + ((raw - P.range[0]) % (P.range[1] - P.range[0]));
  return Math.min(raw, length(P.i));
}
function stop() { P.token++; if (src) { src.onended = null; try { src.stop() } catch {} src = null; } }
async function play(from, range) {
  audio();
  if (from != null) P.offset = from;
  P.range = range || null;
  stop(); const my = P.token; P.playing = true; sync();
  const b = await buffer(P.i);
  if (my !== P.token) return;
  src = ac.createBufferSource(); src.buffer = b; src.playbackRate.value = P.speed;
  if (P.range) { src.loop = true; src.loopStart = P.range[0]; src.loopEnd = P.range[1]; }
  if (P.offset >= b.duration - 0.05) P.offset = 0;
  src.connect(filters[0]); P.started = ac.currentTime;
  src.onended = () => { if (my === P.token) go(1); };
  src.start(0, P.offset);
}
function pause() { P.offset = position(); P.playing = false; P.range = null; stop(); sync(); }
function toggle() { P.playing ? pause() : play(); }
function go(step) {
  const was = P.playing;
  P.i = (P.i + step + SONGS.length) % SONGS.length; P.offset = 0; P.range = null; stop(); P.playing = false;
  slide(step); sync(); peaksFor(P.i);
  if (was) play(0);
}
const select = i => { const s = i - P.i; P.i = i; P.offset = 0; stop(); P.playing = false; slide(s); peaksFor(i); play(0); };
function setSpeed(v) { if (P.playing && src) { P.offset = position(); P.started = ac.currentTime; src.playbackRate.value = v; } P.speed = v; }
const PEAKS = {};
async function peaksFor(i) {
  if (PEAKS[i]) return draw.editor();
  const b = await buffer(i), d = b.getChannelData(0), n = 220, step = Math.floor(d.length / n), p = [];
  for (let k = 0; k < n; k++) { let m = 0; for (let j = 0; j < step; j += 24) m = Math.max(m, Math.abs(d[k * step + j])); p.push(m); }
  const top = Math.max(...p) || 1; PEAKS[i] = p.map(v => v / top); draw.editor();
}

/* ---------- page ---------- */
const I = {
  play: 'M8 5v14l11-7z', pause: 'M6 5h4v14H6zm8 0h4v14h-4z', next: 'M6 6l8.5 6L6 18zm10 0h2v12h-2z', prev: 'M18 6l-8.500 6L18 18zM6 6h2v12H6z',
  dl: 'M11 3h2v10.2l3.6-3.6L18 11l-6 6-6-6 1.4-1.4 3.6 3.6zM5 19h14v2H5z', shuffle: 'M16 4h4v4l-1.5-1.5L5.4 19.6 4 18.200 17.100 5.100zM4 5.8 5.4 4.400l5 5L9 10.800zM14.800 13.400l3.700 3.700L20 15.600v4h-4l1.100-1.100-3.700-3.700z', moon: 'M12 3a9 9 0 1 0 9 9c0-.5 0-.9-.1-1.400A5.500 5.500 0 0 1 13.400 3.100 9 9 0 0 0 12 3z',
};
const ic = n => `<svg class="i" viewBox="0 0 24 24" aria-hidden="true"><path d="${I[n]}"/></svg>`;
const fmt = s => Math.floor(s / 60) + ':' + String(Math.floor(s % 60)).padStart(2, '0');
const dlBtn = () => `<a class="btn" href="/download">${ic('dl')}${t('نزّل التطبيق', 'Download the app')}</a>`;
const controls = () => `<div class="ctrl"><button data-do="prev" aria-label="${t('السابق', 'Previous')}">${ic('prev')}</button><button class="big" data-do="toggle" data-icon aria-label="${t('تشغيل أو إيقاف', 'Play or pause')}">${ic('play')}</button><button data-do="next" aria-label="${t('التالي', 'Next')}">${ic('next')}</button></div>`;
const STYLES = [['cover', 'غلاف', 'Cover'], ['vinyl', 'أسطوانة', 'Vinyl'], ['halo', 'هالة', 'Halo'], ['polaroid', 'بولارويد', 'Polaroid'], ['neon', 'نيون', 'Neon']];
let style = store.get('style') || 'cover', tab = 'now', sleep = 0, ver = null, cut = [0.22, 0.62];

function page() {
  const head = (h, p) => `<div class="head"><h2>${h}</h2><p class="soft">${p}</p></div>`;
  const feat = (w, h, p, demo = '') => `<article class="panel${w ? ' w' : ''}"><h3>${h}</h3><p>${p}</p>${demo ? `<div class="demo">${demo}</div>` : ''}</article>`;
  return `
<header><div class="wrap"><a class="brand" href="#top"><img src="${img('logo.webp')}" alt="">SUDOPLAY</a>
<nav><a href="#themes">${t('الثيمات', 'Themes')}</a><a href="#sound">${t('الصوت', 'Sound')}</a><a href="#edit">${t('المحرر', 'Editor')}</a><a href="#more">${t('المميزات', 'Features')}</a></nav>
<button class="lang" data-do="lang">${L === 'ar' ? 'English' : 'عربي'}</button><a class="btn" href="/download">${t('نزّل', 'Get it')}</a></div></header>
<main id="top">
<div class="wrap hero"><div>
<h1>${t('<span>مزيكتك.</span><span>على مزاجك.</span>', '<span>Your music.</span><span>Your mood.</span>')}</h1>
<p class="lead soft">${t('مشغّل أندرويد بيشغّل اللي على موبايلك واللي أونلاين، بإكولايزر بجد وثيمات كل واحد بصورته. جرّبه هنا قبل ما تنزّله.', 'An Android player for the music on your phone and online, with a real equalizer and themes with their own artwork. Try it right here first.')}</p>
<div class="row">${dlBtn()}<button class="ghost" data-do="try">${ic('play')}${t('شغّل وجرّب', 'Press play')}</button></div>
<p class="meta" data-ver></p>
<div class="orbs" role="group" aria-label="${t('اختار ثيم', 'Pick a theme')}">${THEMES.map(x => `<button class="orb" data-theme="${x.id}" style="--o1:${x.c[3]};--o2:${x.c[4]}" aria-label="${t(x.ar, x.en)}" title="${t(x.ar, x.en)}"></button>`).join('')}</div>
</div>
<div class="phonewrap"><div class="device" id="device"><div class="notch"></div><div class="screen">
<div class="tabs" role="tablist">${[['now', 'المشغّل', 'Player'], ['songs', 'الأغاني', 'Songs'], ['words', 'الكلمات', 'Lyrics']].map(([k, a, e]) => `<button role="tab" data-tab="${k}">${t(a, e)}</button>`).join('')}</div>
<div class="view" data-view="now"><div class="stage" id="stage"><div class="art"><canvas id="halo" width="640" height="640"></canvas><img id="cover" alt="" draggable="false"></div><div class="badge" id="badge"></div></div>
<div class="songt" data-title></div><div class="songa">SUDOPLAY demo</div>
<canvas class="wave" id="wave" aria-label="${t('مكان التشغيل', 'Seek')}"></canvas><div class="times"><span id="now">0:00</span><span id="end"></span></div>
${controls()}<div class="mini"><button data-do="style"></button><button data-do="speed"></button><button data-do="sleep"></button></div></div>
<div class="view" data-view="songs"><div class="list">${SONGS.map((s, i) => `<button class="song" data-song="${i}"><img src="${img(s.cover)}" alt=""><span><b>${t(s.ar, s.en)}</b><small>${fmt(length(i))}</small></span></button>`).join('')}</div></div>
<div class="view" data-view="words"><div class="lyrics"><div id="lines"></div></div></div>
</div></div>
<p class="tip">${t('دوس مرتين على الغلاف للتشغيل والإيقاف، واسحبه يمين أو شمال تغيّر الأغنية. المزيكا هنا متولّدة في المتصفح للعرض.', 'Double-tap the cover to play or pause, swipe it to change songs. The music here is generated in your browser for the demo.')}</p></div></div>

<section id="themes" class="wrap">${head(t('كل ثيم جو تاني', 'Every theme is a different room'), t('دوس على أي واحد وشوف الصفحة كلها بتتقلب. في التطبيق 40 ثيم، كل واحد بألوانه وصورته وشكل المشغّل بتاعه، ومعاهم 6 ثيمات بسيطة.', 'Tap one and the whole page changes. The app has 40, each with its own colours, artwork and player design, plus 6 plain ones.'))}
<div class="themes">${THEMES.map(x => `<button class="theme" data-theme="${x.id}" style="--t1:${x.c[0]};--t2:${x.c[1]};--ta:${x.c[3]};--tb:${x.c[4]};--ti:${x.c[5]}"><i></i><i></i><u></u><span>${t(x.ar, x.en)}<small>${x.light ? t('فاتح', 'Light') : t('غامق', 'Dark')}</small></span></button>`).join('')}</div>
<div class="styles"><h3>${t('وشكل المشغّل كمان (فيه 15 تصميم في التطبيق)', 'The player changes too (15 designs in the app)')}</h3><div class="row">${STYLES.map(([k, a, e]) => `<button class="chip" data-style-pick="${k}">${t(a, e)}</button>`).join('')}</div></div></section>

<section id="sound" class="wrap">${head(t('اسحب الموجة بإيدك', 'Shape the sound with your finger'), t('شغّل أغنية وحرّك النقط، وهتسمع الفرق فورًا. التطبيق فيه إكولايزر 10 باند وباص ومساحة وصدى وضغط صوت، وبيحفظ إعداد لكل سماعة لو تحب.', 'Play a song, drag the dots and hear it change. The app adds a 10-band equalizer, bass, space, reverb and compression, with a profile per headphones if you want.'))}
<div class="panel studio"><canvas id="eq" role="img" aria-label="${t('إكولايزر 10 باند', '10-band equalizer')}"></canvas>
<div class="row">${PRESETS.map(([k, a, e]) => `<button class="chip" data-preset="${k}">${t(a, e)}</button>`).join('')}<button class="chip" data-do="reverb">${t('صدى', 'Reverb')}</button><button class="chip" data-do="toggle" data-label></button></div></div></section>

<section id="edit" class="wrap">${head(t('قصّها واعملها نغمة', 'Cut it, make it your ringtone'), t('حدد الجزء اللي عاجبك بالمقبضين واسمعه. في التطبيق بيتحفظ ملف حقيقي: قص ودمج وسرعة وإزالة ضوضاء ونغمة لأي خط.', 'Drag the two handles around your favourite part and listen. In the app it saves a real file: trim, join, speed, noise removal and ringtones.'))}
<div class="panel editor"><canvas id="ed" role="img" aria-label="${t('موجة الأغنية مع مقبضين للقص', 'Waveform with two trim handles')}"></canvas>
<div class="row"><button class="ghost" data-do="clip">${ic('play')}${t('اسمع الجزء', 'Play selection')}</button><output id="range"></output>
<label class="sl">${t('السرعة', 'Speed')}<input id="spd" type="range" min="0.5" max="1.6" step="0.05" value="1"><output id="spdv">1x</output></label></div></div></section>

<section class="wrap">${head(t('وفي العربية', 'And in the car'), t('وضع العربية: أزرار كبيرة وواضحة لشاشة العربية، ومعاه Android Auto ومؤقّت النوم.', 'Car mode gives you big, clear controls for a head unit, plus Android Auto and a sleep timer.'))}
<div class="car"><div><img data-art alt=""><div><div class="songt" data-title></div><div class="songa">SUDOPLAY demo</div></div>${controls()}</div></div></section>

<section id="more" class="wrap">${head(t('ولسه فيه كتير', 'There is a lot more'), t('من غير حساب ومن غير إعلانات.', 'No account, no ads.'))}
<div class="bento">
${feat(1, t('ركّب شكلك بإيدك', 'Mix your own look'), t('45 لوجو و20 شريط تقدم و28 عيلة أيقونات، و23 شكل لأعلى المشغّل و7 تصميمات للإشعار. واختصارات أيقونة التطبيق بتلبس نفس اللوجو.', '45 logos, 20 progress bars, 28 icon families, 23 choices for the top of the player and 7 notification designs. The app icon’s shortcuts wear your logo too.'))}
${feat(1, t('اسحب ورتّب', 'Drag things where you want them'), t('الدور والقوايم وأقسام الرئيسية وأزرار المشغّل: امسك وحرّك.', 'The queue, playlists, Home sections and player buttons: hold and move.'))}
${feat(1, t('دوّر مرة واحدة', 'One search for everything'), t('أغنية أو شيخ أو سورة أو لينك: تلاوات وYouTube وSoundCloud وAudius وأرشيف الإنترنت وراديو، وتنزّل بالجودة اللي تختارها.', 'A song, a reciter, a surah or a link: Quran, YouTube, SoundCloud, Audius, Internet Archive and radio, with downloads in the quality you pick.'), `<div class="fake" dir="auto"><span id="typing"></span></div>`)}
${feat(1, t('باك اب على Google Drive', 'Backup to your Google Drive'), t('زي واتساب: اختار الإيميل ووافق. بيرفع الجديد بس، واللي بتمسحه من موبايلك بيتمسح من الباك اب. أو على فولدر وكارت ميموري.', 'Like WhatsApp: pick your account and allow. Only new files go up, deletions are mirrored. A folder or memory card works too.'), `<div class="sync"><b></b></div>`)}
${feat(0, t('من غير نت', 'Offline mode'), t('اللي نزّلته شغال في أي مكان، واللي سمعته قبل كده بيتحفظ مؤقتًا.', 'Downloads play anywhere and recent streams are cached.'))}
${feat(0, t('كلمات ماشية معاك', 'Synced lyrics'), t('من الملف نفسه أو تتجاب تلقائي لو فعّلتها. دوس على سطر تروح له.', 'From the file, or fetched if you switch it on. Tap a line to jump there.'))}
${feat(0, t('افتح بيه من أي تطبيق', 'Open with, in a small window'), t('ملف صوت من واتساب يشتغل في نافذة صغيرة فوق التطبيق، وتحفظه أو تقصه.', 'An audio file from a chat plays in a popup, ready to save or trim.'))}
${feat(0, t('الرسايل الصوتية لوحدها', 'Voice notes stay apart'), t('التسجيلات ليها قسم، ومش بتدخل وسط أغانيك.', 'Recordings get their own section, away from your songs.'), `<div class="bubble">${ic('play')}<s></s></div><div class="bubble">${ic('play')}<s></s></div>`)}
${feat(0, t('ثبّت ورتّب', 'Pin and sort'), t('ثبّت قايمة أو فنان في الرئيسية، ورتّب القوايم وحط لها صورة.', 'Pin playlists and artists to Home, sort them and give them covers.'))}
${feat(0, t('عربي بجد', 'Properly Arabic'), t('واجهة عربي من اليمين للشمال، وخطوط عربي تختار منها، وبحث فاهم التشكيل والهمزات.', 'A right-to-left interface, Arabic fonts, and search that ignores diacritics.'))}
</div></section>

<section class="wrap">${head(t('من التطبيق نفسه', 'Straight from the app'), t('صور حقيقية بالثيم اللي مختاره دلوقتي.', 'Real screens, in the theme you picked.'))}
<div class="shots">${[['home', 'الرئيسية', 'Home'], ['player', 'المشغّل', 'Player'], ['library', 'المكتبة', 'Library'], ['eq', 'استوديو الصوت', 'Sound studio']].map(([k, a, e]) => `<figure><img data-shot="${k}" width="590" height="1279" loading="lazy" alt="${t(a, e)}"><figcaption>${t(a, e)}</figcaption></figure>`).join('')}</div></section>

<section class="wrap" id="get"><div class="panel final"><img class="logo" src="${img('logo.webp')}" alt=""><h2>${t('خلّيه على موبايلك', 'Put it on your phone')}</h2><p class="soft">${t('مجاني، لأندرويد 8 أو أحدث. الزرار بينزّل أحدث إصدار على طول.', 'Free, Android 8 or newer. The button downloads the latest version directly.')}</p>
<div class="row">${dlBtn()}</div><p class="meta" data-ver></p>
<details><summary>${t('إزاي أثبّته؟', 'How do I install it?')}</summary><ol><li>${t('دوس على زرار التنزيل وافتح الملف.', 'Tap download and open the file.')}</li><li>${t('لو أندرويد سألك، اسمح للمتصفح يثبّت تطبيقات.', 'If Android asks, allow your browser to install apps.')}</li><li>${t('دوس تثبيت. التحديثات بتتثبت فوق النسخة من غير ما تمسح حاجة.', 'Tap Install. Updates install over it and keep your data.')}</li></ol>
<p class="soft">${t('بصمة شهادة التوقيع (SHA-256):', 'Signing certificate (SHA-256):')}</p><code>727a9badae896f420dfca4cceceeadbfcc9eea24186c16a2423b448993dfb3f8</code></details></div></section>
</main>
<footer><div class="wrap"><span>SUDOPLAY ${t('من', 'by')} SUDOSOC</span><span class="row"><a href="privacy">${t('الخصوصية', 'Privacy policy')}</a><a href="${REPO}">GitHub</a><a href="mailto:ceo@sudosoc.com">ceo@sudosoc.com</a></span></div></footer>
<div class="dock off" id="dock"><img data-art alt=""><div><b data-title></b><small>SUDOPLAY demo</small></div><button data-do="toggle" data-icon aria-label="${t('تشغيل أو إيقاف', 'Play or pause')}"></button><button data-do="next" aria-label="${t('التالي', 'Next')}">${ic('next')}</button><a class="btn" href="/download">${t('نزّل', 'Get')}</a></div>`;
}

/* ---------- state to screen ---------- */
function applyTheme() {
  const n = ['bg1', 'bg2', 'card', 'a', 'b', 'ink'];
  n.forEach((k, i) => root.style.setProperty('--' + k, theme.c[i]));
  root.toggleAttribute('data-light', !!theme.light);
  $('meta[name=theme-color]')?.setAttribute('content', theme.c[0]);
  $$('[data-theme]').forEach(b => b.setAttribute('aria-pressed', b.dataset.theme === theme.id));
  const shot = { sunset: 'sunset', sakeenah: 'sakeenah', ocean: 'ocean', gold: 'gold-glass', frost: 'frost' }[theme.id] || 'aurora';
  $$('[data-shot]').forEach(i => { i.src = img(shot + '-' + i.dataset.shot + '.webp') });
  FX.reset(); draw.editor(); draw.wave();
}
function sync() {
  const s = SONGS[P.i];
  $$('[data-title]').forEach(e => { e.textContent = t(s.ar, s.en) });
  $$('[data-art]').forEach(e => { e.src = img(s.cover) });
  $('#cover').src = img(s.cover);
  $('#end').textContent = fmt(length(P.i));
  $$('[data-icon]').forEach(b => { b.innerHTML = ic(P.playing ? 'pause' : 'play') });
  $$('[data-label]').forEach(b => { b.textContent = P.playing ? t('إيقاف', 'Pause') : t('شغّل الأغنية', 'Play the song') });
  $('#device').classList.toggle('playing', P.playing);
  $$('[data-song]').forEach(b => b.setAttribute('aria-current', +b.dataset.song === P.i));
  $('#lines').innerHTML = LYRICS[P.i].map((l, k) => `<button data-line="${k}">${l}</button>`).join('');
  lastLine = -1;
  if (navigator.mediaSession) navigator.mediaSession.playbackState = P.playing ? 'playing' : 'paused';
}
function chips() {
  $('#device').dataset.style = style;
  $$('[data-style-pick]').forEach(b => b.setAttribute('aria-pressed', b.dataset.stylePick === style));
  const s = STYLES.find(x => x[0] === style) || STYLES[0];
  $('[data-do=style]').textContent = t('الشكل: ', 'Look: ') + t(s[1], s[2]);
  $('[data-do=speed]').textContent = P.speed.toFixed(2).replace(/\.?0+$/, '') + 'x';
  $('[data-do=sleep]').textContent = sleep ? t('نوم ', 'Sleep ') + fmt(Math.max(0, (sleep - Date.now()) / 1000)) : t('مؤقّت النوم', 'Sleep timer');
  $$('[data-preset]').forEach(b => b.setAttribute('aria-pressed', b.dataset.preset === P.preset));
  $('[data-do=reverb]').setAttribute('aria-pressed', P.reverb);
  $$('[data-tab]').forEach(b => b.setAttribute('aria-selected', b.dataset.tab === tab));
  $$('[data-view]').forEach(v => { v.hidden = v.dataset.view !== tab });
  $('#spd').value = P.speed; $('#spdv').textContent = $('[data-do=speed]').textContent;
}
function slide(step) {
  const a = $('.art'); if (!a || calm || !a.animate) return;
  const d = step > 0 ? 90 : -90;
  a.animate([{ translate: d + 'px 0', opacity: 0 }, { translate: '0 0', opacity: 1 }], { duration: 320, easing: 'ease-out' });
}
function badge(n) { const b = $('#badge'); b.innerHTML = ic(n); b.classList.remove('show'); void b.offsetWidth; b.classList.add('show'); }
function showVersion() {
  if (!ver) return;
  const mb = Math.round(ver.size / 1048576);
  $$('[data-ver]').forEach(e => { e.textContent = t(`إصدار ${ver.version}${mb ? `، حجمه ${mb} ميجا` : ''}`, `Version ${ver.version}${mb ? `, ${mb} MB` : ''}`) });
}

/* ---------- canvases ---------- */
function fit(c) { const r = c.getBoundingClientRect(), d = Math.min(2, devicePixelRatio || 1), w = Math.round(r.width * d), h = Math.round(r.height * d); if (c.width !== w || c.height !== h) { c.width = w; c.height = h; } const g = c.getContext('2d'); g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, r.width, r.height); return [g, r.width, r.height]; }
const bar = (g, x, y, w, h) => { g.beginPath(); if (g.roundRect) g.roundRect(x, y, w, h, w / 2); else g.rect(x, y, w, h); g.fill(); };
const eqX = (k, w) => 22 + k * (w - 44) / 9, eqY = (v, h) => h / 2 - v / 14 * (h / 2 - 24);
const draw = {
  wave() {
    const c = $('#wave'); if (!c || !c.offsetWidth) return; const [g, w, h] = fit(c), p = PEAKS[P.i], done = position() / length(P.i), n = Math.floor(w / 5);
    for (let k = 0; k < n; k++) { const v = p ? p[Math.floor(k / n * p.length)] : 0.18; const bh = Math.max(4, v ** 0.7 * h * 0.92); g.fillStyle = k / n < done ? css('a') : css('ink') + '3d'; bar(g, k * 5, (h - bh) / 2, 3, bh); }
  },
  eq() {
    const c = $('#eq'); if (!c) return; const [g, w, h] = fit(c);
    g.strokeStyle = css('ink') + '1c'; g.lineWidth = 1; for (const v of [-12, -6, 0, 6, 12]) { g.beginPath(); g.moveTo(0, eqY(v, h)); g.lineTo(w, eqY(v, h)); g.stroke(); }
    const n = Math.min(72, Math.floor(w / 9));
    for (let k = 0; k < n; k++) { const f = 31 * 2 ** (k / n * 9.2), bin = ac ? Math.round(f / (ac.sampleRate / 1024)) : 0, v = P.playing && ac ? Math.min(1, spec[clamp(bin, 0, 511)] / 255 * (1 + k / n * 0.7)) : 0.05 + 0.03 * Math.sin(k); const bh = v * h * 0.8; g.fillStyle = css('b') + '55'; bar(g, k * w / n + 2, h - 22 - bh, w / n - 4, bh); }
    const pts = P.gains.map((v, k) => [eqX(k, w), eqY(v, h)]);
    g.beginPath(); g.moveTo(0, pts[0][1]); g.lineTo(...pts[0]);
    for (let k = 0; k < 9; k++) { const [x1, y1] = pts[k], [x2, y2] = pts[k + 1], m = (x1 + x2) / 2; g.bezierCurveTo(m, y1, m, y2, x2, y2); }
    g.lineTo(w, pts[9][1]); g.strokeStyle = css('a'); g.lineWidth = 3.5; g.stroke();
    g.font = '11px Rubik, sans-serif'; g.textAlign = 'center';
    pts.forEach(([x, y], k) => { g.fillStyle = css('a'); g.beginPath(); g.arc(x, y, 9, 0, 7); g.fill(); g.fillStyle = css('bg1'); g.beginPath(); g.arc(x, y, 3.500, 0, 7); g.fill(); g.fillStyle = css('ink') + 'aa'; g.fillText(BANDS[k] < 1000 ? BANDS[k] : BANDS[k] / 1000 + 'k', x, h - 5); });
  },
  editor() {
    const c = $('#ed'); if (!c || !c.offsetWidth) return; const [g, w, h] = fit(c), p = PEAKS[P.i], n = Math.floor((w - 16) / 5), x0 = 8 + cut[0] * (w - 16), x1 = 8 + cut[1] * (w - 16);
    g.fillStyle = css('a') + '26'; g.fillRect(x0, 0, x1 - x0, h);
    for (let k = 0; k < n; k++) { const x = 8 + k * 5, v = p ? p[Math.floor(k / n * p.length)] : 0.2, bh = Math.max(4, v ** 0.7 * h * 0.85); g.fillStyle = x >= x0 && x <= x1 ? css('a') : css('ink') + '38'; bar(g, x, (h - bh) / 2, 3, bh); }
    for (const x of [x0, x1]) { g.fillStyle = css('b'); g.fillRect(x - 2, 0, 4, h); bar(g, x - 7, h / 2 - 22, 14, 44); }
    if (P.playing) { const x = 8 + position() / length(P.i) * (w - 16); g.fillStyle = css('ink'); g.fillRect(x, 0, 2, h); }
    const d = length(P.i), el = $('#range'); if (el) el.textContent = `${fmt(cut[0] * d)} - ${fmt(cut[1] * d)}`;
  },
  halo(bass) {
    if (style !== 'halo') return; const c = $('#halo'), g = c.getContext('2d'); g.clearRect(0, 0, 640, 640); g.save(); g.translate(320, 320); g.strokeStyle = css('a'); g.lineWidth = 7; g.lineCap = 'round';
    for (let k = 0; k < 72; k++) { const v = P.playing ? spec[2 + (k < 36 ? k : 71 - k) * 3] / 255 : 0.08, r = 218 + bass * 8; g.rotate(Math.PI / 36); g.beginPath(); g.moveTo(0, r); g.lineTo(0, r + 6 + v * 84); g.stroke(); }
    g.restore();
  },
};

/* ---------- live background ---------- */
const FX = (() => {
  let g, w, h, bits = [];
  const R = Math.random;
  function reset() {
    const c = $('#sky'); if (!c) return; const d = Math.min(1.5, devicePixelRatio || 1); w = innerWidth; h = innerHeight; c.width = w * d; c.height = h * d; g = c.getContext('2d'); g.setTransform(d, 0, 0, d, 0, 0);
    const n = { rain: 110, snow: 90, fireflies: 40, embers: 60, bokeh: 22, pulse: 6, aurora: 4 }[theme.fx];
    bits = Array.from({ length: n }, (_, i) => ({ x: R() * w, y: R() * h, r: R(), s: 0.3 + R(), p: R() * 7, i }));
    if (calm) frame(0, 0);
  }
  function glow(x, y, r, color, a) { const q = g.createRadialGradient(x, y, 0, x, y, r); q.addColorStop(0, color + a); q.addColorStop(1, color + '00'); g.fillStyle = q; g.fillRect(x - r, y - r, r * 2, r * 2); }
  function frame(time, bass) {
    if (!g) return; g.clearRect(0, 0, w, h); const k = time / 1000, a = css('a'), b = css('b'), f = theme.fx, boost = 1 + bass * 2.2;
    if (f === 'aurora') bits.forEach((p, i) => glow(w * (0.5 + 0.45 * Math.sin(k * 0.09 * p.s + p.p)), h * (0.4 + 0.35 * Math.cos(k * 0.07 + p.p * 2)), Math.max(w, h) * (0.32 + bass * 0.12), i % 2 ? a : b, theme.light ? '55' : '4d'));
    if (f === 'pulse') { glow(w / 2, h / 2, Math.max(w, h) * (0.35 + bass * 0.4), b, '2e'); g.lineWidth = 2; bits.forEach((p, i) => { const q = (k * 0.12 + i / 6) % 1; g.strokeStyle = (i % 2 ? a : b) + Math.round((1 - q) * (60 + bass * 150)).toString(16).padStart(2, '0'); g.beginPath(); g.arc(w / 2, h / 2, q * Math.max(w, h) * 0.8, 0, 7); g.stroke(); }); }
    if (f === 'rain') { g.strokeStyle = b + '66'; g.lineWidth = 1.3; bits.forEach(p => { p.y += (9 + p.s * 9) * boost * 0.6; p.x -= 1.4; if (p.y > h) { p.y = -30; p.x = R() * (w + 100); } g.beginPath(); g.moveTo(p.x, p.y); g.lineTo(p.x - 3, p.y + 14 + p.r * 16); g.stroke(); }); glow(w * 0.8, h * 0.1, w * 0.5, a, '22'); }
    if (f === 'snow') { g.fillStyle = a + 'b0'; bits.forEach(p => { p.y += p.s * 0.8 * boost; p.x += Math.sin(k + p.p) * 0.5; if (p.y > h) { p.y = -6; p.x = R() * w; } g.beginPath(); g.arc(p.x, p.y, 1 + p.r * 2.6, 0, 7); g.fill(); }); glow(w * 0.2, 0, w * 0.6, b, '22'); }
    if (f === 'fireflies') bits.forEach(p => { p.x += Math.sin(k * p.s + p.p) * 0.6; p.y += Math.cos(k * p.s * 0.8 + p.p) * 0.45; const v = 0.5 + 0.5 * Math.sin(k * 2 * p.s + p.p); glow(p.x, p.y, 10 + v * 16 * boost, p.i % 3 ? a : b, 'aa'); });
    if (f === 'embers') { glow(w / 2, h * 1.1, w * 0.8, b, '40'); bits.forEach(p => { p.y -= p.s * 1.1 * boost; p.x += Math.sin(k * 2 + p.p) * 0.5; if (p.y < -10) { p.y = h + 10; p.x = R() * w; } glow(p.x, p.y, 3 + p.r * 6, p.i % 4 ? a : b, 'cc'); }); }
    if (f === 'bokeh') bits.forEach(p => { p.y -= p.s * 0.22; if (p.y < -90) p.y = h + 90; const r = 20 + p.r * 60 + bass * 24; g.fillStyle = (p.i % 2 ? a : b) + '1f'; g.beginPath(); g.arc(p.x, p.y, r, 0, 7); g.fill(); });
  }
  return { reset, frame };
})();

/* ---------- loop ---------- */
let lastLine = -1, bass = 0, tick = 0;
function loop(time) {
  requestAnimationFrame(loop);
  if (analyser) analyser.getByteFrequencyData(spec);
  let v = 0; if (P.playing && analyser) { for (let k = 1; k < 6; k++) v += spec[k]; v = Math.max(0, v / 5 / 255 - 0.45) / 0.55; }
  bass += (v - bass) * (v > bass ? 0.55 : 0.12);
  const b = calm ? 0 : bass;
  if (++tick % 2 === 0) root.style.setProperty('--bass', b.toFixed(3));
  if (!calm) FX.frame(time, b);
  const seen = id => { const r = $(id)?.getBoundingClientRect(); return r && r.bottom > 0 && r.top < innerHeight; };
  if (seen('#eq')) draw.eq();
  if (P.playing || tick % 30 === 0) {
    const pos = position();
    if (seen('#device')) { draw.wave(); draw.halo(b); $('#now').textContent = fmt(pos); }
    if (seen('#ed')) draw.editor();
    const line = Math.min(5, Math.floor(pos / length(P.i) * 6));
    if (line !== lastLine) { lastLine = line; $$('[data-line]').forEach((e, k) => e.classList.toggle('on', k === line)); $('#lines').style.translate = `0 ${-line * 54}px`; }
  }
  if (sleep && tick % 20 === 0) { if (Date.now() >= sleep) { sleep = 0; pause(); } chips(); }
}
let typed = 0;
function typing() {
  const words = [t('سورة الكهف', 'Surah Al-Kahf'), t('أغاني هادية للمذاكرة', 'calm study music'), 'youtube.com/watch?v=…', t('راديو القرآن الكريم', 'Quran radio')];
  const el = $('#typing'); if (!el) return;
  let w = Math.floor(typed / 40) % words.length, n = typed % 40;
  el.textContent = words[w].slice(0, n) + '|'; typed++;
}

/* ---------- input ---------- */
function drag(el, fn) {
  let on = false;
  el.addEventListener('pointerdown', e => { on = true; el.setPointerCapture(e.pointerId); fn(e, true); });
  el.addEventListener('pointermove', e => { if (on) fn(e, false); });
  el.addEventListener('pointerup', () => { on = false; }); el.addEventListener('pointercancel', () => { on = false; });
}
const frac = (e, el, pad = 0) => { const r = el.getBoundingClientRect(); return clamp((e.clientX - r.left - pad) / (r.width - pad * 2), 0, 1); };
function bind() {
  let band = 0;
  drag($('#eq'), (e, first) => {
    const el = $('#eq'), r = el.getBoundingClientRect();
    if (first) band = Math.round(clamp((e.clientX - r.left - 22) / (r.width - 44), 0, 1) * 9);
    P.gains[band] = clamp((r.height / 2 - (e.clientY - r.top)) / (r.height / 2 - 24) * 14, -12, 12); P.preset = '';
    if (filters) filters[band].gain.value = P.gains[band]; chips(); draw.eq();
  });
  let handle = 0;
  drag($('#ed'), (e, first) => {
    const x = frac(e, $('#ed'), 8);
    if (first) handle = Math.abs(x - cut[0]) < Math.abs(x - cut[1]) ? 0 : 1;
    cut[handle] = handle ? Math.max(x, cut[0] + 0.05) : Math.min(x, cut[1] - 0.05);
    if (P.range) pause(); draw.editor(); peaksFor(P.i);
  });
  drag($('#wave'), e => { P.offset = frac(e, $('#wave')) * length(P.i) * 0.995; if (P.playing) play(); else draw.wave(); lastLine = -1; });
  const st = $('#stage'); let x = 0, y = 0, last = 0;
  st.addEventListener('pointerdown', e => { x = e.clientX; y = e.clientY; });
  st.addEventListener('pointerup', e => {
    const dx = e.clientX - x;
    if (Math.abs(dx) > 45 && Math.abs(dx) > Math.abs(e.clientY - y)) { const s = dx > 0 ? 1 : -1; badge(s > 0 ? 'next' : 'prev'); go(s); if (!P.playing) play(0); last = 0; return; }
    if (e.timeStamp - last < 360) { badge(P.playing ? 'pause' : 'play'); toggle(); last = 0; } else last = e.timeStamp;
  });
  $('#spd').addEventListener('input', e => { setSpeed(+e.target.value); chips(); });
  new IntersectionObserver(([e]) => $('#dock').classList.toggle('off', e.isIntersecting), { threshold: 0.15 }).observe($('.hero'));
}
document.addEventListener('click', e => {
  const q = s => e.target.closest(s); let el;
  if ((el = q('[data-theme]')) && el !== root) { theme = THEMES.find(x => x.id === el.dataset.theme); store.set('theme', theme.id); applyTheme(); return; }
  if ((el = q('[data-style-pick]'))) { style = el.dataset.stylePick; store.set('style', style); tab = 'now'; chips(); $('#device').scrollIntoView({ block: 'center' }); return; }
  if ((el = q('[data-tab]'))) { tab = el.dataset.tab; chips(); draw.wave(); return; }
  if ((el = q('[data-song]'))) { tab = 'now'; chips(); select(+el.dataset.song); return; }
  if ((el = q('[data-line]'))) { play(+el.dataset.line / 6 * length(P.i) + 0.01); return; }
  if ((el = q('[data-preset]'))) { const p = PRESETS.find(x => x[0] === el.dataset.preset); P.preset = p[0]; P.gains = [...p[3]]; if (filters) filters.forEach((f, k) => f.gain.setTargetAtTime(P.gains[k], ac.currentTime, 0.05)); chips(); if (!P.playing) play(); return; }
  if (!(el = q('[data-do]'))) return;
  const a = el.dataset.do;
  if (a === 'toggle') toggle();
  if (a === 'next' || a === 'prev') go(a === 'next' ? 1 : -1);
  if (a === 'try') { if (!P.playing) play(); $('#device').scrollIntoView({ block: 'center' }); }
  if (a === 'lang') { L = L === 'ar' ? 'en' : 'ar'; store.set('lang', L); mount(); }
  if (a === 'style') { style = STYLES[(STYLES.findIndex(s => s[0] === style) + 1) % STYLES.length][0]; store.set('style', style); }
  if (a === 'speed') { const s = [1, 1.25, 1.5, 0.75]; setSpeed(s[(s.indexOf(P.speed) + 1) % s.length]); }
  if (a === 'sleep') sleep = sleep ? 0 : Date.now() + 60000;
  if (a === 'reverb') { P.reverb = !P.reverb; audio(); wet.gain.setTargetAtTime(P.reverb ? 0.34 : 0, ac.currentTime, 0.05); if (!P.playing) play(); }
  if (a === 'clip') { const d = length(P.i); play(cut[0] * d, [cut[0] * d, cut[1] * d]); }
  chips();
});
addEventListener('keydown', e => { if (e.code === 'Space' && e.target === document.body) { e.preventDefault(); toggle(); } });

function mount() {
  root.lang = L; root.dir = L === 'ar' ? 'rtl' : 'ltr';
  $('#app').innerHTML = page();
  bind(); sync(); chips(); applyTheme(); showVersion(); peaksSoon();
}
function peaksSoon() { const run = () => peaksFor(P.i).then(draw.wave); window.requestIdleCallback ? requestIdleCallback(run, { timeout: 1500 }) : setTimeout(run, 600); }
mount();
let resizing; addEventListener('resize', () => { clearTimeout(resizing); resizing = setTimeout(() => { if (innerWidth !== FX.w) { FX.w = innerWidth; FX.reset(); draw.editor(); draw.wave(); } }, 150); });
setInterval(typing, 90);
requestAnimationFrame(loop);
if (navigator.mediaSession) { navigator.mediaSession.setActionHandler('play', () => play()); navigator.mediaSession.setActionHandler('pause', pause); }
fetch('/version.json').then(r => r.ok ? r.json() : Promise.reject()).then(v => { ver = v; showVersion(); }).catch(() => {});
})();
