// Pinta lo que OpenDocument.core no dibuja. Corre antes que sus programas, sobre la página ya armada.
// Solo agrega estilos y dibujos sin texto editable: nunca cambia el contenido ni el orden de los elementos.
(function () {
"use strict";
var W = window.WINI, EMU = 9525, cache = {};
function parte(n) { if (!(n in cache)) cache[n] = W.partes[n] ? new DOMParser().parseFromString(W.partes[n], "text/xml").documentElement : null; return cache[n]; }
function hijos(n, t) { var r = []; if (n) for (var c = n.firstElementChild; c; c = c.nextElementSibling) if (!t || c.nodeName === t) r.push(c); return r; }
function hijo(n) { for (var i = 1; i < arguments.length && n; i++) n = hijos(n, arguments[i])[0]; return n || null; }
function todos(n, t) { return n ? Array.prototype.slice.call(n.getElementsByTagName(t)) : []; }
function at(n, a) { return n ? n.getAttribute(a) : null; }
function val(n) { return at(n, "w:val"); }
function num(v, d) { v = parseFloat(v); return isNaN(v) ? (d || 0) : v; }
function si(n) { if (!n) return false; var v = val(n); return v !== "0" && v !== "false" && v !== "off" && v !== "none"; }
function tw(v) { return num(v) / 15; } // twips a px
function el(t, css, p) { var e = document.createElement(t); if (css) e.style.cssText = css; if (p) p.appendChild(e); return e; }
function dentro(n, f) { for (n = n.parentNode; n && n.nodeType === 1; n = n.parentNode) if (f(n.nodeName)) return true; return false; }
function rels(n) { var i = n.lastIndexOf("/") + 1, r = {}; hijos(parte(n.slice(0, i) + "_rels/" + n.slice(i) + ".rels"), "Relationship").forEach(function (x) {
  var d = at(x, "Target"), p = d[0] === "/" ? [] : n.slice(0, i - 1).split("/"); d.replace(/^\//, "").split("/").forEach(function (s) { if (s === "..") p.pop(); else if (s !== ".") p.push(s); }); r[at(x, "Id")] = p.join("/"); }); return r; }

// ---- colores ----
var esquema = {};
function cargarTema(n) { var t = parte(n), e = t && todos(t, "a:clrScheme")[0]; hijos(e).forEach(function (c) { var x = c.firstElementChild; esquema[c.nodeName.slice(2)] = at(x, "lastClr") || at(x, "val"); }); }
function rgb(h) { return [0, 2, 4].map(function (i) { return parseInt(h.substr(i, 2), 16) || 0; }); }
function hex(c) { return "#" + c.map(function (v) { return ("0" + Math.max(0, Math.min(255, Math.round(v))).toString(16)).slice(-2); }).join(""); }
function luz(c, mod, off) { // cambia la luminosidad como Office
  var r = c[0] / 255, g = c[1] / 255, b = c[2] / 255, M = Math.max(r, g, b), m = Math.min(r, g, b), l = (M + m) / 2, d = M - m, s = d ? d / (1 - Math.abs(2 * l - 1)) : 0, h = 0;
  if (d) h = M === r ? ((g - b) / d + 6) % 6 : M === g ? (b - r) / d + 2 : (r - g) / d + 4;
  l = Math.max(0, Math.min(1, l * mod + off)); var C = (1 - Math.abs(2 * l - 1)) * s, X = C * (1 - Math.abs(h % 2 - 1)), q = l - C / 2;
  return [[C, X, 0], [X, C, 0], [0, C, X], [0, X, C], [X, 0, C], [C, 0, X]][Math.floor(h) % 6].map(function (v) { return (v + q) * 255; });
}
function aclarar(c, k) { return c.map(function (v) { v /= 255; v = v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); v = 1 - (1 - v) * k; return 255 * (v <= .0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - .055); }); }
var ALIAS = { tx1: "dk1", bg1: "lt1", tx2: "dk2", bg2: "lt2", text1: "dk1", dark1: "dk1", background1: "lt1", light1: "lt1", text2: "dk2", dark2: "dk2", background2: "lt2", light2: "lt2", hyperlink: "hlink" };
function tema(n) { return esquema[ALIAS[n] || n]; }
function colorA(n) { // <a:srgbClr>, <a:schemeClr>... dentro de n
  var x = n && hijos(n).filter(function (c) { return /Clr$/.test(c.nodeName); })[0]; if (!x) return null;
  var h = x.nodeName === "a:srgbClr" ? at(x, "val") : x.nodeName === "a:sysClr" ? at(x, "lastClr") : x.nodeName === "a:schemeClr" ? tema(at(x, "val")) : ({ black: "000000", white: "FFFFFF", red: "FF0000" })[at(x, "val")]; if (!h) return null;
  var c = rgb(h), mod = 1, off = 0, alfa = 1; hijos(x).forEach(function (m) { var v = num(at(m, "val")) / 1e5; switch (m.nodeName) { case "a:lumMod": mod = v; break; case "a:lumOff": off = v; break; case "a:shade": c = c.map(function (k) { return k * v; }); break; case "a:tint": c = aclarar(c, v); break; case "a:alpha": alfa = v; } });
  if (mod !== 1 || off) c = luz(c, mod, off); return alfa < 1 ? "rgba(" + c.map(Math.round).join(",") + "," + alfa + ")" : hex(c);
}
function relleno(n) { if (!n) return null; if (hijo(n, "a:noFill")) return "none"; var s = hijo(n, "a:solidFill"), g = hijo(n, "a:gradFill");
  if (s) return colorA(s); if (g) { var p = hijos(hijo(g, "a:gsLst"), "a:gs"), a = num(at(hijo(g, "a:lin"), "ang")) / 60000 + 90; return "linear-gradient(" + a + "deg," + p.map(function (x) { return colorA(x) + " " + num(at(x, "pos")) / 1000 + "%"; }).join(",") + ")"; } return null; }
function colorW(n, a, t) { // color de Word: literal o del tema con tinte
  if (!n) return null; var k = at(n, "w:" + t), h = k && tema(k), v = at(n, "w:" + a);
  if (h) { var c = rgb(h), ti = at(n, "w:" + t + "Tint"), so = at(n, "w:" + t + "Shade"); if (ti) { ti = parseInt(ti, 16) / 255; c = luz(c, ti, 1 - ti); } if (so) c = luz(c, parseInt(so, 16) / 255, 0); return hex(c); }
  return v && v !== "auto" && /^[0-9a-f]{6}$/i.test(v) ? "#" + v : null;
}
function sombra(shd) { if (!shd) return null; var v = val(shd), f = colorW(shd, "fill", "themeFill"), c = colorW(shd, "color", "themeColor"), p = /^pct(\d+)$/.exec(v || "");
  if (v === "solid") return c || "#000000"; if (p) { var x = rgb((c || "#000000").slice(1)), y = rgb((f || "#ffffff").slice(1)), q = p[1] / 100; return hex(x.map(function (k, i) { return k * q + y[i] * (1 - q); })); } return f; }
function oscuro(h) { if (!h || h[0] !== "#") return false; var c = rgb(h.slice(1)); return c[0] * .299 + c[1] * .587 + c[2] * .114 < 110; }
function linea(b) { var v = val(b); if (!b || v === "nil" || v === "none") return null; return Math.max(1, num(at(b, "w:sz"), 4) / 6) + "px " + (v === "double" ? "double" : /dash/i.test(v) ? "dashed" : /dot/i.test(v) ? "dotted" : "solid") + " " + (colorW(b, "color", "themeColor") || "#000"); }

// ---- gráficas ----
function grafica(n, w, h) {
  var cs = parte(n), c = hijo(cs, "c:chart"), area = hijo(c, "c:plotArea"); if (!area) return null;
  var NS = "http://www.w3.org/2000/svg", svg = document.createElementNS(NS, "svg"); svg.setAttribute("viewBox", "0 0 " + w + " " + h); svg.setAttribute("width", w); svg.setAttribute("height", h); svg.style.cssText = "display:block;font-family:Calibri,Carlito,Roboto,sans-serif";
  function s(t, a, x) { var e = document.createElementNS(NS, t); for (var k in a) if (a[k] != null) e.setAttribute(k, a[k]); if (x != null) e.textContent = x; svg.appendChild(e); return e; }
  s("rect", { x: 0, y: 0, width: w, height: h, fill: relleno(hijo(cs, "c:spPr")) || "#fff" });
  function pts(x) { var r = [], k = x && (todos(x, "c:numCache")[0] || todos(x, "c:strCache")[0] || todos(x, "c:numLit")[0] || todos(x, "c:lvl")[0]); hijos(k, "c:pt").forEach(function (p) { r[+at(p, "idx")] = hijo(p, "c:v").textContent; }); return r; }
  function acento(i) { var a = "#" + (tema("accent" + (i % 6 + 1)) || "4472C4"); return i < 6 ? a : hex(luz(rgb(a.slice(1)), .7, 0)); }
  var fs = Math.max(9, Math.min(18, h / 22)), arriba = 8, ley = [], grupos = hijos(area).filter(function (g) { return /Chart$/.test(g.nodeName); });
  var series = [], cats = [], pastel = null;
  grupos.forEach(function (g) { var t = g.nodeName.slice(2).replace(/3D/, "").replace("Chart", ""); hijos(g, "c:ser").forEach(function (x) {
    var i = num(at(hijo(x, "c:idx"), "val"), series.length), sp = hijo(x, "c:spPr"), v = pts(hijo(x, "c:val") || hijo(x, "c:yVal")).map(Number), k = pts(hijo(x, "c:cat") || hijo(x, "c:xVal")); if (k.length > cats.length) cats = k;
    var ln = colorA(hijo(sp, "a:ln", "a:solidFill")), co = colorA(hijo(sp, "a:solidFill")), dpt = {}; hijos(x, "c:dPt").forEach(function (d) { dpt[at(hijo(d, "c:idx"), "val")] = colorA(hijo(d, "c:spPr", "a:solidFill")); });
    var o = { t: t, v: v, x: k, n: pts(hijo(x, "c:tx"))[0] || "Serie " + (i + 1), c: (/line|scatter/.test(t) ? ln || co : co || ln) || acento(i), d: dpt, gap: num(at(hijo(g, "c:gapWidth"), "val"), 150) / 100, dir: at(hijo(g, "c:barDir"), "val"), g: at(hijo(g, "c:grouping"), "val"), vario: at(hijo(g, "c:varyColors"), "val") === "1" }; series.push(o); if (/pie|doughnut/.test(t) && !pastel) pastel = o; }); });
  if (!series.length || /surface|radar|bubble|stock/.test(series[0].t)) return null;
  var N = Math.max.apply(0, series.map(function (x) { return x.v.length; }).concat(cats.length)), i; for (i = 0; i < N; i++) if (cats[i] == null && !cats.length || cats[i] === undefined) cats[i] = cats[i] || String(i + 1);
  var ti = hijo(c, "c:title"), txt = ti && todos(ti, "a:t").map(function (x) { return x.textContent; }).join(""); if (!txt && series.length === 1 && (ti || at(hijo(c, "c:autoTitleDeleted"), "val") !== "1")) txt = series[0].n;
  if (txt) { s("text", { x: w / 2, y: arriba + fs * 1.3, "text-anchor": "middle", "font-size": fs * 1.35, "font-weight": 600, fill: "#404040" }, txt); arriba += fs * 2.2; }
  var uno = pastel || (series.length === 1 && series[0].vario);
  if (uno) cats.forEach(function (k, i) { ley.push([k, (pastel || series[0]).d[i] || acento(i)]); }); else series.forEach(function (x) { ley.push([x.n, x.c]); });
  var abajo = h - 8, der = w - 10, lp = hijo(c, "c:legend"), pos = at(hijo(lp, "c:legendPos"), "val") || "r";
  if (lp) { var largo = Math.min(w * .35, Math.max.apply(0, ley.map(function (l) { return String(l[0]).length; })) * fs * .55 + 22);
    if (pos === "b" || pos === "t") { var y0 = pos === "b" ? h - fs : arriba + fs * .7, x0 = Math.max(6, (w - largo * ley.length) / 2); ley.forEach(function (l, i) { s("rect", { x: x0 + i * largo, y: y0 - fs * .4, width: 8, height: 8, fill: l[1] }); s("text", { x: x0 + i * largo + 12, y: y0 + fs * .35, "font-size": fs, fill: "#404040" }, l[0]); }); if (pos === "b") abajo -= fs * 1.8; else arriba += fs * 1.8; }
    else { der = w - largo - 8; var yy = Math.max(arriba + fs, (h - ley.length * fs * 1.5) / 2); ley.forEach(function (l, i) { s("rect", { x: der + 6, y: yy + i * fs * 1.5 - 7, width: 8, height: 8, fill: l[1] }); s("text", { x: der + 18, y: yy + i * fs * 1.5 + 1, "font-size": fs, fill: "#404040" }, l[0]); }); } }
  if (pastel) { var tot = pastel.v.reduce(function (a, b) { return a + (b || 0); }, 0) || 1, R = Math.min(der - 10, abajo - arriba) / 2 * .92, cx = der / 2, cy = (arriba + abajo) / 2, a0 = -Math.PI / 2;
    pastel.v.forEach(function (v, i) { var a1 = a0 + v / tot * 2 * Math.PI, f = pastel.d[i] || acento(i); if (v >= tot * .9999) s("circle", { cx: cx, cy: cy, r: R, fill: f }); else s("path", { d: "M" + cx + " " + cy + "L" + (cx + R * Math.cos(a0)) + " " + (cy + R * Math.sin(a0)) + "A" + R + " " + R + " 0 " + (a1 - a0 > Math.PI ? 1 : 0) + " 1 " + (cx + R * Math.cos(a1)) + " " + (cy + R * Math.sin(a1)) + "Z", fill: f, stroke: "#fff" }); a0 = a1; });
    if (/doughnut/.test(pastel.t)) s("circle", { cx: cx, cy: cy, r: R * .55, fill: "#fff" }); return svg; }
  var barras = series.filter(function (x) { return x.t === "bar"; }), acost = barras.length && barras[0].dir === "bar", apil = series.some(function (x) { return /stacked/i.test(x.g || ""); }), cien = series.some(function (x) { return x.g === "percentStacked"; });
  var suma = [], neg = [];
  for (i = 0; i < N; i++) { suma[i] = 0; neg[i] = 0; series.forEach(function (x) { var v = x.v[i] || 0; if (v > 0) suma[i] += v; else neg[i] += v; }); }
  var lo = apil ? Math.min.apply(0, neg) : Math.min.apply(0, series.map(function (x) { return Math.min.apply(0, x.v.filter(isFinite)); })), hi = apil ? Math.max.apply(0, suma) : Math.max.apply(0, series.map(function (x) { return Math.max.apply(0, x.v.filter(isFinite)); }));
  if (cien) { lo = 0; hi = 1; } var esc = hijo(todos(area, "c:valAx")[0], "c:scaling"), fmin = at(hijo(esc, "c:min"), "val"), fmax = at(hijo(esc, "c:max"), "val");
  lo = fmin != null ? +fmin : Math.min(0, lo); hi = fmax != null ? +fmax : Math.max(0, hi); if (hi === lo) hi = lo + 1; var paso = Math.pow(10, Math.floor(Math.log10((hi - lo) / 4))); [1, 2, 5, 10].some(function (k) { if ((hi - lo) / (paso * k) <= 7) { paso *= k; return true; } });
  if (fmax == null && !cien) hi = Math.ceil(hi / paso - 1e-9) * paso ; if (fmax == null && !cien && hi > 0 && hi - (apil ? Math.max.apply(0, suma) : Math.max.apply(0, series.map(function (x) { return Math.max.apply(0, x.v.filter(isFinite)); }))) < paso * .05) hi += paso; if (fmin == null) lo = Math.floor(lo / paso + 1e-9) * paso;
  function eti(v) { return cien ? Math.round(v * 100) + "%" : (Math.abs(v) < 1e-9 ? 0 : +v.toPrecision(6)).toLocaleString("en-US"); }
  var izq = 12 + (acost ? Math.min(w * .3, Math.max.apply(0, cats.map(function (k) { return String(k).length; }).concat(1)) * fs * .55) : Math.max(eti(hi).length, eti(lo).length) * fs * .58), fondo = abajo - fs * 1.6, aw = der - izq, ah = fondo - arriba, L = acost ? aw : ah;
  function P(v) { return (v - lo) / (hi - lo) * L; }
  for (var g = lo; g <= hi + paso * 1e-6; g += paso) { if (acost) { s("line", { x1: izq + P(g), x2: izq + P(g), y1: arriba, y2: fondo, stroke: "#d9d9d9" }); s("text", { x: izq + P(g), y: fondo + fs * 1.2, "text-anchor": "middle", "font-size": fs, fill: "#595959" }, eti(g)); } else { s("line", { x1: izq, x2: der, y1: fondo - P(g), y2: fondo - P(g), stroke: "#d9d9d9" }); s("text", { x: izq - 5, y: fondo - P(g) + fs * .35, "text-anchor": "end", "font-size": fs, fill: "#595959" }, eti(g)); } }
  var disp = series[0].t === "scatter", ancho = (acost ? ah : aw) / Math.max(1, N), cada = Math.max(1, Math.ceil(N * fs * 3 / aw));
  if (!disp) for (i = 0; i < N; i++) if (cats[i] != null && (acost || i % cada === 0)) { var ct = String(cats[i]); if (ct.length > 22) ct = ct.slice(0, 21) + "…"; if (acost) s("text", { x: izq - 5, y: fondo - (i + .5) * ancho + fs * .35, "text-anchor": "end", "font-size": fs, fill: "#595959" }, ct); else s("text", { x: izq + (i + .5) * ancho, y: fondo + fs * 1.2, "text-anchor": "middle", "font-size": fs, fill: "#595959" }, ct); }
  var pila = [], pilaN = [], bi = 0; for (i = 0; i < N; i++) pila[i] = pilaN[i] = 0;
  series.forEach(function (x) { if (x.t === "bar") { var b = ancho / ((apil ? 1 : barras.length) + x.gap), off = b * x.gap / 2 + (apil ? 0 : b * bi++);
      x.v.forEach(function (v, j) { if (!isFinite(v)) return; if (cien) v = v / (suma[j] || 1); var q = v < 0 ? pilaN : pila, d = apil ? q[j] : 0; if (apil) q[j] += v; var a = P(Math.max(lo, d)), z = P(d + v), m = Math.min(a, z), t = Math.abs(z - a), f = x.d[j] || (uno ? acento(j) : x.c); if (!apil) { a = P(Math.max(lo, 0)); m = Math.min(a, z); t = Math.abs(z - a); }
        if (acost) s("rect", { x: izq + m, y: fondo - j * ancho - off - b, width: t, height: b, fill: f }); else s("rect", { x: izq + j * ancho + off, y: fondo - m - t, width: b, height: t, fill: f }); }); }
    else { var xs = disp ? x.x.map(Number) : null, x1 = xs && Math.min.apply(0, xs), x2 = xs && Math.max.apply(0, xs), p = []; x.v.forEach(function (v, j) { if (!isFinite(v)) return; if (apil) { pila[j] += v; v = pila[j]; if (cien) v /= suma[j] || 1; } p.push([izq + (disp ? (xs[j] - x1) / ((x2 - x1) || 1) * aw : (j + .5) * ancho), fondo - P(v)]); });
      if (x.t === "area" && p.length) s("path", { d: "M" + p[0][0] + " " + (fondo - P(Math.max(lo, 0))) + "L" + p.map(function (q) { return q.join(" "); }).join("L") + "L" + p[p.length - 1][0] + " " + (fondo - P(Math.max(lo, 0))) + "Z", fill: x.c, "fill-opacity": .75 });
      else { if (!disp) s("polyline", { points: p.join(" "), fill: "none", stroke: x.c, "stroke-width": 2.2, "stroke-linejoin": "round" }); p.forEach(function (q) { s("circle", { cx: q[0], cy: q[1], r: disp ? 3.5 : 2.4, fill: x.c }); }); } } });
  return svg;
}

// Formas de Office en CSS. Lo que no está aquí queda como rectángulo.
var FORMAS = { ellipse: "border-radius:50%", triangle: "clip-path:polygon(50% 0,100% 100%,0 100%)", rtTriangle: "clip-path:polygon(0 0,100% 100%,0 100%)", diamond: "clip-path:polygon(50% 0,100% 50%,50% 100%,0 50%)", parallelogram: "clip-path:polygon(25% 0,100% 0,75% 100%,0 100%)", trapezoid: "clip-path:polygon(25% 0,75% 0,100% 100%,0 100%)", hexagon: "clip-path:polygon(25% 0,75% 0,100% 50%,75% 100%,25% 100%,0 50%)", octagon: "clip-path:polygon(29% 0,71% 0,100% 29%,100% 71%,71% 100%,29% 100%,0 71%,0 29%)", pentagon: "clip-path:polygon(50% 0,100% 38%,81% 100%,19% 100%,0 38%)", star5: "clip-path:polygon(50% 0,62% 38%,100% 38%,69% 59%,81% 100%,50% 75%,19% 100%,31% 59%,0 38%,38% 38%)",
  rightArrow: "clip-path:polygon(0 25%,F 25%,F 0,100% 50%,F 100%,F 75%,0 75%)", leftArrow: "clip-path:polygon(100% 25%,G 25%,G 0,0 50%,G 100%,G 75%,100% 75%)", upArrow: "clip-path:polygon(50% 0,100% 50%,75% 50%,75% 100%,25% 100%,25% 50%,0 50%)", downArrow: "clip-path:polygon(25% 0,75% 0,75% 50%,100% 50%,50% 100%,0 50%,25% 50%)", homePlate: "clip-path:polygon(0 0,F 0,100% 50%,F 100%,0 100%)", chevron: "clip-path:polygon(0 0,F 0,100% 50%,F 100%,0 100%,H 50%)" };
function forma(e, sp, w, h) { var g = hijo(sp, "a:prstGeom"), p = at(g, "prst"); if (!p) return; if (/^(round|snip)/.test(p)) { var a = hijo(g, "a:avLst", "a:gd"), v = a ? num((at(a, "fmla") || "").replace("val ", ""), 16667) : 16667; e.style.borderRadius = Math.min(w, h) * v / 1e5 + "px"; return; }
  var f = FORMAS[p]; if (f) { var k = Math.min(50, h / 2 / w * 100); e.style.cssText += ";" + f.replace(/F/g, 100 - k + "%").replace(/G/g, k + "%").replace(/H/g, k + "%"); } }
function borde(sp, d) { var ln = hijo(sp, "a:ln"), c = colorA(hijo(ln, "a:solidFill")) || (ln && !hijo(ln, "a:noFill") ? d : null); return c ? Math.max(1, num(at(ln, "w"), 9525) / EMU) + "px " + (hijo(ln, "a:prstDash") && at(hijo(ln, "a:prstDash"), "val") !== "solid" ? "dashed " : "solid ") + c : null; }

function pintarPic(p, R, w, h, padre, css) { // imagen con recorte y transparencia
  var bf = hijos(p).filter(function (x) { return /:blipFill$/.test(x.nodeName); })[0], b = hijo(bf, "a:blip"), src = b && W.medios[R[at(b, "r:embed")]], svgb = b && todos(b, "asvg:svgBlip")[0]; if (!src && svgb) src = W.medios[R[at(svgb, "r:embed")]]; if (!src) return null;
  var r = hijo(bf, "a:srcRect"), l = num(at(r, "l")) / 1e5, t = num(at(r, "t")) / 1e5, d = num(at(r, "r")) / 1e5, a = num(at(r, "b")) / 1e5, caja = el("div", "overflow:hidden;width:" + w + "px;height:" + h + "px;" + (css || ""), padre), iw = w / (1 - l - d), ih = h / (1 - t - a), im = el("img", "position:absolute;max-width:none;width:" + iw + "px;height:" + ih + "px;left:" + -l * iw + "px;top:" + -t * ih + "px", caja); im.src = src;
  if (!/absolute/.test(caja.style.position)) caja.style.position = "relative"; var am = hijo(b, "a:alphaModFix"), lu = hijo(b, "a:lum"); if (am) caja.style.opacity = num(at(am, "amt"), 1e5) / 1e5; else if (num(at(lu, "bright")) >= 3e4) caja.style.opacity = .3;
  if (hijo(b, "a:grayscl")) im.style.filter = "grayscale(1)"; return caja;
}

// ==================== Word ====================
function word() {
  var doc = parte("word/document.xml"), cuerpo = hijo(doc, "w:body"), est = {}, porOmision = null; if (!cuerpo) return; cargarTema("word/theme/theme1.xml");
  var sty = parte("word/styles.xml"); hijos(sty, "w:style").forEach(function (s) { est[at(s, "w:styleId")] = s; if (at(s, "w:type") === "paragraph" && /^(1|true|on)$/.test(at(s, "w:default") || "")) porOmision = at(s, "w:styleId"); });
  function cadenaDe(id) { var r = [], n = 0; while (id && est[id] && n++ < 20) { r.unshift(est[id]); id = val(hijo(est[id], "w:basedOn")); } return r; }
  function prop(lista, nombre) { for (var i = lista.length - 1; i >= 0; i--) { var x = lista[i] && hijo(lista[i], nombre); if (x) return x; } return null; }
  function pPrs(p, extra) { var pp = hijo(p, "w:pPr"); return [hijo(sty, "w:docDefaults", "w:pPrDefault", "w:pPr")].concat(extra || [], cadenaDe(val(hijo(pp, "w:pStyle")) || porOmision).map(function (s) { return hijo(s, "w:pPr"); }), [pp]); }
  function atrib(lista, nombre, a) { for (var i = lista.length - 1; i >= 0; i--) { var x = lista[i] && hijo(lista[i], nombre), v = x && at(x, a); if (v != null) return v; } return null; }

  var nums_ = null, SIMBOLO = { "\uf0b7": "\u2022", "\uf0a7": "\u25aa", "\uf0d8": "\u27a2", "\uf0fc": "\u2713", "\uf076": "\u2756", "\uf0a8": "\u25a1", "\uf06f": "\u25a1", "\uf0e0": "\u2192" };
  // ---- cuerpo: colores, márgenes y sangrías que faltan ----
  function ajeno(n) { return n === "mc:Fallback" || n === "w:txbxContent" || n === "w:pict" || n === "w:drawing"; }
  var viejo = !todos(parte("word/settings.xml"), "w:compatSetting").some(function (x) { return at(x, "w:name") === "compatibilityMode" && +val(x) >= 15; }); // hasta Word 2010 las tablas salen un poco del margen
  function continua(tc) { var v = hijo(tc, "w:tcPr", "w:vMerge"); return v && val(v) !== "restart"; }
  var flujo = document.querySelector(".odr-text-flow"); if (!flujo) return;
  var tds = Array.prototype.filter.call(flujo.querySelectorAll("td"), function (e) { return !e.closest(".odr-text-frame"); }), tcs = todos(cuerpo, "w:tc").filter(function (x) { return !dentro(x, ajeno) && !continua(x); });
  if (tds.length === tcs.length) tcs.forEach(function (tc, i) { celda(tc, tds[i]); });
  function condiciones(tbl, tr, tc, look, filas) { var r = ["wholeTable"], f = filas.indexOf(tr), cs = hijos(tr, "w:tc"), c = cs.indexOf(tc), p1 = look.firstRow ? 1 : 0, c1 = look.firstColumn ? 1 : 0;
    if (!look.noVBand && c >= c1) r.push((c - c1) % 2 ? "band2Vert" : "band1Vert"); if (!look.noHBand && f >= p1) r.push((f - p1) % 2 ? "band2Horz" : "band1Horz");
    if (look.lastColumn && c === cs.length - 1) r.push("lastCol"); if (look.firstColumn && c === 0) r.push("firstCol"); if (look.lastRow && f === filas.length - 1) r.push("lastRow"); if (look.firstRow && f === 0) r.push("firstRow"); return r; }
  function celda(tc, td, simple) {
    var tr = tc.parentNode; while (tr && tr.nodeName !== "w:tr") tr = tr.parentNode; var tbl = tr; while (tbl && tbl.nodeName !== "w:tbl") tbl = tbl.parentNode; if (!tbl) return;
    if (!tbl.wini) { var pr = hijo(tbl, "w:tblPr"), lk = hijo(pr, "w:tblLook"), x = parseInt(val(lk) || "0", 16), g = function (n, b) { var v = at(lk, "w:" + n); return v != null ? v === "1" || v === "true" : !!(x & b); };
      tbl.wini = { pr: pr, est: cadenaDe(val(hijo(pr, "w:tblStyle"))), filas: hijos(tbl, "w:tr"), look: { firstRow: g("firstRow", 32), lastRow: g("lastRow", 64), firstColumn: g("firstColumn", 128), lastColumn: g("lastColumn", 256), noHBand: g("noHBand", 512), noVBand: g("noVBand", 1024) } };
      var m = {}; ["top", "left", "bottom", "right"].forEach(function (l) { var v = null, o = { left: "start", right: "end" }[l]; tbl.wini.est.map(function (s) { return hijo(s, "w:tblPr", "w:tblCellMar"); }).concat([hijo(pr, "w:tblCellMar")]).forEach(function (q) { var y = hijo(q, "w:" + l) || (o && hijo(q, "w:" + o)); if (y) v = tw(at(y, "w:w")); }); m[l] = v == null ? (o ? 7.2 : 0) : v; }); tbl.wini.mar = m; var te = td.closest("table"), lj = val(hijo(pr, "w:jc")); if (!simple && te && viejo && !hijo(pr, "w:tblpPr") && !/center|right|end/.test(lj || "") && !dentro(tbl, function (q) { return q === "w:tc"; })) te.style.marginLeft = "calc(" + (te.style.marginLeft || "0px") + " - " + m.left + "px)"; }
    var T = tbl.wini, pr2 = hijo(tc, "w:tcPr"), fondo = null, neg = false, col = null;
    T.est.forEach(function (s) { var a = sombra(hijo(s, "w:tblPr", "w:shd")) || sombra(hijo(s, "w:tcPr", "w:shd")); if (a) fondo = a; });
    if (T.est.length) condiciones(tbl, tr, tc, T.look, T.filas).forEach(function (k) { T.est.forEach(function (s) { hijos(s, "w:tblStylePr").forEach(function (q) { if (at(q, "w:type") !== k) return; var a = sombra(hijo(q, "w:tcPr", "w:shd")), rp = hijo(q, "w:rPr"), b = hijo(rp, "w:b"), c = colorW(hijo(rp, "w:color"), "val", "themeColor"); if (a) fondo = a; if (b) neg = si(b); if (c) col = c; }); }); });
    var d = hijo(pr2, "w:shd"); if (d) fondo = sombra(d); if (fondo) { td.style.backgroundColor = fondo; if (oscuro(fondo)) td.style.setProperty("--odr-auto-color", "#ffffff"); }
    var tm = hijo(pr2, "w:tcMar"); ["top", "right", "bottom", "left"].forEach(function (l) { var y = hijo(tm, "w:" + l) || hijo(tm, "w:" + { left: "start", right: "end" }[l]); td.style.setProperty("padding-" + l, (y ? tw(at(y, "w:w")) : T.mar[l]) + "px"); });
    if ((neg || col) && !simple) td.querySelectorAll("x-s").forEach(function (s) { if (neg && !s.style.fontWeight) s.style.fontWeight = "bold"; if (col && !s.style.color) s.style.color = col; });
    else if (simple) { if (neg) td.style.fontWeight = "bold"; if (col) td.style.color = col; }
  }
  var ps = todos(cuerpo, "w:p").filter(function (x) { return !dentro(x, ajeno); }), xps = Array.prototype.filter.call(flujo.querySelectorAll("x-p"), function (e) { return !e.closest(".odr-text-frame"); });
  if (ps.length === xps.length) ps.forEach(function (p, i) { var L = pPrs(p), n = prop(L, "w:numPr"); decorar(L, xps[i], !!n); if (n) lista(L, n, xps[i], !hijo(p, "w:pPr", "w:numPr")); saltos(p, xps[i]); });
  // El motor solo dibuja viñetas y números puestos en el párrafo; aquí van los que vienen de su estilo.
  function romano(n) { var r = ""; [[1000, "m"], [900, "cm"], [500, "d"], [400, "cd"], [100, "c"], [90, "xc"], [50, "l"], [40, "xl"], [10, "x"], [9, "ix"], [5, "v"], [4, "iv"], [1, "i"]].forEach(function (x) { while (n >= x[0]) { r += x[1]; n -= x[0]; } }); return r; }
  function cuenta(n, f) { var l = new Array(Math.floor((n - 1) / 26) + 2).join(String.fromCharCode(97 + (n - 1) % 26)); return f === "lowerLetter" ? l : f === "upperLetter" ? l.toUpperCase() : f === "lowerRoman" ? romano(n) : f === "upperRoman" ? romano(n).toUpperCase() : f === "decimalZero" && n < 10 ? "0" + n : f === "none" ? "" : String(n); }
  function lista(L, n, e, mia) {
    var nums = nums_ || (nums_ = { x: parte("word/numbering.xml"), c: {} }), id = null, niv = null; L.forEach(function (q) { var k = hijo(q, "w:numPr"); if (!k) return; if (hijo(k, "w:numId")) id = val(hijo(k, "w:numId")); if (hijo(k, "w:ilvl")) niv = val(hijo(k, "w:ilvl")); }); if (!nums.x || !id || id === "0") return;
    var num_ = hijos(nums.x, "w:num").filter(function (q) { return at(q, "w:numId") === id; })[0], ab = val(hijo(num_, "w:abstractNumId")), abs = hijos(nums.x, "w:abstractNum").filter(function (q) { return at(q, "w:abstractNumId") === ab; })[0]; if (!abs) return;
    if (niv == null) { var es = cadenaDe(val(hijo(L[L.length - 1], "w:pStyle")) || porOmision).map(function (q) { return at(q, "w:styleId"); }), pr = hijos(abs, "w:lvl").filter(function (q) { return es.indexOf(val(hijo(q, "w:pStyle"))) >= 0; })[0]; niv = pr ? at(pr, "w:ilvl") : 0; } niv = +niv;
    function nivel(i) { return hijos(abs, "w:lvl").filter(function (q) { return +at(q, "w:ilvl") === i; })[0]; } function ini(i) { return num(val(hijo(nivel(i), "w:start")), 1); }
    var c = nums.c[ab] || (nums.c[ab] = []), lv = nivel(niv), k; if (!lv) return; c[niv] = c[niv] == null ? ini(niv) : c[niv] + 1; c.length = niv + 1; for (k = 0; k < niv; k++) if (c[k] == null) c[k] = ini(k); if (!mia || e.querySelector(".odr-list-marker")) return;
    var fm = val(hijo(lv, "w:numFmt")), tx = val(hijo(lv, "w:lvlText")) || "", ma = fm === "bullet" ? (SIMBOLO[tx] || (/[\uf000-\uf0ff]/.test(tx) ? "\u2022" : tx)) : tx.replace(/%(\d)/g, function (_, d) { return cuenta(c[d - 1], val(hijo(nivel(d - 1), "w:numFmt"))); }); if (!ma) return;
    var li = hijo(lv, "w:pPr", "w:ind"), iz = atrib(L, "w:ind", "w:left"), co = atrib(L, "w:ind", "w:hanging"), rp = hijo(lv, "w:rPr"), cc = colorW(hijo(rp, "w:color"), "val", "themeColor"); if (iz == null) { iz = at(li, "w:left") || at(li, "w:start") || 0; e.style.marginLeft = tw(iz) + "px"; } if (co == null) co = at(li, "w:hanging") || 0;
    e.dataset.wini = ma; e.style.textIndent = -(tw(co) || .1) + "px"; e.style.setProperty("--wini-a", tw(co) ? tw(co) + "px" : "0"); if (cc) e.style.setProperty("--wini-c", cc);
  }
  function saltos(p, e) { // salto de página al principio o al final del párrafo, y cambio de sección
    var b = todos(p, "w:br").filter(function (x) { return at(x, "w:type") === "page" && !dentro(x, ajeno); }); var T = todos(p, "w:t").concat(todos(p, "w:drawing")).filter(function (x) { return x.nodeName === "w:drawing" || x.textContent; });
    if (b.length) { var ult = b[b.length - 1], pri = b[0]; if (!T.some(function (x) { return ult.compareDocumentPosition(x) & 4; })) e.style.breakAfter = "page"; else if (!T.some(function (x) { return pri.compareDocumentPosition(x) & 2; })) e.style.breakBefore = "page"; }
    var s = hijo(p, "w:pPr", "w:sectPr"); if (s) { var S = todos(cuerpo, "w:sectPr"), g = S[S.indexOf(s) + 1]; if (g && val(hijo(g, "w:type")) !== "continuous") e.style.breakAfter = "page"; }
  }
  function decorar(L, e, lista) {
    var f = sombra(prop(L, "w:shd")); if (f) { e.style.backgroundColor = f; if (oscuro(f)) e.style.setProperty("--odr-auto-color", "#ffffff"); }
    var b = prop(L, "w:pBdr"); if (b) [["top", "Top"], ["bottom", "Bottom"], ["left", "Left"], ["right", "Right"]].forEach(function (l) { var x = hijo(b, "w:" + l[0]), v = linea(x); if (v) { e.style["border" + l[1]] = v; e.style["padding" + l[1]] = num(at(x, "w:space")) * 4 / 3 + "px"; } });
    if (e.style.lineHeight === "normal" && /^["']?(aptos|calibri)/i.test(e.style.fontFamily)) e.style.lineHeight = 1.22; // el alto de esas letras, que Android cambia por otras
    if (!lista) { var h = atrib(L, "w:ind", "w:hanging"), q = atrib(L, "w:ind", "w:firstLine"), v = h != null ? -tw(h) : q != null ? tw(q) : 0; if (v) e.style.textIndent = v + "px"; }
  }

  // ---- encabezado, pie y marca de agua ----
  var sec = todos(cuerpo, "w:sectPr").filter(function (s) { return !dentro(s, function (n) { return n === "w:sectPrChange"; }); })[0], R = rels("word/document.xml"); if (!sec) return;
  var tam = hijo(sec, "w:pgSz"), mar = hijo(sec, "w:pgMar"), pag = { w: tw(at(tam, "w:w") || 12240), h: tw(at(tam, "w:h") || 15840), l: tw(at(mar, "w:left") || 1440), r: tw(at(mar, "w:right") || 1440), t: Math.abs(tw(at(mar, "w:top") || 1440)), b: Math.abs(tw(at(mar, "w:bottom") || 1440)), eh: tw(at(mar, "w:header") || 720), ef: tw(at(mar, "w:footer") || 720) };
  var refs = {}; ["header", "footer"].forEach(function (k) { hijos(sec, "w:" + k + "Reference").forEach(function (x) { refs[k + (at(x, "w:type") || "default")] = R[at(x, "r:id")]; }); });
  var primera = si(hijo(sec, "w:titlePg")), pares = si(hijo(parte("word/settings.xml"), "w:evenAndOddHeaders"));

  function capa(tipo) {
    var c = el("div", "position:absolute;left:0;top:0;width:" + pag.w + "px;height:" + pag.h + "px;overflow:hidden;pointer-events:none;user-select:none;z-index:0;text-align:left;color:#000"); c.className = "wini-capa"; c.setAttribute("aria-hidden", "true"); c.setAttribute("contenteditable", "false");
    ["header", "footer"].forEach(function (k) { var n = refs[k + tipo], x = n && parte(n); if (!x) return; var z = { R: rels(n), capa: c, luego: [] }; z.caja = el("div", "position:absolute;left:" + pag.l + "px;width:" + (pag.w - pag.l - pag.r) + "px;" + (k === "header" ? "top:" + pag.eh + "px" : "bottom:" + pag.ef + "px"), c); z.caja.dataset.k = k; bloques(x, z.caja, z); (c.winiLuego = c.winiLuego || []).push(z); });
    return c;
  }
  function bloques(n, padre, z, ext) { hijos(n).forEach(function (x) { if (x.nodeName === "w:p") parrafo(x, padre, z, ext); else if (x.nodeName === "w:tbl") tabla(x, padre, z); else if (/^w:(sdt|sdtContent|ins|customXml)$/.test(x.nodeName)) bloques(x, padre, z, ext); }); }
  function tabla(t, padre, z) {
    var pr = hijo(t, "w:tblPr"), g = hijos(hijo(t, "w:tblGrid"), "w:gridCol").map(function (c) { return tw(at(c, "w:w")); }), tot = g.reduce(function (a, b) { return a + b; }, 0), jc = val(hijo(pr, "w:jc")), ind = tw(at(hijo(pr, "w:tblInd"), "w:w"));
    var e = el("table", "border-collapse:collapse;table-layout:fixed;width:" + tot + "px;margin:0 " + (jc === "center" ? "auto" : "0") + " 0 " + (jc === "center" ? "auto" : jc === "right" ? "auto" : ind - 7.2 + "px"), padre), cg = el("colgroup", "", e); g.forEach(function (w) { el("col", "width:" + w + "px", cg); });
    var bs = cadenaDe(val(hijo(pr, "w:tblStyle"))).map(function (s) { return hijo(s, "w:tblPr", "w:tblBorders"); }).concat([hijo(pr, "w:tblBorders")]).filter(Boolean), F = hijos(t, "w:tr");
    F.forEach(function (r, i) { var tr = el("tr", "height:" + tw(at(hijo(r, "w:trPr", "w:trHeight"), "w:val")) + "px", e), C = hijos(r, "w:tc"); C.forEach(function (c, j) { var p = hijo(c, "w:tcPr"), td = el("td", "vertical-align:" + ({ center: "middle", bottom: "bottom" }[val(hijo(p, "w:vAlign"))] || "top"), tr); td.colSpan = num(val(hijo(p, "w:gridSpan")), 1); if (continua(c)) { return; } celda(c, td, true);
      [["Top", i ? "insideH" : "top"], ["Bottom", i < F.length - 1 ? "insideH" : "bottom"], ["Left", j ? "insideV" : "left"], ["Right", j < C.length - 1 ? "insideV" : "right"]].forEach(function (l) { var d = hijo(p, "w:tcBorders", "w:" + l[0].toLowerCase()), v = d ? linea(d) : linea(prop(bs, "w:" + l[1])); if (v) td.style["border" + l[0]] = v; }); bloques(c, td, z, cadenaDe(val(hijo(pr, "w:tblStyle"))).map(function (s) { return hijo(s, "w:pPr"); })); }); });
  }
  function letra(e, L) {
    var f = null, i, x, k; for (i = L.length - 1; i >= 0 && !f; i--) { x = L[i] && hijo(L[i], "w:rFonts"); if (x) { k = at(x, "w:asciiTheme") || at(x, "w:hAnsiTheme"); if (k) { var th = parte("word/theme/theme1.xml"), y = th && todos(th, /^major/.test(k) ? "a:majorFont" : "a:minorFont")[0]; f = at(hijo(y, "a:latin"), "typeface"); } f = f || at(x, "w:ascii") || at(x, "w:hAnsi"); } }
    var s = e.style, sz = val(prop(L, "w:sz")), v; s.fontFamily = "'" + (f || "Calibri").replace(/'/g, "") + "'," + (/times|cambria|georgia|garamond|serif|book|roman/i.test(f || "") && !/sans/i.test(f) ? "serif" : "sans-serif"); s.fontSize = num(sz, 20) / 2 + "pt"; if (si(prop(L, "w:b"))) s.fontWeight = "bold"; if (si(prop(L, "w:i"))) s.fontStyle = "italic";
    v = [si(prop(L, "w:u")) ? "underline" : "", si(prop(L, "w:strike")) ? "line-through" : ""].join(" ").trim(); if (v) s.textDecoration = v; v = colorW(prop(L, "w:color"), "val", "themeColor"); if (v) s.color = v; if (si(prop(L, "w:caps"))) s.textTransform = "uppercase"; if (si(prop(L, "w:smallCaps"))) s.fontVariant = "small-caps";
    v = tw(val(prop(L, "w:spacing"))); if (v) s.letterSpacing = v + "px"; v = sombra(prop(L, "w:shd")); if (v) s.backgroundColor = v; v = val(prop(L, "w:vertAlign")); if (v === "superscript" || v === "subscript") { s.verticalAlign = v === "superscript" ? "super" : "sub"; s.fontSize = num(sz, 20) / 3 + "pt"; }
  }
  function parrafo(p, padre, z, ext) {
    var L = pPrs(p, ext), pp = hijo(p, "w:pPr"), base = [hijo(sty, "w:docDefaults", "w:rPrDefault", "w:rPr")].concat(cadenaDe(val(hijo(pp, "w:pStyle")) || porOmision).map(function (s) { return hijo(s, "w:rPr"); }));
    var ln = atrib(L, "w:spacing", "w:line"), re = atrib(L, "w:spacing", "w:lineRule"), jc = val(prop(L, "w:jc")), e = el("div", "position:relative;min-height:1em;white-space:pre-wrap;overflow-wrap:break-word;margin:" + tw(atrib(L, "w:spacing", "w:before")) + "px " + tw(atrib(L, "w:ind", "w:right")) + "px " + tw(atrib(L, "w:spacing", "w:after")) + "px " + tw(atrib(L, "w:ind", "w:left")) + "px", padre);
    e.style.textAlign = { center: "center", right: "right", end: "right", both: "justify" }[jc] || "left"; letra(e, base); e.style.lineHeight = ln == null ? "normal" : re === "exact" || re === "atLeast" ? tw(ln) + "px" : ln / 240 * 1.2; decorar(L, e, false);
    var st = { e: e, campo: null, tras: false, topes: [] }; L.forEach(function (q) { hijos(hijo(q, "w:tabs"), "w:tab").forEach(function (t) { var pos = tw(at(t, "w:pos")); st.topes = st.topes.filter(function (k) { return Math.abs(k.p - pos) > 1; }); if (val(t) !== "clear") st.topes.push({ p: pos, a: val(t) }); }); }); st.topes.sort(function (a, b) { return a.p - b.p; }); st.tab = 0;
    corridas(p, base, st, z, e); if (!e.textContent && !e.querySelector("img")) el("br", "", e);
  }
  function corridas(n, base, st, z, p) { hijos(n).forEach(function (x) { if (x.nodeName === "w:r") corrida(x, base, st, z, p); else if (x.nodeName === "w:fldSimple") { var c = campo(at(x, "w:instr"), st, base.concat([hijo(x, "w:r", "w:rPr")])); if (!c) corridas(x, base, st, z, p); } else if (/^w:(hyperlink|ins|smartTag|sdt|sdtContent|customXml)$/.test(x.nodeName)) corridas(x, base, st, z, p); }); }
  function campo(t, st, L) { var m = /^\s*(PAGE|NUMPAGES|SECTIONPAGES)\b/i.exec(t || ""); if (!m) return false; var s = el("span", "", st.e); letra(s, L); s.className = "wini-num"; s.dataset.f = m[1].toUpperCase(); s.textContent = "1"; return true; }
  function corrida(r, base, st, z, p) {
    var rp = hijo(r, "w:rPr"), L = base.concat(cadenaDe(val(hijo(rp, "w:rStyle"))).map(function (s) { return hijo(s, "w:rPr"); }), [rp]); if (si(prop(L, "w:vanish"))) return;
    hijos(r).forEach(function (x) { switch (x.nodeName) {
      case "w:fldChar": var t = at(x, "w:fldCharType"); if (t === "begin") { st.campo = ""; st.tras = false; } else if (t === "separate") { st.tras = campo(st.campo, st, L); st.campo = null; } else { if (st.campo) campo(st.campo, st, L); st.campo = null; st.tras = false; } break;
      case "w:instrText": if (st.campo != null) st.campo += x.textContent; break;
      case "w:t": if (st.campo == null && !st.tras) { var s = el("span", "", st.e); letra(s, L); s.textContent = x.textContent; } break;
      case "w:br": case "w:cr": st.e = p; st.tab = 0; el("br", "", p); break;
      case "w:tab": var k = st.topes[st.tab++]; if (k && (k.a === "center" || k.a === "right" || k.a === "end")) st.e = el("span", "position:absolute;white-space:pre;left:" + k.p + "px;transform:translateX(" + (k.a === "center" ? "-50%" : "-100%") + ")", p); else if (k) st.e = el("span", "position:absolute;white-space:pre;left:" + k.p + "px", p); else el("span", "display:inline-block;width:48px", st.e); break;
      case "w:drawing": dibujo(x, st, z, p); break;
      case "mc:AlternateContent": var ch = hijo(x, "mc:Choice"); (ch ? todos(ch, "w:drawing") : []).slice(0, 1).forEach(function (d) { dibujo(d, st, z, p); }); if (!ch) todos(x, "w:pict").forEach(function (d) { vml(d, z, p, st); }); break;
      case "w:pict": vml(x, z, p, st); } });
  }
  function colocar(e, w, h, H, V, z, p) { // H y V: {de, off, al}
    var X = { page: [0, pag.w], margin: [pag.l, pag.w - pag.r], column: [pag.l, pag.w - pag.r], character: [pag.l, pag.w - pag.r], leftMargin: [0, pag.l], rightMargin: [pag.w - pag.r, pag.w] }[H.de] || [pag.l, pag.w - pag.r], a = H.al;
    e.style.position = "absolute"; e.style.left = (a === "center" ? (X[0] + X[1] - w) / 2 : a === "right" || a === "outside" ? X[1] - w : a ? X[0] : X[0] + H.off) + "px";
    var Y = { page: [0, pag.h], margin: [pag.t, pag.h - pag.b], topMargin: [0, pag.t], bottomMargin: [pag.h - pag.b, pag.h] }[V.de]; a = V.al; z.capa.insertBefore(e, z.capa.firstChild);
    if (Y) e.style.top = (a === "center" ? (Y[0] + Y[1] - h) / 2 : a === "bottom" || a === "outside" ? Y[1] - h : a ? Y[0] : Y[0] + V.off) + "px"; else z.luego.push(function () { var t = 0, q = p; while (q && q !== z.capa) { t += q.offsetTop; q = q.offsetParent; } e.style.top = t + V.off + "px"; });
  }
  function dibujo(d, st, z, p) {
    var a = d.firstElementChild, x = hijo(a, "wp:extent"), w = num(at(x, "cx")) / EMU, h = num(at(x, "cy")) / EMU, g = hijo(a, "a:graphic", "a:graphicData"), o = g && g.firstElementChild; if (!o) return;
    if (a.nodeName === "wp:inline") { var s = el("span", "display:inline-block;position:relative;vertical-align:bottom;width:" + w + "px;height:" + h + "px", st.e); objeto(o, w, h, s, z); return; }
    var c = el("div", "width:" + w + "px;height:" + h + "px"); function eje(n) { var q = hijo(a, n); return { de: at(q, "relativeFrom"), off: num((hijo(q, "wp:posOffset") || {}).textContent) / EMU, al: (hijo(q, "wp:align") || {}).textContent }; }
    if (at(a, "simplePos") === "1") { var sp = hijo(a, "wp:simplePos"); colocar(c, w, h, { de: "page", off: num(at(sp, "x")) / EMU }, { de: "page", off: num(at(sp, "y")) / EMU }, z, p); } else colocar(c, w, h, eje("wp:positionH"), eje("wp:positionV"), z, p); objeto(o, w, h, c, z);
  }
  function objeto(o, w, h, padre, z) { // imagen, cuadro de texto, forma o grupo
    var n = o.nodeName, sp = hijos(o).filter(function (x) { return /:(spPr|grpSpPr)$/.test(x.nodeName); })[0], xf = hijo(sp, "a:xfrm"), rot = num(at(xf, "rot")) / 60000, vuelta = (rot ? "rotate(" + rot + "deg)" : "") + (at(xf, "flipH") === "1" ? "scaleX(-1)" : ""), e = null;
    if (n === "pic:pic") e = pintarPic(o, z.R, w, h, padre, "position:absolute;left:0;top:0;");
    else if (n === "wps:wsp") { var st = hijo(o, "wps:style"), f = relleno(sp) || colorA(hijo(st, "a:fillRef")), b = borde(sp, colorA(hijo(st, "a:lnRef"))), bp = hijo(o, "wps:bodyPr"), v = { ctr: "center", b: "flex-end" }[at(bp, "anchor")] || "flex-start"; function m(k, d) { var q = at(bp, k); return (q == null ? d : num(q)) / EMU; }
      e = el("div", "position:absolute;left:0;top:0;box-sizing:border-box;width:" + w + "px;height:" + Math.max(h, 1) + "px;display:flex;flex-direction:column;justify-content:" + v + ";padding:" + m("tIns", 45720) + "px " + m("rIns", 91440) + "px " + m("bIns", 45720) + "px " + m("lIns", 91440) + "px", padre); if (f && f !== "none") e.style.background = f; if (b) { if (h < 2 || at(hijo(sp, "a:prstGeom"), "prst") === "line") { e.style.padding = "0"; e.style.borderTop = b; } else e.style.border = b; } forma(e, sp, w, h);
      var t = hijo(o, "wps:txbx", "w:txbxContent"); if (t) bloques(t, e, z); }
    else if (n === "wpg:wgp" || n === "wpg:grpSp") { var c0 = hijo(xf, "a:chOff"), ce = hijo(xf, "a:chExt"), kx = w / (num(at(ce, "cx")) || w * EMU), ky = h / (num(at(ce, "cy")) || h * EMU); e = el("div", "position:absolute;left:0;top:0;width:" + w + "px;height:" + h + "px", padre);
      hijos(o).forEach(function (k) { if (!/^(pic:pic|wps:wsp|wpg:grpSp)$/.test(k.nodeName)) return; var s2 = hijos(k).filter(function (x) { return /:(spPr|grpSpPr)$/.test(x.nodeName); })[0], q = hijo(s2, "a:xfrm"), of = hijo(q, "a:off"), ex = hijo(q, "a:ext"), ww = num(at(ex, "cx")) * kx, hh = num(at(ex, "cy")) * ky; objeto(k, ww, hh, el("div", "position:absolute;left:" + (num(at(of, "x")) - num(at(c0, "x"))) * kx + "px;top:" + (num(at(of, "y")) - num(at(c0, "y"))) * ky + "px;width:" + ww + "px;height:" + hh + "px", e), z); }); }
    if (e && vuelta) e.style.transform = vuelta;
  }
  function vml(n, z, p, st) { todos(n, "v:shape").concat(todos(n, "v:rect")).forEach(function (s) {
    var c = {}; (at(s, "style") || "").split(";").forEach(function (x) { var i = x.indexOf(":"); if (i > 0) c[x.slice(0, i).trim()] = x.slice(i + 1).trim(); }); function u(v) { var k = /^(-?[\d.]+)(pt|in|cm|mm|px)?$/.exec(v || ""); return k ? k[1] * ({ pt: 4 / 3, "in": 96, cm: 37.795, mm: 3.7795 }[k[2]] || 1) : 0; }
    var w = u(c.width), h = u(c.height), im = hijo(s, "v:imagedata"), tp = hijo(s, "v:textpath"), src = im && W.medios[z.R[at(im, "r:id")]], tx = hijo(s, "v:textbox", "w:txbxContent"); if (!w || !h || !(src || tp || tx)) return; var e = el("div", "width:" + w + "px;height:" + h + "px"), op = hijo(s, "v:fill");
    if (src) { var i = el("img", "width:100%;height:100%", e); i.src = src; if (at(im, "gain") || at(im, "blacklevel")) e.style.opacity = .3; }
    else if (tp) { var k = (at(tp, "string") || ""), f = (/font-family:"?([^;"]+)/.exec(at(tp, "style") || "") || [])[1] || "Calibri", col = at(s, "fillcolor") || "silver"; e.innerHTML = '<svg width="100%" height="100%" viewBox="0 0 1000 ' + 1000 * h / w + '" preserveAspectRatio="none"><text x="0" textLength="1000" lengthAdjust="spacingAndGlyphs"></text></svg>'; var t = e.querySelector("text"); t.textContent = k; t.setAttribute("y", 820 * h / w); t.setAttribute("font-size", 1000 * h / w); t.setAttribute("font-family", f + ",sans-serif"); t.setAttribute("fill", col.split(" ")[0]); var o = at(op, "opacity"); e.style.opacity = o ? (/f$/.test(o) ? parseFloat(o) / 65536 : parseFloat(o)) : 1; }
    else bloques(tx, e, z);
    if (c.rotation) e.style.transform = "rotate(" + num(c.rotation) + "deg)";
    if (c.position !== "absolute") { e.style.display = "inline-block"; st.e.appendChild(e); return; }
    var H = { text: "column", "char": "column", "left-margin-area": "leftMargin" }, a = c["mso-position-horizontal"], b = c["mso-position-vertical"], dh = c["mso-position-horizontal-relative"] || "column", dv = c["mso-position-vertical-relative"] || "text";
    colocar(e, w, h, { de: H[dh] || dh, off: u(c["margin-left"]) + u(c.left), al: a === "absolute" ? null : a }, { de: dv === "text" || dv === "line" ? "paragraph" : dv, off: u(c["margin-top"]) + u(c.top), al: b === "absolute" ? null : b }, z, p); }); }

  // Una plantilla por tipo de página. El motor la copia en cada hoja.
  var raiz = document.querySelector("template[data-odr-page-template]"); if (!raiz) return;
  var tipos = ["default"].concat(primera ? ["first"] : [], pares ? ["even"] : []), capas = {}, medidor = el("div", "position:absolute;left:0;top:0;visibility:hidden;width:" + pag.w + "px;height:" + pag.h + "px", document.body), sup = 0, inf = 0, hay = false;
  tipos.forEach(function (t) { var c = capa(t); if (!c.firstChild) return; hay = true; medidor.appendChild(c); (c.winiLuego || []).forEach(function (z) { z.luego.forEach(function (f) { f(); }); if (z.caja.dataset.k === "header") sup = Math.max(sup, pag.eh + z.caja.offsetHeight); else inf = Math.max(inf, pag.ef + z.caja.offsetHeight); }); medidor.removeChild(c); capas[t] = c; });
  medidor.remove();
  var css = "td>x-p:first-child{margin-top:0}x-p[data-wini]:not([style*='text-indent: 0'])::before{content:attr(data-wini);display:inline-block;min-width:var(--wini-a);text-indent:0;white-space:pre;color:var(--wini-c,inherit);padding-right:.01px}"; if (hay) css += ".odr-page-outer{position:relative}.odr-pagination-inner{position:relative;z-index:1}";
  el("style", "", document.head).textContent = css;
  if (!hay) return;
  document.querySelectorAll("template[data-odr-page-template]").forEach(function (t) { var o = t.content.querySelector(".odr-page-outer") || t.content.firstElementChild, inn = o && o.querySelector(".odr-pagination-inner"); if (!o) return;
    if (inn) { if (sup > pag.t) inn.style.marginTop = sup + "px"; if (inf > pag.b) inn.style.marginBottom = inf + "px"; } if (capas["default"]) o.insertBefore(capas["default"].cloneNode(true), o.firstChild); });
  var distinto = primera || pares || Object.keys(capas).some(function (k) { return capas[k].querySelector(".wini-num"); });
  if (distinto) window.addEventListener("load", function () { var col = document.querySelector(".odr-pages"), listo = 0; function numerar() { listo = 0; var P = document.querySelectorAll(".odr-pages>.odr-page-outer");
      P.forEach(function (o, i) { var t = i === 0 && primera ? "first" : pares && i % 2 ? "even" : "default", c = o.querySelector(".wini-capa"); if ((c ? c.dataset.t || "default" : "") !== t) { var n = capas[t] ? capas[t].cloneNode(true) : el("div"); n.classList.add("wini-capa"); n.dataset.t = t; if (c) c.replaceWith(n); else o.insertBefore(n, o.firstChild); c = n; }
        if (c) c.querySelectorAll(".wini-num").forEach(function (s) { var v = String(s.dataset.f === "PAGE" ? i + 1 : P.length); if (s.textContent !== v) s.textContent = v; }); }); }
    numerar(); if (col) new MutationObserver(function () { if (!listo) listo = requestAnimationFrame(numerar); }).observe(col, { childList: true }); });
}

// ==================== Excel ====================
function excel() {
  cargarTema("xl/theme/theme1.xml"); var R = rels("xl/workbook.xml"), hojas = hijos(hijo(parte("xl/workbook.xml"), "sheets"), "sheet"), dxf = hijos(hijo(parte("xl/styles.xml"), "dxfs"), "dxf");
  function cx(c) { var i = 0; c.split("").forEach(function (k) { i = i * 26 + k.charCodeAt(0) - 64; }); return i - 1; }
  function colorX(n) { if (!n) return null; var h = at(n, "rgb"), t = at(n, "theme"); if (h) return "#" + h.slice(-6); if (t == null) return null; h = esquema[["lt1", "dk1", "lt2", "dk2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6"][t]]; if (!h) return null; var k = num(at(n, "tint")); return hex(k ? luz(rgb(h), k < 0 ? 1 + k : 1 - k, k > 0 ? k : 0) : rgb(h)); }
  hojas.forEach(function (hj, i) { var n = R[at(hj, "r:id")], x = parte(n), sh = document.querySelector('.odr-sheet[data-odr-sheet="' + i + '"]'); if (!x || !sh) return;
    var cuerpo = sh.querySelectorAll("tbody tr"), celdas = {}; // solo colores: el contenido lo sigue mandando el motor
    function celda(f, c) { if (!celdas[f]) { var m = {}, k = 0, tr = null; cuerpo.forEach(function (t) { var th = t.firstElementChild; if (th && +th.textContent === f + 1) tr = t; }); if (tr) Array.prototype.forEach.call(tr.children, function (td) { if (td.nodeName === "TD") { m[k] = td; k += td.colSpan || 1; } }); celdas[f] = m; } return celdas[f][c]; }
    function valor(td) { var v = td.dataset.odrValue; return v != null ? +v : td.textContent.trim() === "" ? NaN : +td.textContent; }
    hijos(x, "conditionalFormatting").forEach(function (cf) { var L = []; (at(cf, "sqref") || "").split(" ").forEach(function (r) { var m = /^([A-Z]+)(\d+)(?::([A-Z]+)(\d+))?$/.exec(r); if (!m) return; for (var f = m[2] - 1; f < Math.min(m[4] || m[2], +m[2] + 3000); f++) for (var c = cx(m[1]); c <= cx(m[3] || m[1]); c++) { var td = celda(f, c); if (td) L.push(td); } });
      hijos(cf, "cfRule").sort(function (a, b) { return at(b, "priority") - at(a, "priority"); }).forEach(function (r) { var t = at(r, "type"), d = dxf[at(r, "dxfId")], fo = hijos(r, "formula").map(function (f) { return f.textContent; });
        function poner(td) { var pf = hijo(d, "fill", "patternFill"), a = colorX(hijo(pf, "bgColor")) || colorX(hijo(pf, "fgColor")), fc = colorX(hijo(d, "font", "color")); if (a) td.style.backgroundColor = a; if (fc) td.style.color = fc; if (hijo(d, "font", "b")) td.style.fontWeight = "bold"; }
        if (t === "cellIs" && fo.every(function (f) { return !isNaN(f); })) { var a = +fo[0], b = +fo[1], op = { greaterThan: function (v) { return v > a; }, greaterThanOrEqual: function (v) { return v >= a; }, lessThan: function (v) { return v < a; }, lessThanOrEqual: function (v) { return v <= a; }, equal: function (v) { return v === a; }, notEqual: function (v) { return v !== a; }, between: function (v) { return v >= a && v <= b; }, notBetween: function (v) { return v < a || v > b; } }[at(r, "operator")]; if (op) L.forEach(function (td) { var v = valor(td); if (!isNaN(v) && op(v)) poner(td); }); }
        else if (t === "containsText") { var q = (at(r, "text") || "").toLowerCase(); if (q) L.forEach(function (td) { if (td.textContent.toLowerCase().indexOf(q) >= 0) poner(td); }); }
        else if (t === "colorScale") { var C = hijos(hijo(r, "colorScale"), "color").map(colorX), vs = L.map(valor).filter(function (v) { return !isNaN(v); }); if (vs.length && C.every(Boolean)) { var lo = Math.min.apply(0, vs), hi = Math.max.apply(0, vs); L.forEach(function (td) { var v = valor(td); if (isNaN(v)) return; var p = (v - lo) / ((hi - lo) || 1) * (C.length - 1), k = Math.min(C.length - 2, Math.floor(p)), A = rgb(C[k].slice(1)), B = rgb(C[k + 1].slice(1)); td.style.backgroundColor = hex(A.map(function (z, j) { return z + (B[j] - z) * (p - k); })); }); } } }); });
    var dr = hijo(x, "drawing"), dn = dr && rels(n)[at(dr, "r:id")], D = dn && parte(dn), sitio = sh.querySelector(".odr-sheet-shapes"); if (!D || !sitio) return; var RD = rels(dn), motor = sitio.children.length > 0;
    function dibujar() { sitio.querySelectorAll(".wini-dibujo").forEach(function (e) { e.remove(); }); var th = sh.querySelectorAll(".odr-sheet-head th"), def = (sh.dataset.odrSheetDefaultSize || "64,20").split(",").map(Number), z0 = th[1] ? th[1].offsetLeft : 29, filas = sh.querySelectorAll("tbody tr"), hd = sh.querySelector(".odr-sheet-head").offsetHeight || 20, X = [z0], Y = [0], k;
      for (k = 1; k < th.length; k++) X.push(X[k - 1] + th[k].offsetWidth); for (k = 0; k < filas.length; k++) Y.push(Y[k] + filas[k].offsetHeight);
      function px(c) { return c < X.length ? X[c] : X[X.length - 1] + (c - X.length + 1) * def[0]; } function py(f) { return hd + (f < Y.length ? Y[f] : Y[Y.length - 1] + (f - Y.length + 1) * def[1]); }
      hijos(D).forEach(function (a) { var de = hijo(a, "xdr:from"), al = hijo(a, "xdr:to"), ex = hijo(a, "xdr:ext"), v = function (n, q) { return num((hijo(n, "xdr:" + q) || {}).textContent); }, x0, y0, w, h; if (!de) return; x0 = px(v(de, "col")) + v(de, "colOff") / EMU; y0 = py(v(de, "row")) + v(de, "rowOff") / EMU;
        if (al) { w = px(v(al, "col")) + v(al, "colOff") / EMU - x0; h = py(v(al, "row")) + v(al, "rowOff") / EMU - y0; } else { w = num(at(ex, "cx")) / EMU; h = num(at(ex, "cy")) / EMU; } if (w < 4 || h < 4) return;
        var gr = todos(a, "c:chart")[0], pic = hijo(a, "xdr:pic"), css = "position:absolute;left:" + x0 + "px;top:" + y0 + "px;width:" + w + "px;height:" + h + "px;pointer-events:none;z-index:1", e;
        if (gr) { var s = grafica(RD[at(gr, "r:id")], w, h); if (!s) return; e = el("div", css + ";border:1px solid #d9d9d9;box-sizing:border-box", sitio); e.appendChild(s); } else if (pic && !motor) { e = pintarPic(pic, RD, w, h, sitio, css + ";"); } if (e) { e.classList.add("wini-dibujo"); e.setAttribute("contenteditable", "false"); } }); }
    window.addEventListener("load", function () { dibujar(); setTimeout(dibujar, 600); });
  });
}

// ==================== PowerPoint ====================
function powerpoint() {
  cargarTema("ppt/theme/theme1.xml"); var R = rels("ppt/presentation.xml"), ids = hijos(hijo(parte("ppt/presentation.xml"), "p:sldIdLst"), "p:sldId"), pags = document.querySelectorAll(".odr-page");
  ids.forEach(function (s, i) { var n = R[at(s, "r:id")], x = parte(n), pg = pags[i]; if (!x || !pg) return; var RS = rels(n), E = Array.prototype.slice.call(pg.querySelectorAll("[data-odr-id]")).filter(function (e) { return e.style.position === "absolute"; });
    // Cada objeto se busca por su lugar en la diapositiva, no por su orden: los del diseño también están ahí.
    todos(x, "p:sp").concat(todos(x, "p:graphicFrame")).forEach(function (o) { if (dentro(o, function (q) { return q === "p:grpSp" || q === "mc:Fallback"; })) return; var gf = o.nodeName === "p:graphicFrame", sp = hijo(o, "p:spPr"), xf = gf ? hijo(o, "p:xfrm") : hijo(sp, "a:xfrm"), of = hijo(xf, "a:off"), ex = hijo(xf, "a:ext"); if (!of || !ex) return;
      var l = num(at(of, "x")) / 914400, t = num(at(of, "y")) / 914400, w = num(at(ex, "cx")) / EMU, h = num(at(ex, "cy")) / EMU, e = E.filter(function (q) { return Math.abs(parseFloat(q.style.left) - l) < .01 && Math.abs(parseFloat(q.style.top) - t) < .01 && Math.abs(parseFloat(q.style.width) * 96 - w) < 1.5 && !q.wini; })[0];
      if (gf) { var c = todos(o, "c:chart")[0], tb = todos(o, "a:tbl")[0]; if (c) { var g = grafica(RS[at(c, "r:id")], w, h); if (g) { var d = el("div", "position:absolute;left:" + l * 96 + "px;top:" + t * 96 + "px;width:" + w + "px;height:" + h + "px;pointer-events:none", pg); d.setAttribute("contenteditable", "false"); d.appendChild(g); } } else if (tb && e) { e.wini = 1; tablaP(tb, e); } return; }
      if (!e) return; e.wini = 1; forma(e, sp, w, h); var st = hijo(o, "p:style"), bp = hijo(o, "p:txBody", "a:bodyPr"), co = colorA(hijo(st, "a:fontRef")); e.style.boxSizing = "border-box";
      if (!relleno(sp) && st) { var f = colorA(hijo(st, "a:fillRef")); if (f && num(at(hijo(st, "a:fillRef"), "idx"))) e.style.backgroundColor = f; } var gr = relleno(sp); if (gr && /gradient/.test(gr)) e.style.background = gr; var b = borde(sp, colorA(hijo(st, "a:lnRef"))); if (b && !e.style.border) e.style.border = b;
      [["lIns", "Left", 91440], ["rIns", "Right", 91440], ["tIns", "Top", 45720], ["bIns", "Bottom", 45720]].forEach(function (k) { if (!e.style["padding" + k[1]]) e.style["padding" + k[1]] = num(at(bp, k[0]), k[2]) / EMU + "px"; });
      if (co) todos(o, "a:r").forEach(function (r, j) { if (hijo(r, "a:rPr", "a:solidFill")) return; var q = e.querySelectorAll("x-s x-s")[j]; if (q) { q.style.color = co; q.parentNode.style.color = co; } }); }); });
  function tablaP(tb, e) { var pr = hijo(tb, "a:tblPr"), id = (hijo(pr, "a:tableStyleId") || {}).textContent, ts = hijos(parte("ppt/tableStyles.xml"), "a:tblStyle").filter(function (s) { return at(s, "styleId") === id; })[0], F = e.querySelectorAll("tr"), on = function (k) { return at(pr, k) === "1"; };
    // Los estilos que trae Office de fábrica no se escriben en el archivo: los "Medium Style 2" son los de siempre.
    var ac = { "{5C22544A-7EE6-4342-B048-85BDC9FD1C3A}": "accent1", "{21E4AEA4-8DFA-4A89-87EB-49C32662AFE0}": "accent2", "{F5AB1C69-6EDB-4FF4-983F-18BD219EF322}": "accent3", "{00A15C55-8517-42AA-B614-E9B94910E393}": "accent4", "{7DF18680-E054-41AD-8BC1-D1AEF772440D}": "accent5", "{93296810-A885-4BE3-A3E7-6D5BEEA58F35}": "accent6", "{073A0DAA-6AF3-43AB-8588-CEC1D06C72B9}": "dk1" }[id], base = ac && tema(ac) && rgb(tema(ac));
    hijos(tb, "a:tr").forEach(function (r, i) { var tds = F[i] ? F[i].children : [], j = 0; hijos(r, "a:tc").forEach(function (c) { if (at(c, "hMerge") === "1" || at(c, "vMerge") === "1") return; var td = tds[j++]; if (!td) return; var cab = i === 0 && on("firstRow") || i === F.length - 1 && on("lastRow") || j === 1 && on("firstCol"), propio = relleno(hijo(c, "a:tcPr")), f = null, tx = null, neg = false;
        if (base) { var mz = function (k) { return hex(aclarar(base, k)); }; f = cab ? hex(base) : mz(on("bandRow") && (i - (on("firstRow") ? 1 : 0)) % 2 === 0 ? .4 : .2); tx = cab ? "#ffffff" : null; neg = cab; td.style.border = "1.3px solid #fff"; }
        else if (ts) { var L = ["a:wholeTbl"]; if (on("bandRow")) L.push((i - (on("firstRow") ? 1 : 0)) % 2 === 0 ? "a:band1H" : "a:band2H"); if (j === 1 && on("firstCol")) L.push("a:firstCol"); if (i === F.length - 1 && on("lastRow")) L.push("a:lastRow"); if (i === 0 && on("firstRow")) L.push("a:firstRow"); L.forEach(function (k) { var q = hijo(ts, k), a = relleno(hijo(q, "a:tcStyle", "a:fill")), t2 = hijo(q, "a:tcTxStyle"), cc = colorA(t2); if (a && a !== "none") f = a; if (cc) tx = cc; if (at(t2, "b") === "on") neg = true; if (!td.style.border && hijo(q, "a:tcStyle", "a:tcBdr", "a:insideH")) td.style.border = "1px solid " + (colorA(hijo(q, "a:tcStyle", "a:tcBdr", "a:insideH", "a:ln", "a:solidFill")) || "#fff"); }); }
        if (propio && propio !== "none") f = propio; if (f && !td.style.backgroundColor) td.style.background = f; if (!td.style.padding) td.style.padding = "4.8px 9.6px"; var R2 = todos(c, "a:r"); td.querySelectorAll("x-s x-s").forEach(function (q, k) { var d = hijo(R2[k], "a:rPr"); [q, q.parentNode].forEach(function (y) { if (tx && !hijo(d, "a:solidFill")) y.style.color = tx; if (neg && !at(d, "b")) y.style.fontWeight = "bold"; }); }); }); }); }
}

// Si algo falla, el documento se ve como lo deja el motor: nunca se queda sin abrir.
try { if (W.partes["word/document.xml"]) word(); else if (W.partes["xl/workbook.xml"]) excel(); else if (W.partes["ppt/presentation.xml"]) powerpoint(); } catch (e) { console.log("fidelidad: " + (e && e.stack || e)); }
delete window.WINI;
})();
