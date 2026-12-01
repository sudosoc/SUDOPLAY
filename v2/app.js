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

let L = store.get('lang') === 'ar' ? 'ar' : 'en';
const t = (ar, en) => L === 'ar' ? ar : en;

/* ---------- themes: the app's own forty, with its names, colours, artwork and player design ---------- */
const hex = h => [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16));
const mix = (a, b, f) => a.map((v, i) => Math.round(v + (b[i] - v) * f));
const str = c => '#' + c.map(v => v.toString(16).padStart(2, '0')).join('');
const lum = c => { const [r, g, b] = c.map(v => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4 }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
const WHITE = [255, 255, 255], BLACK = [0, 0, 0];
const THEMES = [
  ["amoled","أسود أموليد","AMOLED Black","050505","171717","A78BFA","","cinema"],
  ["midnight","أزرق منتصف الليل","Midnight Blue","081426","142849","3882F6","","orbit"],
  ["haze","ضباب بنفسجي","Purple Haze","160F25","30204A","B78CFF","","frost"],
  ["emerald","ليلة زمردية","Emerald Night","071A15","123728","34D399","","tall"],
  ["gold","ذهب وأوبسيديان","Obsidian Gold","111111","28251E","D6B66A","","ring"],
  ["ivory","عاجي هادئ","Ivory Minimal","F5F0E6","E6DED0","34312D","","neu"],
  ["burgundy","خمري فاخر","Burgundy Luxe","260E1A","4A1C30","D88AA5","","ring"],
  ["graphite","جرافيت معدني","Graphite Metal","202328","343A42","C5C6D0","","eclipse"],
  ["frost","صقيع قطبي","Arctic Frost","F2F8FC","DCEBF4","159CC4","","neu"],
  ["ocean","أعماق المحيط","Ocean Deep","062A32","0D4650","42D6C5","","orbit"],
  ["cyber","نيون المدينة","Cyber Neon","090A12","202033","00F5FF","FF3CAC","block"],
  ["glass","زجاجي","Glassmorphism","17263D","283B56","B8CCFF","","frost"],
  ["synth","سينث ويف","Synthwave","1A1038","462C91","FF66BA","FFAA55","wave"],
  ["aurora","شفق قطبي","Aurora","071A23","12383A","51E8B2","8B83FF","frost"],
  ["coral","غروب مرجاني","Sunset Coral","2A1822","56303A","FF8068","FFC09F","wave"],
  ["you","ماتيريال يو","Material You","F1EAF8","D9C9EC","7051BF","C48BD8","frost"],
  ["cassette","شريط كاسيت","Retro Cassette","F0E2C8","D6A36A","6B452D","","edge"],
  ["sakura","ساكورا","Sakura","FFF1F5","F5D2E0","BA4D78","","neu"],
  ["calm","هدوء الغابة","Forest Calm","E8EFE4","C6D5BF","315A45","","quiet"],
  ["mono","استوديو أبيض وأسود","Monochrome Studio","101114","292B30","F2F2F2","","cinema"],
  ["p-gold","ذهب إمبراطوري","Imperial Gold","0B0B0B","1F1F1F","D4AF37","F7E7A3","edge"],
  ["p-purple","بنفسجي ملكي","Royal Purple","130B1F","2A0F4F","B67CFF","","ring"],
  ["p-midnight","ليلة ياقوتية","Sapphire Night","0A1428","102A56","4DA8FF","","orbit"],
  ["p-emerald","زمرد فاخر","Emerald Luxury","071A14","0F3D2E","34D399","B8FFD9","tall"],
  ["p-crimson","قرمزي أنيق","Crimson Elegance","1A0A0A","3A0F0F","FF604A","","ring"],
  ["p-aglass","زجاج الشفق","Aurora Glass","0F172A","334155","94A3FF","","frost"],
  ["p-platinum","بلاتيني هادئ","Platinum Minimal","F8FAFC","E2E8F0","64748B","A9B8CC","neu"],
  ["p-ocean","مياه الشمال","Northern Waters","062A32","0D4F5C","20D5CE","5B8CFF","orbit"],
  ["p-sunset","حلم الغروب","Sunset Dream","2A0F0F","7C2D12","F97316","FDBA74","wave"],
  ["p-neon","ليالي النيون","Neon Nights","070A14","1E1B4B","00E5FF","FF2D95","block"],
  ["p-sakura","تناغم الساكورا","Sakura Harmony","2A0F1A","4F172B","F472B6","","tall"],
  ["p-vinyl","أسطوانة قديمة","Retro Vinyl","3E2723","8D6E63","D4A574","F7E1B5","eclipse"],
  ["p-forest","صنوبر في الضباب","Misty Pines","183432","385E3C","7FAF8D","","quiet"],
  ["p-lavender","حلم اللافندر","Lavender Dream","1B1038","6B21A8","C084FC","","frost"],
  ["p-steel","رمادي فولاذي","Steel Gray","1F2937","374151","9CA3AF","","eclipse"],
  ["p-you","بنفسجي يو","Violet You","6750A4","8B78BA","E0E7FF","C3A8FF","frost"],
  ["p-sungold","ذهب الغروب","Sunset Gold","151515","3A2A20","FACC15","FF8A2A","edge"],
  ["p-nebula","بنفسجي عميق","Deep Purple","0B0223","4C1D95","A855F7","4FC3FF","orbit"],
  ["p-matrix","ماتريكس داكن","Dark Matrix","00140A","00351C","00FF88","00A86B","block"],
  ["p-mono","أحادي برو","Monochrome Pro","111111","444444","9CA3AF","","quiet"]
].map(([id, ar, en, bg, surface, accent, accent2, lay]) => {
  const b = hex(bg), s = hex(surface), a = hex(accent), dark = lum(b) < 0.4;
  const second = accent2 ? hex(accent2) : mix(a, dark ? WHITE : BLACK, dark ? 0.35 : 0.2);
  return { id, ar, en, lay, light: !dark, s, a,
    top: str(dark ? mix(b, s, 0.7) : b), bottom: str(dark ? b : mix(b, s, 0.75)), card: str(dark ? s : mix(b, WHITE, 0.55)),
    accent: str(a), second: str(second), ink: str(dark ? mix(WHITE, a, 0.05) : mix(a, BLACK, 0.72)), on: lum(a) > 0.28 ? '#0a0c12' : '#ffffff' };
});
const byId = id => THEMES.find(x => x.id === id);
const FEATURED = ['aurora', 'midnight', 'emerald', 'ocean', 'gold', 'coral', 'burgundy', 'frost'];
let theme = byId(store.get('theme')) || byId('aurora');
const css = n => ({ bg1: theme.top, bg2: theme.bottom, card: theme.card, a: theme.accent, b: theme.second, ink: theme.ink })[n];
const NEAR = {};
/* a song without a cover wears the theme's picture or one close to it in colour, as in the app */
function covers() {
  if (!NEAR[theme.id]) {
    const d = (x, y) => x.reduce((n, v, i) => n + (v - y[i]) ** 2, 0);
    NEAR[theme.id] = [theme, ...THEMES.filter(o => o !== theme).sort((x, y) => d(theme.a, x.a) + d(theme.s, x.s) - d(theme.a, y.a) - d(theme.s, y.s)).slice(0, 3)].map(o => o.id);
  }
  return NEAR[theme.id];
}
const cover = (i, small) => img(`a/${covers()[i]}${small ? '-s' : ''}.webp`);

/* the player designs the demo can wear, by the names the app gives them */
const DESIGNS = [['frost', 'زجاج مصنفر', 'Frosted glass'], ['orbit', 'مدار', 'Orbit'], ['ring', 'حلقة وموجة', 'Ring and waveform'], ['tall', 'صورة طولية', 'Tall portrait'], ['wave', 'موجة ضوء', 'Light wave'], ['neu', 'بورسلين', 'Porcelain'], ['eclipse', 'أسطوانة الكسوف', 'Eclipse vinyl'], ['cinema', 'سينما', 'Cinema'], ['block', 'نيون مقصوص', 'Neon block'], ['edge', 'من الحافة للحافة', 'Edge to edge'], ['quiet', 'هادئ', 'Quiet']];
const design = id => DESIGNS.find(d => d[0] === id) || DESIGNS[0];

/* ---------- demo songs (generated in the browser) ---------- */
const SONGS = [
  { ar: 'ليل المدينة', en: 'City at night', bpm: 92, root: 57, scale: [0, 2, 3, 5, 7, 8, 10], prog: [0, 5, 3, 4], lead: 'triangle', drums: 'lofi' },
  { ar: 'طريق السويس', en: 'Open road', bpm: 112, root: 52, scale: [0, 2, 3, 5, 7, 8, 10], prog: [0, 0, 5, 6], lead: 'sawtooth', drums: 'four' },
  { ar: 'حكاية حجاز', en: 'Hijaz story', bpm: 84, root: 50, scale: [0, 1, 4, 5, 7, 8, 10], prog: [0, 1, 0, 3], lead: 'pluck', drums: 'maqsum' },
  { ar: 'فجر هادي', en: 'Quiet dawn', bpm: 70, root: 55, scale: [0, 2, 4, 7, 9, 11, 12], prog: [0, 3, 4, 0], lead: 'sine', drums: 'none' },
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
  src.onended = () => { if (my !== P.token) return; if (P.repeat) play(0); else go(1); };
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
  dl: 'M11 3h2v10.2l3.6-3.6L18 11l-6 6-6-6 1.4-1.4 3.6 3.6zM5 19h14v2H5z',
  shuffle: 'M10.6 9.2 5.4 4 4 5.4l5.2 5.2zM14.5 4l2 2L4 18.6 5.4 20 18 7.5l2 2V4zm.3 9.4-1.4 1.4 3.1 3.1-2 2.1H20v-5.5l-2 2z',
  repeat: 'M7 7h10v3l4-4-4-4v3H5v6h2zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2z',
  moon: 'M12 3a9 9 0 1 0 9 9c0-.5 0-.9-.1-1.400A5.500 5.500 0 0 1 13.400 3.100 9 9 0 0 0 12 3z',
  heart: 'M12 21l-1.4-1.3C5.4 15 2 11.9 2 8.1 2 5 4.4 2.600 7.500 2.600c1.7 0 3.4.8 4.500 2.100 1.100-1.300 2.800-2.100 4.500-2.100C19.600 2.600 22 5 22 8.100c0 3.800-3.4 6.9-8.600 11.600zm0-2.700.1-.1C16.900 14 20 11.100 20 8.100c0-2.100-1.5-3.500-3.500-3.500-1.5 0-3 1-3.5 2.4h-2c-.5-1.4-2-2.4-3.500-2.400-2 0-3.500 1.400-3.500 3.500 0 3 3.100 5.900 7.900 10.100z',
  down: 'M7.4 8.600 12 13.200l4.600-4.600L18 10l-6 6-6-6z', queue: 'M15 6H3v2h12zm0 4H3v2h12zM3 16h8v-2H3zM17 6v8.2a3 3 0 1 0 2 2.8V8h3V6z',
  words: 'M4 3h10v2H4v14h14v-7h2v9H2V3zm2 5h8v2H6zm0 4h8v2H6zm11-10h5v3h-3v4a2.500 2.500 0 1 1-2-2.400z', eq: 'M5 10h3v10H5zm5.500-6h3v16h-3zM16 13h3v7h-3z',
  speed: 'M12 4a10 10 0 0 0-8.7 15h17.4A10 10 0 0 0 12 4zm6.1 13H5.9A8 8 0 1 1 18.1 17zM10.6 15.4a2 2 0 0 0 2.8 0L18 8.6l-6.8 4.6a1.6 1.6 0 0 0-.6 2.2z',
};
const ic = n => `<svg class="i" viewBox="0 0 24 24" aria-hidden="true"><path d="${I[n]}"/></svg>`;
const fmt = s => Math.floor(s / 60) + ':' + String(Math.floor(s % 60)).padStart(2, '0');
const dlBtn = () => `<a class="btn" href="/download">${ic('dl')}${t('نزّل التطبيق', 'Download the app')}</a>`;
const TOUR = [
  ['home', 'الرئيسية', 'Home', 'أغنيتك الحالية في كارت كبير، واختصاراتك، والأكتر سماعًا.', 'Your current song on a large card, your shortcuts and what you play most.'],
  ['library', 'المكتبة', 'Library', 'أغاني وألبومات وفنانين وفولدرات وقوايم، وبحث واحد.', 'Songs, albums, artists, folders and playlists, with one search.'],
  ['player', 'المشغّل', 'Player', '15 تصميم، وكل ثيم بييجي بتصميمه لحد ما تختار غيره.', '15 designs. Each theme brings its own until you pick another.'],
  ['eq', 'استوديو الصوت', 'Sound studio', 'عشرة منزلقات زي الميكسر، والمنحنى والطيف على بُعد دوسة.', 'Ten mixing-desk faders, with the curve and spectrum one tap away.'],
  ['car', 'وضع العربية', 'Car mode', 'أزرار كبيرة تتشاف من بعيد، وبيشتغل كمان مع Android Auto.', 'Big controls you can read at a glance. It works with Android Auto too.'],
];
let style = DESIGNS.some(d => d[0] === store.get('design')) ? store.get('design') : '', view = 'now', sleep = 0, ver = null, cut = [0.22, 0.62];

function phone() {
  const b = (d, icon, ar, en, cls = '') => `<button type="button" class="${cls}" data-do="${d}" aria-label="${t(ar, en)}">${ic(icon)}</button>`;
  return `<div class="device" id="device"><div class="screen"><i class="cam"></i>
<div class="top">${b('v-now', 'down', 'المشغّل', 'Player')}<canvas id="vis" width="96" height="56" aria-hidden="true"></canvas><span>${b('v-words', 'words', 'الكلمات', 'Lyrics')}${b('v-songs', 'queue', 'الأغاني', 'Songs')}</span></div>
<div class="view now" data-view="now">
<div class="stage" id="stage"><div class="art"><img id="cover" alt="" draggable="false"></div><svg class="ring" viewBox="0 0 100 100" aria-hidden="true"><circle cx="50" cy="50" r="47"/><circle id="arc" cx="50" cy="50" r="47" pathLength="100"/></svg><div class="badge" id="badge"></div></div>
<div class="info"><div><div class="songt" data-title></div><div class="songa">SUDOPLAY demo</div></div><button type="button" class="fav" data-do="fav" aria-label="${t('مفضلة', 'Favourite')}">${ic('heart')}</button></div>
<div class="seek"><canvas class="wave" id="wave" role="img" aria-label="${t('مكان التشغيل', 'Seek bar')}"></canvas><div class="times"><span id="now">0:00</span><span id="end"></span></div></div>
<div class="ctrl">${b('shuffle', 'shuffle', 'عشوائي', 'Shuffle', 'side')}${b('prev', 'prev', 'السابق', 'Previous')}<button type="button" class="big" data-do="toggle" data-icon aria-label="${t('تشغيل أو إيقاف', 'Play or pause')}">${ic('play')}</button>${b('next', 'next', 'التالي', 'Next')}${b('loop', 'repeat', 'تكرار', 'Repeat', 'side')}</div>
<div class="pills"><button type="button" data-do="speed">${ic('speed')}<span></span></button><button type="button" data-do="toeq">${ic('eq')}EQ</button><button type="button" data-do="sleep">${ic('moon')}<span></span></button></div></div>
<div class="view" data-view="songs"><div class="list">${SONGS.map((s, i) => `<button type="button" class="song" data-song="${i}"><img data-cover="${i}" alt=""><span><b>${t(s.ar, s.en)}</b><small>${fmt(length(i))}</small></span></button>`).join('')}</div></div>
<div class="view" data-view="words"><div class="lyrics"><div id="lines"></div></div></div>
</div></div>`;
}

function page() {
  const head = (h, p) => `<div class="head"><h2>${h}</h2><p class="soft">${p}</p></div>`;
  const feat = (cls, h, p, demo = '') => `<article class="${cls}"><h3>${h}</h3><p>${p}</p>${demo}</article>`;
  const pick = (x, cls) => `<button type="button" class="${cls}" data-theme="${x.id}" style="--ta:${x.accent}" aria-label="${t(x.ar, x.en)}" title="${t(x.ar, x.en)}"><img src="${img(`a/${x.id}-s.webp`)}" width="200" height="200" loading="lazy" alt=""></button>`;
  return `
<header><div class="wrap"><a class="brand" href="#top"><img src="${img('logo.webp')}" width="34" height="34" alt="">SUDOPLAY</a>
<nav><a href="#themes">${t('الثيمات', 'Themes')}</a><a href="#tour">${t('جولة', 'Tour')}</a><a href="#sound">${t('الصوت', 'Sound')}</a><a href="#edit">${t('المحرر', 'Editor')}</a><a href="#more">${t('المميزات', 'Features')}</a></nav>
<button type="button" class="lang" data-do="lang" lang="${L === 'ar' ? 'en' : 'ar'}" aria-label="${L === 'ar' ? 'Switch to English' : 'التبديل إلى العربية'}"><svg class="i" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 2a10 10 0 100 20 10 10 0 000-20zm6.9 9h-3a15.7 15.7 0 00-1.3-5.2A8 8 0 0118.9 11zM12 4c.8 1 1.7 3 2 7h-4c.3-4 1.2-6 2-7zM9.4 5.8A15.7 15.7 0 008.1 11h-3a8 8 0 014.3-5.2zM5.1 13h3c.1 1.9.5 3.7 1.3 5.2A8 8 0 015.1 13zM12 20c-.8-1-1.7-3-2-7h4c-.3 4-1.2 6-2 7zm2.6-1.8c.8-1.5 1.2-3.3 1.3-5.2h3a8 8 0 01-4.3 5.2z"/></svg>${L === 'ar' ? 'English' : 'العربية'}</button><a class="btn small" href="/download">${t('نزّل', 'Download')}</a></div></header>
<main id="top">
<div class="hero"><canvas class="aura" width="64" height="64" aria-hidden="true"></canvas><canvas id="floor" aria-hidden="true"></canvas>
<div class="pitch wrap">
<h1><span>${t('مزيكتك.', 'Your music.')}</span> <span>${t('على مزاجك.', 'Your mood.')}</span></h1>
<p class="lead">${t('مشغّل أندرويد للمزيكا اللي على موبايلك واللي أونلاين. لف الحلقة واختار شكله.', 'An Android player for the music on your phone and online. Spin the ring and pick its look.')}</p>
<div class="row">${dlBtn()}<button type="button" class="ghost" data-do="try">${ic('play')}${t('شغّل وجرّب', 'Play and try it')}</button></div>
<p class="meta" data-ver>${t('مجاني، لأندرويد 8 أو أحدث', 'Free, Android 8 or newer')}</p>
</div>
<div class="stage3d" id="stage3d"><div class="space" id="space"><div class="orbit" id="orbit" dir="ltr">${THEMES.map((x, k) => `<button type="button" class="sleeve" data-ring="${k}" style="--ta:${x.accent};--a0:${k * 9}deg" tabindex="-1" aria-hidden="true"><img src="${img(`a/${x.id}-s.webp`)}" alt="" draggable="false"></button>`).join('')}</div>${phone()}</div></div>
<div class="under wrap">
<div class="spin" dir="ltr"><button type="button" data-step="-1" aria-label="${t('الثيم اللي قبله', 'Previous theme')}">${ic('prev')}</button><p aria-live="polite" dir="${L === 'ar' ? 'rtl' : 'ltr'}"><b data-theme-name></b><small data-theme-count></small></p><button type="button" data-step="1" aria-label="${t('الثيم اللي بعده', 'Next theme')}">${ic('next')}</button></div>
<div class="designs" role="group" aria-label="${t('تصميم المشغّل', 'Player design')}"><button type="button" class="chip" data-design="">${t('حسب الثيم', 'Follow the theme')}</button>${DESIGNS.map(([k, a, e]) => `<button type="button" class="chip" data-design="${k}">${t(a, e)}</button>`).join('')}</div>
<p class="tip">${t('دوس مرتين على صورة المشغّل للتشغيل، واسحبها تغيّر الأغنية. المزيكا هنا متولّدة في المتصفح للتجربة.', 'Double-tap the picture in the player to play, swipe it to change songs. The music here is generated in your browser for this demo.')}</p>
</div></div>

<section id="themes" class="wrap">${head(t('40 ثيم، وكل واحد بصورته', '40 themes, 40 pieces of artwork'), t('دوس على أي صورة والصفحة كلها تلبس ألوانها. وفيه كمان 6 ثيمات بسيطة من غير صور.', 'Tap a picture and the whole page takes its colours. There are also 6 plain themes without artwork.'))}
<div class="gallery" role="group" aria-label="${t('كل الثيمات', 'All themes')}">${THEMES.map(x => pick(x, 'tile')).join('')}</div></section>

<section id="tour" aria-label="${t('جولة في التطبيق', 'A tour of the app')}"><div class="pin">
<div class="captions">${TOUR.map(([k, a, e, a2, e2], i) => `<div data-cap="${i}"><h2>${t(a, e)}</h2><p>${t(a2, e2)}</p></div>`).join('')}</div>
<div class="rig"><figure class="morph" id="morph">${TOUR.map(([k, a, e], i) => `<img ${k === 'car' ? 'data-car' : `data-shot="${k}"`} data-slide="${i}" loading="lazy" alt="${t(a, e)}">`).join('')}</figure></div>
<div class="steps-nav" role="group" aria-label="${t('الشاشة', 'Screen')}">${TOUR.map(([k, a, e], i) => `<button type="button" data-go="${i}"><i></i><span>${t(a, e)}</span></button>`).join('')}</div>
</div></section>

<section id="sound" class="wrap">${head(t('ظبّط الصوت بإيدك', 'Shape the sound with your finger'), t('شغّل الأغنية واسحب النقط، هتسمع الفرق على طول. في التطبيق: إكولايزر 10 باند، باص، مساحة وصدى وضغط صوت، ولو تحب كل سماعة تفتكر إعدادها.', 'Play the song and drag the dots to hear it change. In the app: a 10-band equalizer, bass, space, reverb and compression, and each pair of headphones can remember its own sound.'))}
<div class="studio"><canvas id="eq" role="img" aria-label="${t('إكولايزر 10 باند', '10-band equalizer')}"></canvas>
<div class="row"><button type="button" class="chip main" data-do="toggle" data-label></button>${PRESETS.map(([k, a, e]) => `<button type="button" class="chip" data-preset="${k}">${t(a, e)}</button>`).join('')}<button type="button" class="chip" data-do="reverb">${t('صدى', 'Reverb')}</button></div></div></section>

<section id="edit" class="wrap">${head(t('قصّها واعملها نغمة', 'Cut it and make it your ringtone'), t('حرّك المقبضين على الجزء اللي عاجبك واسمعه. التطبيق بيحفظه ملف حقيقي، وفيه دمج وتغيير سرعة وإزالة ضوضاء.', 'Move the two handles around the part you like and listen. The app saves it as a real file, and can also join tracks, change speed and remove noise.'))}
<div class="editor"><canvas id="ed" role="img" aria-label="${t('موجة الأغنية مع مقبضين للقص', 'Waveform with two trim handles')}"></canvas>
<div class="row"><button type="button" class="ghost" data-do="clip">${ic('play')}${t('اسمع الجزء', 'Play selection')}</button><output id="range"></output>
<label class="sl">${t('السرعة', 'Speed')}<input id="spd" type="range" min="0.5" max="1.6" step="0.05" value="1"><output id="spdv">1x</output></label></div></div></section>

<section id="more" class="wrap">${head(t('وفيه كمان', 'Also inside'), t('حاجات صغيرة بتفرق كل يوم.', 'The small things you use every day.'))}
<div class="bento">
${feat('wide', t('دوّر في مكان واحد', 'One search for everything'), t('أغنية أو شيخ أو سورة أو لينك: تلاوات وYouTube وSoundCloud وAudius وأرشيف الإنترنت وراديو، وتنزّل بالجودة اللي تختارها.', 'A song, a reciter, a surah or a link: Quran, YouTube, SoundCloud, Audius, Internet Archive and radio, with downloads in the quality you pick.'), `<div class="fake" dir="auto"><span id="typing"></span></div>`)}
${feat('wide', t('باك اب على Google Drive', 'Backup to your Google Drive'), t('اختار الإيميل ووافق. الباك اب بيرفع الجديد بس، والمسح الكبير بيستأذنك الأول. وينفع كمان على فولدر أو كارت ميموري.', 'Pick your account and allow. Only new files are uploaded, and large deletions are confirmed first. A folder or memory card works too.'), `<div class="sync" aria-hidden="true"><b></b></div>`)}
${feat('wide', t('ركّب شكلك', 'Mix your own look'), t('45 لوجو، 20 شريط تقدم، 28 عيلة أيقونات، 23 اختيار لأعلى المشغّل و7 صور للإشعار.', '45 logos, 20 progress bars, 28 icon families, 23 choices for the top of the player and 7 notification pictures.'))}
${feat('wide', t('اسحب ورتّب', 'Drag things where you want them'), t('الدور والقوايم وأقسام الرئيسية وأزرار المشغّل: امسك وحرّك. وثبّت أي قايمة أو فنان في الرئيسية.', 'The queue, playlists, Home sections and player buttons: hold and move. Pin any playlist or artist to Home.'))}
${feat('', t('من غير نت', 'Offline'), t('اللي على موبايلك واللي نزّلته شغال في أي مكان.', 'Your files and downloads play anywhere.'))}
${feat('', t('كلمات ماشية معاك', 'Synced lyrics'), t('من الملف، أو تلقائي لو فعّلتها.', 'From the file, or fetched if you switch it on.'))}
${feat('', t('نافذة صغيرة', 'Mini window'), t('ملف صوت من أي تطبيق يشتغل فوقه، وتحفظه أو تقصه.', 'Audio from another app plays in a popup, ready to save or trim.'))}
${feat('', t('الفويسات لوحدها', 'Voice notes apart'), t('التسجيلات ليها قسم ومش بتدخل وسط أغانيك.', 'Recordings get their own section.'))}
${feat('', t('مؤقّت نوم', 'Sleep timer'), t('يقفل المزيكا لوحده بعد الوقت اللي تحدده.', 'Stops the music after the time you set.'))}
${feat('', t('عربي بجد', 'Properly Arabic'), t('من اليمين للشمال، بخطوط عربي، وبحث فاهم الهمزات والتشكيل.', 'Right to left, Arabic fonts, search that ignores diacritics.'))}
</div></section>

<section class="wrap" id="trust">${head(t('بتاعك إنت', 'It stays yours'), t('التطبيق معمول من غير ما يجمع عنك حاجة.', 'The app is built to collect nothing about you.'))}
<dl class="trust">${[[t('من غير إعلانات', 'No ads'), t('ولا تتبّع ولا إحصائيات.', 'No tracking or analytics either.')], [t('من غير حساب', 'No account'), t('نزّل وشغّل على طول.', 'Install it and press play.')], [t('سجل الشبكة', 'Network log'), t('تشوف بنفسك الطلبات اللي التطبيق بيعملها.', 'See the requests the app makes.')], [t('الباك اب بتاعك', 'Your backup'), t('بيروح من موبايلك لـ Drive بتاعك مباشرة.', 'It goes from your phone straight to your Drive.')]].map(([h, p]) => `<div><dt>${h}</dt><dd>${p}</dd></div>`).join('')}</dl>
<p class="more"><a href="privacy">${t('سياسة الخصوصية كاملة', 'Read the full privacy policy')}</a></p></section>

<section class="wrap" id="get"><div class="final"><img class="logo" src="${img('logo.webp')}" width="96" height="96" alt=""><h2>${t('خلّيه على موبايلك', 'Put it on your phone')}</h2>
<div class="row">${dlBtn()}</div><p class="meta" data-ver>${t('مجاني، لأندرويد 8 أو أحدث', 'Free, Android 8 or newer')}</p>
<ol class="steps"><li><b>${t('نزّل', 'Download')}</b>${t('دوس الزرار وافتح ملف الـ APK.', 'Tap the button and open the APK file.')}</li><li><b>${t('اسمح', 'Allow')}</b>${t('لو أندرويد سألك، اسمح للمتصفح يثبّت تطبيقات.', 'If Android asks, let your browser install apps.')}</li><li><b>${t('ثبّت', 'Install')}</b>${t('والتحديثات بعد كده بتتثبت فوقه من غير ما تمسح حاجة.', 'Later updates install over it and keep your data.')}</li></ol>
<details><summary>${t('إزاي أتأكد إن الملف أصلي؟', 'How do I check the file is genuine?')}</summary><p class="soft">${t('بصمة شهادة التوقيع (SHA-256) لازم تكون:', 'The signing certificate SHA-256 should be:')}</p><code>727a9badae896f420dfca4cceceeadbfcc9eea24186c16a2423b448993dfb3f8</code></details></div></section>
</main>
<footer><div class="wrap"><span>SUDOPLAY ${t('من', 'by')} SUDOSOC</span><span class="row"><a href="privacy">${t('الخصوصية', 'Privacy policy')}</a><a href="${REPO}">GitHub</a><a href="mailto:ceo@sudosoc.com">ceo@sudosoc.com</a></span></div></footer>
<div class="dock off" id="dock"><img data-art alt=""><div><b data-title></b><small>SUDOPLAY demo</small></div><button type="button" data-do="toggle" data-icon aria-label="${t('تشغيل أو إيقاف', 'Play or pause')}"></button><a class="btn small" href="/download">${t('نزّل', 'Download')}</a></div>`;
}

/* ---------- state to screen ---------- */
const swap = (el, src) => { if (el.getAttribute('src') !== src) el.src = src; };
function applyTheme() {
  const set = { bg1: theme.top, bg2: theme.bottom, card: theme.card, a: theme.accent, b: theme.second, ink: theme.ink, on: theme.on };
  for (const k in set) root.style.setProperty('--' + k, set[k]);
  root.toggleAttribute('data-light', theme.light);
  $('meta[name=theme-color]')?.setAttribute('content', theme.top);
  $$('[data-theme]').forEach(b => b.setAttribute('aria-pressed', b.dataset.theme === theme.id));
  $$('[data-theme-name]').forEach(e => { e.textContent = t(theme.ar, theme.en) });
  const at = THEMES.indexOf(theme);
  $('[data-theme-count]').textContent = t(`${at + 1} من 40`, `${at + 1} of 40`);
  $$('[data-ring]').forEach((b, k) => b.classList.toggle('on', k === at));
  if (!ring.drag) ring.to = near(ring.to, -at * 9);
  $$('[data-shot]').forEach(i => swap(i, img(`s/${theme.id}-${i.dataset.shot}.webp`)));
  swap($('[data-car]'), img(`s/${theme.id}-car.webp`));
  paintAura();
  $$('[data-cover]').forEach(i => swap(i, cover(+i.dataset.cover, true)));
  swap($('#cover'), cover(P.i));
  $$('[data-art]').forEach(i => swap(i, cover(P.i, true)));
  chips(); draw.eq(); draw.editor(); draw.wave(); draw.vis(); drawFloor(performance.now());
}
function sync() {
  const s = SONGS[P.i];
  $$('[data-title]').forEach(e => { e.textContent = t(s.ar, s.en) });
  $$('[data-art]').forEach(i => swap(i, cover(P.i, true)));
  swap($('#cover'), cover(P.i));
  $('#end').textContent = fmt(length(P.i));
  $$('[data-icon]').forEach(b => { b.innerHTML = ic(P.playing ? 'pause' : 'play') });
  $$('[data-label]').forEach(b => { b.textContent = P.playing ? t('إيقاف', 'Pause') : t('شغّل الأغنية', 'Play the song') });
  $('#device').classList.toggle('playing', P.playing);
  $$('[data-song]').forEach(b => b.setAttribute('aria-current', +b.dataset.song === P.i));
  $('#lines').innerHTML = LYRICS[P.i].map((l, k) => `<button type="button" data-line="${k}">${l}</button>`).join('');
  lastLine = -1;
  if (navigator.mediaSession) navigator.mediaSession.playbackState = P.playing ? 'playing' : 'paused';
}
const faves = new Set();
let shuffled = false, repeat = false;
function chips() {
  $('#device').dataset.design = style || theme.lay;
  $$('[data-design]').forEach(b => { if (b.id !== 'device') b.setAttribute('aria-pressed', b.dataset.design === style) });
  const speed = P.speed.toFixed(2).replace(/\.?0+$/, '') + 'x';
  $('[data-do=speed] span').textContent = speed;
  $('[data-do=sleep] span').textContent = sleep ? fmt(Math.max(0, (sleep - Date.now()) / 1000)) : t('نوم', 'Sleep');
  $('[data-do=sleep]').setAttribute('aria-pressed', !!sleep);
  $('[data-do=fav]').setAttribute('aria-pressed', faves.has(P.i));
  $('[data-do=shuffle]').setAttribute('aria-pressed', shuffled);
  $('[data-do=loop]').setAttribute('aria-pressed', repeat);
  $$('[data-preset]').forEach(b => b.setAttribute('aria-pressed', b.dataset.preset === P.preset));
  $('[data-do=reverb]').setAttribute('aria-pressed', P.reverb);
  $$('[data-view]').forEach(v => { v.hidden = v.dataset.view !== view });
  $('#spd').value = P.speed; $('#spdv').textContent = speed;
}
function slide(step) {
  const a = $('.art'); if (!a || calm || !a.animate) return;
  const d = step > 0 ? 70 : -70;
  a.animate([{ translate: d + 'px 0', opacity: 0 }, { translate: '0 0', opacity: 1 }], { duration: 320, easing: 'ease-out' });
}
function badge(n) { const b = $('#badge'); b.innerHTML = ic(n); b.classList.remove('show'); void b.offsetWidth; b.classList.add('show'); }
function showVersion() {
  if (!ver) return;
  const mb = Math.round(ver.size / 1048576);
  $$('[data-ver]').forEach(e => { e.textContent = t(`إصدار ${ver.version}${mb ? `، ${mb} ميجا` : ''}، لأندرويد 8 أو أحدث`, `Version ${ver.version}${mb ? `, ${mb} MB` : ''}, Android 8 or newer`) });
}

/* ---------- canvases ---------- */
function fit(c) { const w = c.clientWidth, h = c.clientHeight, d = Math.min(2, devicePixelRatio || 1); if (c.width !== Math.round(w * d) || c.height !== Math.round(h * d)) { c.width = Math.round(w * d); c.height = Math.round(h * d); } const g = c.getContext('2d'); g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, w, h); return [g, w, h]; }
const bar = (g, x, y, w, h, r = w / 2) => { g.beginPath(); if (g.roundRect) g.roundRect(x, y, w, h, r); else g.rect(x, y, w, h); g.fill(); };
const dot = (g, x, y, r) => { g.beginPath(); g.arc(x, y, r, 0, 7); g.fill(); };
const eqX = (k, w) => 22 + k * (w - 44) / 9, eqY = (v, h) => h / 2 - v / 14 * (h / 2 - 24);
const draw = {
  wave() {
    const c = $('#wave'); if (!c || !c.offsetWidth) return; const [g, w, h] = fit(c), p = PEAKS[P.i], done = clamp(position() / length(P.i), 0, 1), kind = style || theme.lay;
    const ink = getComputedStyle(c).color, a = css('a'), dim = ink.replace('rgb(', 'rgba(').replace(')', ',.25)'), mid = h / 2, x = 6 + done * (w - 12);
    $('#arc').style.strokeDasharray = `${done * 100} 100`;
    if (kind === 'ring' || kind === 'eclipse') { const n = Math.floor(w / 4); for (let k = 0; k < n; k++) { const v = p ? p[Math.floor(k / n * p.length)] : 0.2, bh = Math.max(3, v ** 0.8 * h * 0.95); g.fillStyle = k / n < done ? a : dim; bar(g, k * 4, mid - bh / 2, 2.4, bh); } return; }
    if (kind === 'block') { const n = Math.floor(w / 11); for (let k = 0; k < n; k++) { g.fillStyle = k / n < done ? a : dim; bar(g, k * 11, mid - 5, 8, 10, 2); } return; }
    if (kind === 'cinema') { g.fillStyle = dim; bar(g, 0, mid - 7, w, 14, 7); g.fillStyle = a; bar(g, 0, mid - 7, Math.max(14, done * w), 14, 7); return; }
    g.fillStyle = dim; bar(g, 6, mid - 1.5, w - 12, 3);
    if (kind === 'wave') { g.beginPath(); for (let i = 6; i <= x; i += 2) { const env = Math.sin(Math.PI * (i - 6) / Math.max(1, x - 6)); const y = mid + Math.sin(i / 5 + (P.playing ? position() * 6 : 0)) * env * h * 0.32; i === 6 ? g.moveTo(i, y) : g.lineTo(i, y); } g.strokeStyle = a; g.lineWidth = 2.5; g.shadowColor = a; g.shadowBlur = 8; g.stroke(); g.shadowBlur = 0; }
    else { g.fillStyle = a; bar(g, 6, mid - 2, Math.max(4, x - 6), 4); }
    if (kind === 'quiet') { bar(g, x - 1, mid - 8, 2.5, 16); return; }
    if (kind === 'orbit') { g.shadowColor = a; g.shadowBlur = 14; g.fillStyle = '#fff'; } else g.fillStyle = a;
    dot(g, x, mid, kind === 'neu' ? 9 : 6.5); g.shadowBlur = 0; if (kind === 'neu') { g.fillStyle = css('card'); dot(g, x, mid, 3.5); }
  },
  vis() {
    const c = $('#vis'); if (!c) return; const g = c.getContext('2d'); g.clearRect(0, 0, 96, 56); const q = g.createLinearGradient(0, 0, 96, 0); q.addColorStop(0, css('a')); q.addColorStop(1, css('b')); g.fillStyle = q;
    [0.55, 0.3, 0.9, 0.75, 0.62, 0.45].forEach((rest, k) => { const v = P.playing && analyser && !calm ? 0.15 + spec[3 + k * 9] / 255 * 0.85 : rest; bar(g, 8 + k * 14, 50 - v * 44, 8, v * 44, 3); });
  },
  eq() {
    const c = $('#eq'); if (!c || !c.offsetWidth) return; const [g, w, h] = fit(c);
    g.strokeStyle = css('ink') + '1c'; g.lineWidth = 1; for (const v of [-12, -6, 0, 6, 12]) { g.beginPath(); g.moveTo(0, eqY(v, h)); g.lineTo(w, eqY(v, h)); g.stroke(); }
    const n = Math.min(72, Math.floor(w / 9));
    for (let k = 0; k < n; k++) { const f = 31 * 2 ** (k / n * 9.2), bin = ac ? Math.round(f / (ac.sampleRate / 1024)) : 0, v = P.playing && ac ? Math.min(1, spec[clamp(bin, 0, 511)] / 255 * (1 + k / n * 0.7)) : 0.07 + 0.05 * Math.abs(Math.sin(k * 0.7)); const bh = v * h * 0.8; g.fillStyle = css('b') + '4d'; bar(g, k * w / n + 2, h - 22 - bh, w / n - 4, bh); }
    const pts = P.gains.map((v, k) => [eqX(k, w), eqY(v, h)]);
    g.beginPath(); g.moveTo(0, pts[0][1]); g.lineTo(...pts[0]);
    for (let k = 0; k < 9; k++) { const [x1, y1] = pts[k], [x2, y2] = pts[k + 1], m = (x1 + x2) / 2; g.bezierCurveTo(m, y1, m, y2, x2, y2); }
    g.lineTo(w, pts[9][1]); g.strokeStyle = css('a'); g.lineWidth = 3.5; g.stroke();
    g.font = '11px Rubik, sans-serif'; g.textAlign = 'center';
    pts.forEach(([x, y], k) => { g.fillStyle = css('a'); dot(g, x, y, 9); g.fillStyle = css('bg1'); dot(g, x, y, 3.5); g.fillStyle = css('ink') + 'b0'; g.fillText(BANDS[k] < 1000 ? BANDS[k] : BANDS[k] / 1000 + 'k', x, h - 5); });
  },
  editor() {
    const c = $('#ed'); if (!c || !c.offsetWidth) return; const [g, w, h] = fit(c), p = PEAKS[P.i], n = Math.floor((w - 16) / 5), x0 = 8 + cut[0] * (w - 16), x1 = 8 + cut[1] * (w - 16);
    g.fillStyle = css('a') + '26'; g.fillRect(x0, 0, x1 - x0, h);
    for (let k = 0; k < n; k++) { const x = 8 + k * 5, v = p ? p[Math.floor(k / n * p.length)] : 0.2, bh = Math.max(4, v ** 0.7 * h * 0.85); g.fillStyle = x >= x0 && x <= x1 ? css('a') : css('ink') + '38'; bar(g, x, (h - bh) / 2, 3, bh); }
    for (const x of [x0, x1]) { g.fillStyle = css('a'); g.fillRect(x - 2, 0, 4, h); bar(g, x - 7, h / 2 - 22, 14, 44); }
    if (P.playing) { const x = 8 + position() / length(P.i) * (w - 16); g.fillStyle = css('ink'); g.fillRect(x, 0, 2, h); }
    const d = length(P.i), el = $('#range'); if (el) el.textContent = `${fmt(cut[0] * d)} - ${fmt(cut[1] * d)}`;
  },
};

