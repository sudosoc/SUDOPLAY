(() => {
  const root = document.documentElement, base = new URL('.', document.currentScript.src).href;
  const get = k => { try { return localStorage.getItem(k) } catch { return null } };
  const set = (k, v) => { try { localStorage.setItem(k, v) } catch {} };
  const $$ = s => [...document.querySelectorAll(s)];

  const lang = l => {
    root.dataset.l = l; root.lang = l; root.dir = l === 'ar' ? 'rtl' : 'ltr';
    $$('[data-lang]').forEach(b => { b.textContent = l === 'ar' ? 'English' : 'عربي' });
  };
  const theme = t => {
    root.dataset.theme = t;
    $$('.sw').forEach(b => b.setAttribute('aria-pressed', b.dataset.t === t));
    $$('img[data-shot]').forEach(i => { i.src = base + 'img/' + t + '-' + i.dataset.shot + '.webp' });
  };
  lang(get('lang') || (navigator.language.startsWith('ar') ? 'ar' : 'en'));
  $$('[data-lang]').forEach(b => b.onclick = () => { const l = root.dataset.l === 'ar' ? 'en' : 'ar'; set('lang', l); lang(l) });
  $$('.sw').forEach(b => b.onclick = () => { set('theme', b.dataset.t); theme(b.dataset.t) });
  const saved = get('theme');
  if (saved && $$('.sw').some(b => b.dataset.t === saved)) theme(saved);

  // the download buttons always point at the newest published APK
  if ($$('[data-apk]').length) fetch('https://api.github.com/repos/sudosoc/SUDOPLAY/releases/latest')
    .then(r => r.ok ? r.json() : Promise.reject())
    .then(r => {
      const a = r.assets.find(x => x.name.endsWith('.apk'));
      if (!a) return;
      $$('[data-apk]').forEach(e => { e.href = a.browser_download_url });
      const mb = Math.round(a.size / 1048576), v = r.tag_name.replace(/^v/, '');
      $$('[data-ver]').forEach(e => { e.textContent = e.lang === 'ar' ? `إصدار ${v}، حجمه ${mb} ميجا` : `Version ${v}, ${mb} MB` });
    }).catch(() => {});
})();
