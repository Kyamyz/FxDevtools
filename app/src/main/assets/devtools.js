(function () {
  if (window.__FX_DEVTOOLS_INSTALLED__) return;
  window.__FX_DEVTOOLS_INSTALLED__ = true;

  const bridge = window.FXDevToolsBridge;
  const MAX_BODY = 128 * 1024;
  const SENSITIVE = /^(authorization|proxy-authorization|cookie|set-cookie|x-api-key|api[_-]?key|access[_-]?token|refresh[_-]?token|token|password|passwd|secret|client[_-]?secret|session|csrf|ssn)$/i;

  const safeUrl = (value) => {
    try {
      const u = new URL(value, location.href);
      // Query strings and fragments are intentionally omitted from exports.
      return u.origin + u.pathname;
    } catch (_) { return String(value || "").split(/[?#]/)[0].slice(0, 500); }
  };
  const cleanHeaders = (headers) => {
    const out = {};
    try {
      if (headers && typeof headers.forEach === "function") {
        headers.forEach((v, k) => { out[k] = SENSITIVE.test(k) ? "[REDACTED]" : String(v).slice(0, 2000); });
      } else if (Array.isArray(headers)) {
        headers.forEach(([k, v]) => { out[k] = SENSITIVE.test(k) ? "[REDACTED]" : String(v).slice(0, 2000); });
      } else if (headers && typeof headers === "object") {
        Object.entries(headers).forEach(([k, v]) => { out[k] = SENSITIVE.test(k) ? "[REDACTED]" : String(v).slice(0, 2000); });
      }
    } catch (_) {}
    return out;
  };
  const cleanValue = (value, depth = 0) => {
    if (depth > 12) return "[MAX_DEPTH]";
    if (Array.isArray(value)) return value.slice(0, 500).map(v => cleanValue(v, depth + 1));
    if (value && typeof value === "object") {
      const out = {};
      Object.entries(value).slice(0, 1000).forEach(([k, v]) => {
        out[k] = SENSITIVE.test(k) ? "[REDACTED]" : cleanValue(v, depth + 1);
      });
      return out;
    }
    if (typeof value === "string") return value.slice(0, 20000);
    return value;
  };
  const safeBody = async (response) => {
    const type = (response.headers.get("content-type") || "").toLowerCase();
    if (!type.includes("json")) return { captured: false, reason: "non-json response" };
    try {
      const text = await response.clone().text();
      if (text.length > MAX_BODY) return { captured: false, reason: "response exceeds 128 KB limit" };
      return { captured: true, data: cleanValue(JSON.parse(text)) };
    } catch (_) { return { captured: false, reason: "invalid or unreadable JSON" }; }
  };
  const emitNetwork = (entry) => {
    try {
      if (bridge && typeof bridge.network === "function") {
        bridge.network(JSON.stringify(entry).slice(0, 180000));
      }
    } catch (_) {}
  };
  const emit = (type, message) => {
    try { if (bridge && typeof bridge.post === "function") bridge.post(type, String(message).slice(0, 1200)); } catch (_) {}
  };
  const baseEntry = (method, url, kind, started) => ({
    method: String(method || "GET").toUpperCase(),
    url: safeUrl(url),
    type: kind,
    startedAt: new Date().toISOString(),
    durationMs: Math.max(0, Math.round(performance.now() - started))
  });

  // Fetch: inspect a clone so the page receives its original untouched response.
  const originalFetch = window.fetch;
  if (typeof originalFetch === "function") {
    window.fetch = async function (...args) {
      const input = args[0], init = args[1] || {};
      const method = init.method || (input && input.method) || "GET";
      const url = typeof input === "string" ? input : (input && input.url);
      const started = performance.now();
      const requestHeaders = cleanHeaders(init.headers || (input && input.headers));
      try {
        const response = await originalFetch.apply(this, args);
        const entry = {
          ...baseEntry(method, url, "fetch", started),
          status: response.status,
          statusText: response.statusText,
          ok: response.ok,
          requestHeaders,
          responseHeaders: cleanHeaders(response.headers),
          contentType: response.headers.get("content-type") || "",
          responseBody: await safeBody(response)
        };
        emitNetwork(entry);
        return response;
      } catch (error) {
        emitNetwork({ ...baseEntry(method, url, "fetch", started), status: 0, error: String(error && error.message || error).slice(0, 500), requestHeaders });
        throw error;
      }
    };
  }

  // XHR: retain page behavior and only capture JSON response bodies.
  const XHR = window.XMLHttpRequest;
  if (XHR && XHR.prototype) {
    const originalOpen = XHR.prototype.open;
    const originalSend = XHR.prototype.send;
    const originalSetHeader = XHR.prototype.setRequestHeader;
    XHR.prototype.open = function (method, url, ...rest) {
      this.__fxMethod = String(method || "GET").toUpperCase();
      this.__fxUrl = url;
      this.__fxHeaders = {};
      return originalOpen.call(this, method, url, ...rest);
    };
    XHR.prototype.setRequestHeader = function (name, value) {
      this.__fxHeaders[name] = SENSITIVE.test(name) ? "[REDACTED]" : String(value).slice(0, 2000);
      return originalSetHeader.call(this, name, value);
    };
    XHR.prototype.send = function (...args) {
      const xhr = this, started = performance.now();
      xhr.addEventListener("loadend", () => {
        let responseHeaders = {};
        try {
          xhr.getAllResponseHeaders().trim().split(/[\r\n]+/).forEach(line => {
            const i = line.indexOf(":");
            if (i > 0) {
              const k = line.slice(0, i).trim(), v = line.slice(i + 1).trim();
              responseHeaders[k] = SENSITIVE.test(k) ? "[REDACTED]" : v.slice(0, 2000);
            }
          });
        } catch (_) {}
        const contentType = xhr.getResponseHeader("content-type") || "";
        let responseBody = { captured: false, reason: "non-json response" };
        if (contentType.toLowerCase().includes("json")) {
          try {
            const raw = xhr.responseType === "json" ? xhr.response : xhr.responseText;
            const text = typeof raw === "string" ? raw : JSON.stringify(raw);
            responseBody = text && text.length <= MAX_BODY
              ? { captured: true, data: cleanValue(JSON.parse(text)) }
              : { captured: false, reason: "response exceeds 128 KB limit or empty" };
          } catch (_) { responseBody = { captured: false, reason: "invalid or unreadable JSON" }; }
        }
        emitNetwork({
          ...baseEntry(xhr.__fxMethod, xhr.__fxUrl, "xhr", started),
          status: xhr.status,
          statusText: xhr.statusText,
          ok: xhr.status >= 200 && xhr.status < 400,
          requestHeaders: xhr.__fxHeaders || {},
          responseHeaders,
          contentType,
          responseBody
        });
      }, { once: true });
      return originalSend.apply(this, args);
    };
  }

  // Other resource types are metadata-only because Web APIs do not expose their bodies.
  try {
    const observer = new PerformanceObserver(list => {
      list.getEntries().forEach(entry => {
        if (entry.entryType !== "resource") return;
        if (entry.initiatorType === "fetch" || entry.initiatorType === "xmlhttprequest") return;
        emitNetwork({
          method: "GET",
          url: safeUrl(entry.name),
          type: entry.initiatorType || "resource",
          status: null,
          durationMs: Math.round(entry.duration),
          transferSize: entry.transferSize || null,
          responseBody: { captured: false, reason: "browser resource body is not exposed" }
        });
      });
    });
    observer.observe({ type: "resource", buffered: true });
  } catch (_) {}

  window.addEventListener("error", event => {
    if (event.target && event.target !== window) {
      emit("console:error", "Resource failed: " + safeUrl(event.target.src || event.target.href || location.href));
      return;
    }
    emit("console:error", (event.message || "Script error") + (event.filename ? " · " + safeUrl(event.filename) : ""));
  });
  window.addEventListener("unhandledrejection", event => {
    emit("console:error", "Unhandled promise rejection: " + String(event.reason).slice(0, 400));
  });

  const collectInfo = () => ({
    title: document.title, url: safeUrl(location.href), host: location.host,
    readyState: document.readyState, viewport: innerWidth + " × " + innerHeight,
    screen: screen.width + " × " + screen.height, language: document.documentElement.lang || "not set",
    charset: document.characterSet, scripts: document.scripts.length,
    stylesheets: document.styleSheets.length, images: document.images.length,
    links: document.links.length, elements: document.getElementsByTagName("*").length
  });
  emit("info", JSON.stringify(collectInfo()));
  emit("system", "FX DevTools instrumentation ready");
  let lastUrl = location.href;
  setInterval(() => {
    if (location.href !== lastUrl) {
      lastUrl = location.href;
      emit("info", JSON.stringify(collectInfo()));
      emit("system", "Page navigation detected");
    }
  }, 1200);
})();