/* ---------- changing the look: the new colours spread out from where you pressed ---------- */
function wear(next, x, y) {
  if (next === theme) { ring.to = near(ring.to, -THEMES.indexOf(next) * 9); return; }
  const run = () => { theme = next; style = ''; store.set('theme', theme.id); store.set('design', ''); applyTheme(); sync(); };
  if (!document.startViewTransition || calm || busy) return run();
  busy = true;
  const pre = new Image(); pre.src = img(`a/${next.id}.webp`); const ready = pre.decode().catch(() => {});
  Promise.race([ready, new Promise(r => setTimeout(r, 350))]).then(() => {
    const vt = document.startViewTransition(run), far = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y));
    vt.ready.then(() => root.animate({ clipPath: [`circle(0px at ${x}px ${y}px)`, `circle(${far}px at ${x}px ${y}px)`] }, { duration: 700, easing: 'cubic-bezier(.3,.6,.2,1)', pseudoElement: '::view-transition-new(root)' })).catch(() => {});
    vt.finished.finally(() => { busy = false; });
  });
}
let busy = false;

/* the theme's picture, softened once into a tiny canvas that the screen stretches into light */
function paintAura() {
  const c = $('.aura'); if (!c) return; const id = theme.id, pic = new Image();
  pic.onload = () => { if (id !== theme.id) return; const g = c.getContext('2d'); g.clearRect(0, 0, 64, 64); g.filter = 'blur(5px) saturate(1.35)'; g.drawImage(pic, -14, -14, 92, 92); g.filter = 'none'; const fade = g.createLinearGradient(0, 0, 0, 64); fade.addColorStop(0.4, '#000'); fade.addColorStop(0.96, '#0000'); g.globalCompositeOperation = 'destination-in'; g.fillStyle = fade; g.fillRect(0, 0, 64, 64); g.globalCompositeOperation = 'source-over'; };
  pic.src = img(`a/${id}-s.webp`);
}

