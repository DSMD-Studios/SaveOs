// Demostración educativa: reúne datos que el navegador entrega a cualquier página y los muestra.
// No usa cookies, ni canvas/fuentes (huellas), ni la IP; no hay formularios.
(function () {
  "use strict";

  var cfg = window.DEMO_CONFIG || {};
  var code = /^[a-z0-9-]{2,40}$/.test(cfg.goatcounter || "") ? cfg.goatcounter : "";

  function browserName(ua) {
    if (/SamsungBrowser\/([\d.]+)/.test(ua)) return "Samsung Internet " + RegExp.$1.split(".")[0];
    if (/Edg\/([\d.]+)/.test(ua)) return "Edge " + RegExp.$1.split(".")[0];
    if (/OPR\/([\d.]+)/.test(ua)) return "Opera " + RegExp.$1.split(".")[0];
    if (/(?:Chrome|CriOS)\/([\d.]+)/.test(ua)) return "Chrome " + RegExp.$1.split(".")[0];
    if (/(?:Firefox|FxiOS)\/([\d.]+)/.test(ua)) return "Firefox " + RegExp.$1.split(".")[0];
    if (/Version\/([\d.]+).*Safari/.test(ua)) return "Safari " + RegExp.$1.split(".")[0];
    return "Navegador desconocido";
  }

  function osFromUa(ua) {
    var m;
    if ((m = /Android ([\d.]+)/.exec(ua))) return "Android " + m[1];
    if ((m = /(?:iPhone|CPU) OS ([\d_]+)/.exec(ua))) return "iOS " + m[1].replace(/_/g, ".");
    if (/Windows NT/.test(ua)) return "Windows";
    if (/Mac OS X/.test(ua)) return "macOS";
    if (/Linux/.test(ua)) return "Linux";
    return "Sistema desconocido";
  }

  function clean(s) { return String(s || "").replace(/[^\w .\-+/()]/g, "").slice(0, 60); }

  function collect() {
    var ua = navigator.userAgent || "";
    var info = {
      model: /iPhone/.test(ua) ? "iPhone" : /iPad/.test(ua) ? "iPad" : "No informado",
      os: osFromUa(ua),
      browser: browserName(ua),
      lang: navigator.language || "",
      tz: "",
      screen: (screen.width || 0) + "x" + (screen.height || 0),
      conn: "",
      time: new Date().toLocaleTimeString("es-BO", { hour12: false }),
      ref: document.referrer ? "sí" : "directo (sin origen)",
    };
    try { info.tz = Intl.DateTimeFormat().resolvedOptions().timeZone || ""; } catch (e) {}
    var c = navigator.connection;
    if (c && c.effectiveType) info.conn = c.effectiveType;

    var uad = navigator.userAgentData;
    if (!uad || !uad.getHighEntropyValues) return Promise.resolve(info);
    return uad.getHighEntropyValues(["model", "platform", "platformVersion"]).then(function (h) {
      if (h.model) info.model = h.model;
      // En Windows platformVersion no es la versión comercial (10/11), así que solo se usa en Android.
      if (h.platform === "Android" && h.platformVersion) info.os = "Android " + h.platformVersion;
    }).catch(function () {}).then(function () { return info; });
  }

  function show(info) {
    var rows = [
      ["Modelo", info.model],
      ["Sistema", info.os],
      ["Navegador", info.browser],
      ["Idioma", info.lang],
      ["Zona horaria", info.tz || "—"],
      ["Pantalla", info.screen],
      ["Conexión", info.conn || "—"],
      ["Hora de la visita", info.time],
      ["Venías de otra página", info.ref],
    ];
    var dl = document.getElementById("datos");
    rows.forEach(function (r) {
      var dt = document.createElement("dt"); dt.textContent = r[0];
      var dd = document.createElement("dd"); dd.textContent = r[1];
      dl.appendChild(dt); dl.appendChild(dd);
    });
    document.getElementById("espera").hidden = true;
    document.querySelector("h1").textContent = "Gracias por escanear";
    document.getElementById("reveal").hidden = false;
  }

  function loadCounter(cb) {
    var s = document.createElement("script");
    s.async = true;
    s.src = "https://gc.zgo.at/count.js";
    s.setAttribute("data-goatcounter", "https://" + code + ".goatcounter.com/count");
    s.setAttribute("data-goatcounter-settings", JSON.stringify({ no_onload: true }));
    s.onload = function () { cb(true); };
    s.onerror = function () { cb(false); };
    document.head.appendChild(s);
  }

  function send(info, done) {
    var path = [info.time, info.model, info.os, info.browser].map(clean).join(" · ");
    var title = ["idioma " + clean(info.lang), clean(info.tz), "pantalla " + info.screen, info.conn ? "red " + clean(info.conn) : ""]
      .filter(Boolean).join(" · ");
    loadCounter(function (ok) {
      if (!ok || !window.goatcounter || !window.goatcounter.count) { done(false); return; }
      window.goatcounter.count({ event: true, path: path, title: title });
      done(true);
    });
  }

  collect().then(function (info) {
    // Se registra al instante; el aviso aparece unos segundos después, como en un ataque real.
    var sent = null;
    var estado = document.getElementById("estado");
    if (code) send(info, function (ok) { sent = ok; });
    setTimeout(function () {
      show(info);
      if (!code) estado.textContent = "Modo local: estos datos no se enviaron a ningún lado.";
      else if (sent === false) estado.textContent = "No se pudo enviar el registro (¿sin conexión o bloqueado?).";
      else estado.textContent = "Estos datos ya quedaron anotados en un contador público y anónimo, que quien montó la demo ve en vivo.";
    }, 3000);
  });
})();
