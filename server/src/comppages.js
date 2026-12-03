// Competition scoring pages: /comp (create / open), /comp/CODE (results, send a track), /comp/CODE/admin (scorer).
// One page for all three; it reads the path itself. Built from taskbuilder/comp.html by taskbuilder/build.mjs.
import compPage from "./comppage.js";
import { site } from "./site.js";
let made = null;   // the page with the site's bar, made once

export function compPages(url, env) {
  const parts = url.pathname.split("/").filter(Boolean);
  if (parts.length > 3 || (parts[2] && parts[2] !== "admin") || (parts[1] && !/^[A-Za-z0-9]{3,12}$/.test(parts[1])))
    return new Response("Not found", { status: 404 });
  return new Response(made || (made = site(compPage, "comp", { mail: env.CONTACT_EMAIL || "" })), {
    headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-cache", "x-robots-tag": "noindex" },   // hidden from the site for now: not listed by search engines either
  });
}