/* ---------- the ring of forty sleeves around the phone ---------- */
const ring = { at: 0, to: 0, drag: false };
const near = (from, angle) => from + ((((angle - from) % 360) + 540) % 360) - 180;
function layout() {
  const st = $('#stage3d'); if (!st) return;
  const wide = innerWidth > 900, w = st.clientWidth;
  const top = st.getBoundingClientRect().top + scrollY, phoneH = wide ? clamp(innerHeight - top - 176, 390, 704) : Math.min(640, Math.max(520, innerHeight * 0.74));
  const s = phoneH / 704, size = wide ? 92 : 60, R = wide ? clamp(w * 0.4, 460, 620) : 340;
  st.style.setProperty('--s', s); st.style.setProperty('--size', size + 'px'); st.style.setProperty('--R', R + 'px'); st.style.setProperty('--k', wide ? 0.815 : 0.92); st.style.height = phoneH + (wide ? 150 : 134) + 'px';
}
function turn() {
  const o = $('#orbit'); if (!o) return;
  const d = ring.to - ring.at; ring.at += Math.abs(d) < 0.05 || calm ? d : d * 0.09;
  const sway = calm || ring.drag ? 0 : Math.sin(performance.now() / 2600) * 1.6;
  o.style.setProperty('--turn', (ring.at + sway).toFixed(2) + 'deg');
  const kids = o.children;
  for (let k = 0; k < kids.length; k++) { const c = Math.cos((k * 9 + ring.at) * Math.PI / 180); kids[k].style.opacity = (0.16 + 0.84 * Math.max(0, (c + 0.55) / 1.55) ** 1.5).toFixed(3); }
}
const front = () => ((Math.round(-ring.to / 9) % 40) + 40) % 40;

