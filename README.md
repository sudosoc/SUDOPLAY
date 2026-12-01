# Website

Source of https://sudoplay.sudosoc.com

- `v2/` the home page: `app.js` builds it, `app.css` styles it, `index.tpl` is the HTML shell (replace `BASE` with the CDN address of a commit of this branch).
- `worker/index.js` serves `/download` (redirect to the newest APK) and `/version.json`.
- `privacy.tpl` is the privacy policy page.

To publish a change: commit here, put the new commit id in the shell's asset addresses and deploy the shell with the worker.
