const REPO = "https://github.com/sudosoc/SUDOPLAY";

async function latest() {
  const page = await fetch(`${REPO}/releases/latest`, { redirect: "manual", cf: { cacheTtl: 300, cacheEverything: true } });
  const tag = (page.headers.get("location") || "").split("/releases/tag/")[1];
  if (!tag || !/^v[0-9][0-9A-Za-z.\-]*$/.test(tag)) return null;
  const version = tag.slice(1);
  return { version, url: `${REPO}/releases/download/${tag}/SUDOPLAY-${version}.apk` };
}

export default {
  async fetch(request) {
    const { pathname } = new URL(request.url);
    if (pathname !== "/download" && pathname !== "/version.json") return new Response("Not found", { status: 404 });
    const r = await latest().catch(() => null);
    const head = r && await fetch(r.url, { method: "HEAD", cf: { cacheTtl: 300 } }).catch(() => null);
    const ok = head && head.ok;
    if (pathname === "/version.json") {
      if (!ok) return Response.json({ error: "unavailable" }, { status: 503 });
      return Response.json({ version: r.version, size: Number(head.headers.get("content-length")) || 0 }, { headers: { "cache-control": "public, max-age=300" } });
    }
    return new Response(null, { status: 302, headers: { location: ok ? r.url : `${REPO}/releases/latest`, "cache-control": "no-store" } });
  },
};