/* ---------- a floor of light that moves with the music ---------- */
function drawFloor(time) {
  const c = $('#floor'); if (!c || !c.offsetWidth) return;
  const w = c.clientWidth, h = c.clientHeight; if (c.width !== w || c.height !== h) { c.width = w; c.height = h; }
  const g = c.getContext('2d'); g.clearRect(0, 0, w, h); const wide = w > 900, cols = wide ? 86 : 46, rows = wide ? 30 : 26, k = calm ? 0 : time / 1000, live = P.playing && analyser && !calm;
  const near1 = hex(theme.accent.slice(1)), far1 = hex(theme.second.slice(1));
  for (let r = 0; r < rows; r++) {
    const z = r / (rows - 1), depth = 1 / (1 + (1 - z) * 2.6), y0 = h * 0.08 + depth * depth * h * 0.9, span = w * (0.55 + depth * 1.15);
    g.fillStyle = str(mix(far1, near1, z)); g.globalAlpha = ((theme.light ? 0.25 : 0.12) + z * (theme.light ? 0.6 : 0.68)) * Math.min(1, z * 2.6, (1 - z) * 5 + 0.25);
    for (let i = 0; i < cols; i++) {
      const u = i / (cols - 1) - 0.5, mirror = Math.abs(u) * 2;
      const beat = live ? (spec[2 + Math.floor(mirror * 70) + r] / 255) ** 2 : 0;
      const lift = (Math.sin(u * 11 + k * 1.1 + r * 0.33) + Math.sin(u * 5 - k * 0.7 + r * 0.61)) * 7 * depth + beat * 120 * depth * depth;
      const x = w / 2 + u * span, size = 1 + depth * 2.4 + beat * 2;
      if (x > -4 && x < w + 4) g.fillRect(x, y0 - lift, size, size);
    }
  }
  g.globalAlpha = 1;
}

