# Website

Source of https://sudoplay.sudosoc.com

- `v2/` the pages: `app.js` builds the home page, `app.css` styles it, `legal.css` styles the privacy page, `index.tpl` is the HTML shell.
- `img/a` is the app's theme artwork, `img/s` its screens in every theme.
- `worker/index.js` serves `/download` (redirect to the newest APK) and `/version.json`.
- `privacy.tpl` is the privacy policy page.

To publish a change: commit here, replace `BASE` in `index.tpl` and `privacy.tpl` with the CDN address of that commit (ending in `/`), and deploy both pages with the worker.
