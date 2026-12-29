(function () {
  if (window.__FX_DEVTOOLS_INSTALLED__) return;
  window.__FX_DEVTOOLS_INSTALLED__ = true;

  const bridge = window.FXDevToolsBridge;
  const MAX_BODY = 128 * 1024;
  const SENSITIVE = /^(authorization|proxy-authorization|cookie|set-cookie|x-api-key|api[_-]?key|access[_-]?token|refresh[_-]?token|token|password|passwd|secret|client[_-]?secret|session|csrf|ssn|proof|bsig|signature|nonce|device[_-]?id|did)$/i;

  const safeUrl = (value) => {
    try {
      const u = new URL(value, location.href);
      const params = [];
      u.searchParams.forEach((v, k) => {
        params.push(encodeURIComponent(k) + "=" + encodeURIComponent(SENSITIVE.test(k) ? "[REDACTED]" : v.slice(0, 500)));
      });
      return u.origin + u.pathname + (params.length ? "?" + params.join("&") : "");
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
  const safeRequestBody = async (input, init) => {
    try {
      let body = init && Object.prototype.hasOwnProperty.call(init, "body") ? init.body : null;
      let contentType = "";
      try {
        const headers = init && init.headers ? new Headers(init.headers) : (input instanceof Request ? input.headers : null);
        contentType = headers ? (headers.get("content-type") || "").toLowerCase() : "";
      } catch (_) {}
      if (body == null && input instanceof Request) {
        const clone = input.clone();
        contentType = (clone.headers.get("content-type") || contentType).toLowerCase();
        body = await clone.text();
      }
      if (body == null) return { captured: true, data: null, format: "empty" };
      if (typeof FormData !== "undefined" && body instanceof FormData) {
        const data = {};
        for (const [key, value] of body.entries()) {
          const safe = SENSITIVE.test(key) ? "[REDACTED]" :
            (typeof value === "string" ? value.slice(0, 20000) : { fileName: value.name || "blob", mimeType: value.type || "", size: value.size || 0 });
          if (Object.prototype.hasOwnProperty.call(data, key)) {
            if (!Array.isArray(data[key])) data[key] = [data[key]];
            data[key].push(safe);
          } else data[key] = safe;
        }
        return { captured: true, data, format: "form-data" };
      }
      if (typeof URLSearchParams !== "undefined" && body instanceof URLSearchParams) {
        const data = {};
        body.forEach((value, key) => { data[key] = SENSITIVE.test(key) ? "[REDACTED]" : value.slice(0, 20000); });
        return { captured: true, data, format: "url-encoded" };
      }
      if (typeof Blob !== "undefined" && body instanceof Blob) {
        if (body.size > MAX_BODY) return { captured: false, reason: "request exceeds 128 KB limit" };
        if (contentType.includes("json") || contentType.startsWith("text/") || contentType.includes("x-www-form-urlencoded")) {
          body = await body.text();
        } else return { captured: false, reason: "binary request body omitted", size: body.size, mimeType: body.type };
      }
      if (body instanceof ArrayBuffer || ArrayBuffer.isView(body)) {
        return { captured: false, reason: "binary request body omitted" };
      }
      if (typeof body !== "string") return { captured: false, reason: "unsupported request body type" };
      if (body.length > MAX_BODY) return { captured: false, reason: "request exceeds 128 KB limit" };
      if (contentType.includes("json")) {
        try { return { captured: true, data: cleanValue(JSON.parse(body)), format: "json" }; }
        catch (_) { return { captured: true, data: body.slice(0, 20000), format: "text" }; }
      }
      if (contentType.includes("x-www-form-urlencoded")) {
        const data = {};
        new URLSearchParams(body).forEach((value, key) => { data[key] = SENSITIVE.test(key) ? "[REDACTED]" : value.slice(0, 20000); });
        return { captured: true, data, format: "url-encoded" };
      }
      return { captured: true, data: body.slice(0, 20000), format: "text" };
    } catch (_) { return { captured: false, reason: "request body unreadable" }; }
  };
  const redactText = (value) => String(value)
    .replace(/((?:access[_-]?token|refresh[_-]?token|api[_-]?key|client[_-]?secret|password|passwd|authorization|cookie|session|csrf|secret|proof|bsig)\s*["']?\s*[:=]\s*["']?)[^"'\s&,}]+/gi, "$1[REDACTED]")
    .slice(0, 20000);
  const safeBody = async (response) => {
    const type = (response.headers.get("content-type") || "").toLowerCase();
    const textual = type.includes("json") || type.startsWith("text/") ||
      type.includes("xml") || type.includes("javascript") || type.includes("graphql") || type.includes("svg");
    if (!textual) return { captured: false, reason: "binary or non-text response omitted", mimeType: type };
    try {
      const text = await response.clone().text();
      if (text.length > MAX_BODY) return { captured: false, reason: "response exceeds 128 KB limit" };
      if (type.includes("json")) {
        try { return { captured: true, format: "json", data: cleanValue(JSON.parse(text)) }; }
        catch (_) { return { captured: true, format: "text", data: redactText(text) }; }
      }
      return { captured: true, format: "text", data: redactText(text) };
    } catch (_) { return { captured: false, reason: "response body unreadable" }; }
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
      const requestBody = await safeRequestBody(input, init);
      try {
        const response = await originalFetch.apply(this, args);
        const entry = {
          ...baseEntry(method, url, "fetch", started),
          status: response.status,
          statusText: response.statusText,
          ok: response.ok,
          requestHeaders,
          requestBody,
          responseHeaders: cleanHeaders(response.headers),
          contentType: response.headers.get("content-type") || "",
          responseBody: await safeBody(response)
        };
        emitNetwork(entry);
        return response;
      } catch (error) {
        emitNetwork({ ...baseEntry(method, url, "fetch", started), status: 0, error: String(error && error.message || error).slice(0, 500), requestHeaders, requestBody });
        throw error;
      }
    };
  }

  // Beacon requests are observable, but the Beacon API does not expose a response.
  if (navigator.sendBeacon) {
    const originalBeacon = navigator.sendBeacon.bind(navigator);
    navigator.sendBeacon = function (url, data) {
      let requestBody = { captured: false, reason: "unsupported beacon body" };
      try {
        if (data == null) requestBody = { captured: true, data: null, format: "empty" };
        else if (typeof data === "string" && data.length <= MAX_BODY) {
          try { requestBody = { captured: true, data: cleanValue(JSON.parse(data)), format: "json" }; }
          catch (_) { requestBody = { captured: true, data: redactText(data), format: "text" }; }
        } else if (typeof URLSearchParams !== "undefined" && data instanceof URLSearchParams) {
          const values = {};
          data.forEach((v, k) => { values[k] = SENSITIVE.test(k) ? "[REDACTED]" : v.slice(0, 20000); });
          requestBody = { captured: true, data: values, format: "url-encoded" };
        } else if (typeof Blob !== "undefined" && data instanceof Blob) {
          requestBody = { captured: false, reason: "beacon blob body omitted", size: data.size, mimeType: data.type };
        } else if (typeof FormData !== "undefined" && data instanceof FormData) {
          const values = {};
          for (const [k, v] of data.entries()) values[k] = SENSITIVE.test(k) ? "[REDACTED]" :
            (typeof v === "string" ? v.slice(0, 20000) : { fileName: v.name || "blob", size: v.size || 0, mimeType: v.type || "" });
          requestBody = { captured: true, data: values, format: "form-data" };
        }
      } catch (_) {}
      const started = performance.now();
      const accepted = originalBeacon(url, data);
      emitNetwork({
        ...baseEntry("POST", url, "beacon", started),
        status: null,
        accepted,
        requestBody,
        responseBody: { captured: false, reason: "sendBeacon does not expose the server response" }
      });
      return accepted;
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
      const rawRequestBody = args[0];
      const requestBody = (() => {
        if (rawRequestBody == null) return { captured: true, data: null, format: "empty" };
        if (typeof FormData !== "undefined" && rawRequestBody instanceof FormData) {
          const data = {};
          for (const [key, value] of rawRequestBody.entries()) {
            const safe = SENSITIVE.test(key) ? "[REDACTED]" :
              (typeof value === "string" ? value.slice(0, 20000) : { fileName: value.name || "blob", mimeType: value.type || "", size: value.size || 0 });
            if (Object.prototype.hasOwnProperty.call(data, key)) {
              if (!Array.isArray(data[key])) data[key] = [data[key]];
              data[key].push(safe);
            } else data[key] = safe;
          }
          return { captured: true, data, format: "form-data" };
        }
        if (typeof URLSearchParams !== "undefined" && rawRequestBody instanceof URLSearchParams) {
          const data = {};
          rawRequestBody.forEach((v, k) => { data[k] = SENSITIVE.test(k) ? "[REDACTED]" : v.slice(0, 20000); });
          return { captured: true, data, format: "url-encoded" };
        }
        if (typeof rawRequestBody === "string" && rawRequestBody.length <= MAX_BODY) {
          try { return { captured: true, data: cleanValue(JSON.parse(rawRequestBody)), format: "json" }; }
          catch (_) { return { captured: true, data: redactText(rawRequestBody), format: "text" }; }
        }
        return { captured: false, reason: "binary or oversized XHR body omitted" };
      })();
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
        const textual = /json|text|xml|javascript|graphql|svg/i.test(contentType);
        if (textual) {
          try {
            const raw = xhr.responseType === "json" ? xhr.response : xhr.responseText;
            const text = typeof raw === "string" ? raw : JSON.stringify(raw);
            if (!text || text.length > MAX_BODY) responseBody = { captured: false, reason: "response exceeds 128 KB limit or empty" };
            else if (/json/i.test(contentType)) {
              try { responseBody = { captured: true, format: "json", data: cleanValue(JSON.parse(text)) }; }
              catch (_) { responseBody = { captured: true, format: "text", data: redactText(text) }; }
            } else responseBody = { captured: true, format: "text", data: redactText(text) };
          } catch (_) { responseBody = { captured: false, reason: "response body unreadable" }; }
        }
        emitNetwork({
          ...baseEntry(xhr.__fxMethod, xhr.__fxUrl, "xhr", started),
          status: xhr.status,
          statusText: xhr.statusText,
          ok: xhr.status >= 200 && xhr.status < 400,
          requestHeaders: xhr.__fxHeaders || {},
          requestBody,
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