/* ---------- the tour: one device, five screens, and it widens into the car ---------- */
let stepNow = -1;
const ease = x => x * x * (3 - 2 * x);
function tour() {
  const sec = $('#tour'); if (!sec) return;
  const r = sec.getBoundingClientRect(); if (r.bottom < 0 || r.top > innerHeight) return;
  const f = clamp(-r.top / Math.max(1, r.height - innerHeight), 0, 1) * 4.4, i = clamp(Math.floor(f + 0.45), 0, 4), m = ease(clamp((f - 3.25) / 0.75, 0, 1));
  const rig = $('.rig'), W = rig.clientWidth, H = rig.clientHeight;
  const ph = Math.min(H, 660, (W - 20) * 2.17), pw = ph / 2.17, cw = Math.min(W, H * 2, 1040), ch = cw / 2;
  const box = $('#morph');
  box.style.width = pw + (cw - pw) * m + 'px'; box.style.height = ph + (ch - ph) * m + 'px';
  const tilt = calm ? 0 : Math.sin(clamp(f - Math.floor(f), 0, 1) * Math.PI * 2) * 5 * (1 - m);
  box.style.transform = `perspective(1400px) rotateY(${tilt.toFixed(2)}deg) rotateZ(${calm ? 0 : (Math.sin(m * Math.PI) * -7).toFixed(2)}deg)`;
  if (i === stepNow) return; stepNow = i;
  $$('[data-slide]').forEach((e, k) => e.classList.toggle('on', k === i));
  $$('[data-cap]').forEach((e, k) => e.classList.toggle('on', k === i));
  $$('[data-go]').forEach((b, k) => { b.setAttribute('aria-current', k === i); });
}

