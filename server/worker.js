const json = (d, status = 200) => Response.json(d, { status, headers: { "cache-control": "no-store" } });
const enc = new TextEncoder();
const hex = b => [...new Uint8Array(b)].map(x => x.toString(16).padStart(2, "0")).join("");
const sha = async s => hex(await crypto.subtle.digest("SHA-256", enc.encode(s)));
const random = n => hex(crypto.getRandomValues(new Uint8Array(n)));
const aes = async env => crypto.subtle.importKey("raw", await crypto.subtle.digest("SHA-256", enc.encode(env.ENC_KEY)), "AES-GCM", false, ["encrypt", "decrypt"]);
async function seal(env, o) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const c = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await aes(env), enc.encode(JSON.stringify(o)));
  return btoa(String.fromCharCode(...iv, ...new Uint8Array(c)));
}
async function open(env, s) {
  const b = Uint8Array.from(atob(s), c => c.charCodeAt(0));
  const p = await crypto.subtle.decrypt({ name: "AES-GCM", iv: b.slice(0, 12) }, await aes(env), b.slice(12));
  return JSON.parse(new TextDecoder().decode(p));
}
const lists = async (env, device) => Promise.all((await env.DB.prepare("SELECT * FROM playlists WHERE device=?").bind(device).all()).results
  .map(async r => ({ id: r.id, name: r.name, ...await open(env, r.data) })));

let ready;
const init = db => ready ||= db.batch([
  "CREATE TABLE IF NOT EXISTS devices(id TEXT PRIMARY KEY, name TEXT, tv INT, version TEXT, seen INT, blocked INT DEFAULT 0, code TEXT, expires INT)",
  "CREATE TABLE IF NOT EXISTS sessions(token TEXT PRIMARY KEY, device TEXT, expires INT)",
  "CREATE TABLE IF NOT EXISTS playlists(id TEXT PRIMARY KEY, device TEXT, name TEXT, host TEXT, data TEXT, updated INT)",
].map(q => db.prepare(q)))
  // Added later; fails harmlessly once the columns exist.
  .then(() => Promise.all(["playing TEXT", "playing_at INT"].map(c => db.prepare("ALTER TABLE devices ADD COLUMN " + c).run().catch(() => {}))))
  .catch(e => { ready = null; throw e; });

export default {
  async fetch(req, env) {
    const path = new URL(req.url).pathname;
    if (!path.startsWith("/api/")) return env.ASSETS.fetch(req);
    if (!env.ENC_KEY || !env.ADMIN_KEY) return json({ error: "Nedostaju tajne" }, 500);
    await init(env.DB);
    const db = (q, ...a) => env.DB.prepare(q).bind(...a);
    const token = (req.headers.get("authorization") || "").slice(7);
    const body = req.method === "POST" ? await req.json().catch(() => ({})) : {};
    const now = Date.now();
    const text = (v, n) => String(v ?? "").trim().slice(0, n);

    if (path === "/api/device") {
      if (token.length < 32) return json({}, 401);
      const id = await sha(token);
      await db("INSERT INTO devices(id,name,tv,version,seen) VALUES(?1,?2,?3,?4,?5) ON CONFLICT(id) DO UPDATE SET name=?2,tv=?3,version=?4,seen=?5",
        id, text(body.name, 60), body.tv ? 1 : 0, text(body.version, 20), now).run();
      if ((await db("SELECT blocked FROM devices WHERE id=?", id).first()).blocked) return json({ blocked: true, playlists: [] });
      await db("UPDATE devices SET playing=?, playing_at=? WHERE id=?", text(body.playing, 120), now, id).run();
      let code;
      if (body.pair) {
        const abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        code = [...crypto.getRandomValues(new Uint8Array(8))].map(x => abc[x % 32]).join("");
        await db("UPDATE devices SET code=?, expires=? WHERE id=?", code, now + 600000, id).run();
      }
      return json({ code, playlists: await lists(env, id) });
    }
    if (path === "/api/pair") {
      const d = await db("UPDATE devices SET code=NULL WHERE code=? AND expires>? AND blocked=0 RETURNING id", text(body.code, 8).toUpperCase(), now).first();
      if (!d) return json({ error: "Kod nije ispravan ili je istekao" }, 400);
      const t = random(32);
      await db("INSERT INTO sessions VALUES(?,?,?)", await sha(t), d.id, now + 30 * 864e5).run();
      return json({ token: t });
    }
    if (path.startsWith("/api/admin")) {
      if (await sha(token) !== await sha(env.ADMIN_KEY)) return json({}, 401);
      if (req.method === "POST" && body.list) await db("DELETE FROM playlists WHERE id=? AND device=?", text(body.list, 40), text(body.id, 64)).run();
      else if (req.method === "POST") await db("UPDATE devices SET blocked=? WHERE id=?", body.blocked ? 1 : 0, text(body.id, 64)).run();
      const d = (await db("SELECT id,name,tv,version,seen,blocked,playing,playing_at FROM devices ORDER BY seen DESC LIMIT 500").all()).results;
      const p = (await db("SELECT id,device,name,host FROM playlists").all()).results;
      return json(d.map(x => ({ ...x, playing: now - x.playing_at < 150000 ? x.playing : "", playlists: p.filter(l => l.device === x.id).map(l => ({ id: l.id, label: `${l.name} (${l.host})` })) })));
    }
    const s = await db("SELECT device FROM sessions JOIN devices ON devices.id=device WHERE token=? AND sessions.expires>? AND blocked=0", await sha(token), now).first();
    if (!s) return json({}, 401);
    if (path === "/api/delete") await db("DELETE FROM playlists WHERE id=? AND device=?", text(body.id, 40), s.device).run();
    if (path === "/api/save") {
      const source = text(body.source, 2000);
      let host;
      try { const u = new URL(source); if (!/^https?:$/.test(u.protocol)) throw 0; host = u.host; }
      catch { return json({ error: "Unesite ispravan http(s) link" }, 400); }
      const count = await db("SELECT COUNT(*) n FROM playlists WHERE device=?", s.device).first("n");
      if (!body.id && count >= 20) return json({ error: "Najviše 20 lista" }, 400);
      const data = await seal(env, { source, user: text(body.user, 200), password: text(body.password, 200) });
      await db("INSERT INTO playlists VALUES(?1,?2,?3,?4,?5,?6) ON CONFLICT(id) DO UPDATE SET name=?3,host=?4,data=?5,updated=?6 WHERE device=?2",
        text(body.id, 40) || "web-" + random(12), s.device, text(body.name, 60) || "Lista", host, data, now).run();
    }
    return json(await lists(env, s.device));
  },
};