/* ---------- loop ---------- */
let lastLine = -1, bass = 0, tick = 0, seenEq, seenPhone, seenEd, seenHero = true;
function loop(time) {
  requestAnimationFrame(loop); tick++;
  if (analyser) analyser.getByteFrequencyData(spec);
  let v = 0; if (P.playing && analyser) { for (let k = 1; k < 6; k++) v += spec[k]; v = Math.max(0, v / 5 / 255 - 0.45) / 0.55; }
  bass += (v - bass) * (v > bass ? 0.55 : 0.12);
  if (tick % 2 === 0 && seenHero) { const v2 = calm ? 0 : bass; $('.sleeve.on')?.style.setProperty('--bass', v2.toFixed(3)); $('.aura').style.opacity = (theme.light ? 0.38 : 0.5) + v2 * 0.42; }
  tour();
  if (seenHero) { turn(); if (!calm && tick % 2 === 0) drawFloor(time); }
  if (tick % 10 === 1) { const seen = id => { const r = $(id)?.getBoundingClientRect(); return r && r.bottom > 0 && r.top < innerHeight; }; seenEq = seen('#eq'); seenPhone = seen('#device'); seenEd = seen('#ed'); seenHero = seen('.hero'); }
  if (seenEq && P.playing) draw.eq();
  if (P.playing) {
    const pos = position();
    if (seenPhone) { draw.wave(); draw.vis(); $('#now').textContent = fmt(pos); }
    if (seenEd) draw.editor();
    const line = Math.min(5, Math.floor(pos / length(P.i) * 6));
    if (line !== lastLine) { lastLine = line; $$('[data-line]').forEach((e, k) => e.classList.toggle('on', k === line)); $('#lines').style.translate = `0 ${-line * 54}px`; }
  }
  if (sleep && tick % 20 === 0) { if (Date.now() >= sleep) { sleep = 0; pause(); } chips(); }
}
let typed = 0;
function typing() {
  const words = [t('سورة الكهف', 'Surah Al-Kahf'), t('أغاني هادية للمذاكرة', 'calm study music'), 'youtube.com/watch?v=…', t('راديو القرآن الكريم', 'Quran radio')];
  const el = $('#typing'); if (!el) return;
  const w = Math.floor(typed / 40) % words.length, n = calm ? 40 : typed % 40;
  el.textContent = words[w].slice(0, n) + '|'; typed += calm ? 40 : 1;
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
  const space = $('#stage3d'); let sx = 0, sy = 0, base = 0, id = null, moved = false;
  space.addEventListener('pointerdown', e => { if (e.target.closest('.device') || !e.isPrimary) return; id = e.pointerId; sx = e.clientX; sy = e.clientY; base = ring.to; moved = false; });
  space.addEventListener('pointermove', e => {
    if (e.pointerId !== id) { if (e.pointerType === 'mouse' && !calm && !e.target.closest('.device')) { const q = space.getBoundingClientRect(); space.style.setProperty('--ry', ((e.clientX - q.left) / q.width - 0.5) * 12 + 'deg'); } return; }
    const dx = e.clientX - sx; if (!moved && (Math.abs(dx) < 8 || Math.abs(dx) < Math.abs(e.clientY - sy))) return;
    if (!moved) { moved = true; ring.drag = true; space.setPointerCapture(id); }
    ring.to = base + dx * (innerWidth > 900 ? 0.14 : 0.24);
  });
  const done = e => {
    if (e.pointerId !== id) return; id = null;
    if (!moved) return; ring.drag = false; ring.to = Math.round(ring.to / 9) * 9; skip = true; setTimeout(() => { skip = false; }, 60);
    wear(THEMES[front()], e.clientX, e.clientY);
  };
  space.addEventListener('pointerup', done); space.addEventListener('pointercancel', done);
  drag($('#wave'), e => { P.offset = frac(e, $('#wave'), 6) * length(P.i) * 0.995; if (P.playing) play(); else { draw.wave(); $('#now').textContent = fmt(P.offset); } lastLine = -1; });
  const st = $('#stage'); let x = 0, y = 0, last = 0;
  st.addEventListener('pointerdown', e => { x = e.clientX; y = e.clientY; });
  st.addEventListener('pointerup', e => {
    const dx = e.clientX - x;
    if (Math.abs(dx) > 45 && Math.abs(dx) > Math.abs(e.clientY - y)) { const s = dx > 0 ? 1 : -1; badge(s > 0 ? 'next' : 'prev'); go(s); if (!P.playing) play(0); last = 0; chips(); return; }
    if (e.timeStamp - last < 360) { badge(P.playing ? 'pause' : 'play'); toggle(); last = 0; } else last = e.timeStamp;
  });
  $('#spd').addEventListener('input', e => { setSpeed(+e.target.value); chips(); });
  new IntersectionObserver(([e]) => $('#dock').classList.toggle('off', e.isIntersecting), { threshold: 0.05 }).observe($('.hero'));
  new IntersectionObserver(([e]) => $('#dock').classList.toggle('touring', e.isIntersecting), { rootMargin: '-45% 0px -45% 0px' }).observe($('#tour'));
  const last2 = new IntersectionObserver(([e]) => $('#dock').classList.toggle('done', e.isIntersecting), { threshold: 0.3 }); last2.observe($('#get'));
}
const reduced = () => calm ? 'auto' : 'smooth';
let skip = false;
document.addEventListener('click', e => {
  const q = s => e.target.closest(s); let el;
  const at = el2 => { const r = el2.getBoundingClientRect(); return [e.clientX || r.left + r.width / 2, e.clientY || r.top + r.height / 2]; };
  if ((el = q('button[data-theme]'))) { wear(byId(el.dataset.theme), ...at(el)); return; }
  if ((el = q('[data-ring]'))) { if (!skip) wear(THEMES[+el.dataset.ring], ...at(el)); return; }
  if ((el = q('[data-step]'))) { wear(THEMES[(THEMES.indexOf(theme) + +el.dataset.step + 40) % 40], ...at(el)); return; }
  if ((el = q('[data-go]'))) { const s = $('#tour'), top = s.getBoundingClientRect().top + scrollY, i = +el.dataset.go; scrollTo({ top: top + (s.offsetHeight - innerHeight) * Math.min(1, (i === 4 ? 4.2 : i) / 4.4), behavior: reduced() }); return; }
  if ((el = q('button[data-design]'))) { style = el.dataset.design; store.set('design', style); view = 'now'; chips(); draw.wave(); return; }
  if ((el = q('[data-song]'))) { view = 'now'; chips(); select(+el.dataset.song); return; }
  if ((el = q('[data-line]'))) { play(+el.dataset.line / 6 * length(P.i) + 0.01); return; }
  if ((el = q('[data-preset]'))) { const p = PRESETS.find(x => x[0] === el.dataset.preset); P.preset = p[0]; P.gains = [...p[3]]; if (filters) filters.forEach((f, k) => f.gain.setTargetAtTime(P.gains[k], ac.currentTime, 0.05)); chips(); draw.eq(); if (!P.playing) play(); return; }
  if (!(el = q('[data-do]'))) return;
  const a = el.dataset.do;
  if (a === 'toggle') toggle();
  if (a === 'next' || a === 'prev') go(a === 'next' ? (shuffled ? 1 + Math.floor(Math.random() * (SONGS.length - 1)) : 1) : -1);
  if (a === 'try') { if (!P.playing) play(); $('#device').scrollIntoView({ block: 'center', behavior: reduced() }); }
  if (a === 'lang') { const y = scrollY; L = L === 'ar' ? 'en' : 'ar'; store.set('lang', L); mount(); scrollTo(0, y); }
  if (a === 'fav') faves.has(P.i) ? faves.delete(P.i) : faves.add(P.i);
  if (a === 'shuffle') shuffled = !shuffled;
  if (a === 'loop') { repeat = !repeat; P.repeat = repeat; }
  if (a.startsWith('v-')) { const next = a.slice(2); view = view === next ? 'now' : next; }
  if (a === 'toeq') $('#sound').scrollIntoView({ behavior: reduced() });
  if (a === 'speed') { const s = [1, 1.25, 1.5, 0.75]; setSpeed(s[(s.indexOf(P.speed) + 1) % s.length]); }
  if (a === 'sleep') sleep = sleep ? 0 : Date.now() + 60000;
  if (a === 'reverb') { P.reverb = !P.reverb; audio(); wet.gain.setTargetAtTime(P.reverb ? 0.34 : 0, ac.currentTime, 0.05); if (!P.playing) play(); }
  if (a === 'clip') { const d = length(P.i); play(cut[0] * d, [cut[0] * d, cut[1] * d]); }
  chips(); if (a === 'toggle' || a === 'v-now') { draw.wave(); draw.eq(); draw.vis(); }
});
addEventListener('keydown', e => { if (e.code === 'Space' && e.target === document.body) { e.preventDefault(); toggle(); } });

function mount() {
  root.lang = L; root.dir = L === 'ar' ? 'rtl' : 'ltr';
  document.title = t('SUDOPLAY | مشغّل مزيكا لأندرويد', 'SUDOPLAY | Music player for Android');
  $('#app').innerHTML = page();
  stepNow = -1; ring.at = ring.to = -THEMES.indexOf(theme) * 9; layout(); bind(); sync(); applyTheme(); showVersion(); typing(); peaksSoon(); turn(); tour(); document.fonts?.ready.then(layout);
}
function peaksSoon() { const run = () => peaksFor(P.i).then(draw.wave); window.requestIdleCallback ? requestIdleCallback(run, { timeout: 1500 }) : setTimeout(run, 600); }
mount();
let resizing; addEventListener('resize', () => { clearTimeout(resizing); resizing = setTimeout(() => { layout(); stepNow = -1; tour(); drawFloor(performance.now()); draw.eq(); draw.editor(); draw.wave(); }, 150); });
setInterval(typing, 90);
requestAnimationFrame(loop);
document.fonts?.ready.then(() => draw.eq());
if (navigator.mediaSession) { navigator.mediaSession.setActionHandler('play', () => play()); navigator.mediaSession.setActionHandler('pause', pause); }
fetch('/version.json').then(r => r.ok ? r.json() : Promise.reject()).then(v => { ver = v; showVersion(); }).catch(() => {});
})();
