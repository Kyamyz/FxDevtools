(function () {
  if (window.__FX_DEVTOOLS_INSTALLED__) return;
  window.__FX_DEVTOOLS_INSTALLED__ = true;

  const bridge = window.FXDevToolsBridge;
  const send = (type, message) => {
    try {
      if (bridge && typeof bridge.post === "function") {
        bridge.post(String(type).slice(0, 32), String(message).slice(0, 1200));
      }
    } catch (_) {}
  };
  const safeUrl = (value) => {
    try {
      const url = new URL(value, location.href);
      return url.origin + url.pathname;
    } catch (_) {
      return String(value || "").split(/[?#]/)[0].slice(0, 300);
    }
  };
  const printable = (value) => {
    if (typeof value === "string") return value.slice(0, 400);
    if (value instanceof Error) return value.name + ": " + value.message;
    try { return JSON.stringify(value).slice(0, 400); }
    catch (_) { return Object.prototype.toString.call(value); }
  };

  // Console messages are collected by Android WebChromeClient. Do not wrap
  // console methods here, otherwise each message appears twice.
  const originalFetch = window.fetch;
  if (typeof originalFetch === "function") {
    window.fetch = async function (...args) {
      const input = args[0];
      const init = args[1] || {};
      const method = String(init.method || (input && input.method) || "GET").toUpperCase();
      const url = safeUrl(typeof input === "string" ? input : (input && input.url));
      const started = performance.now();
      try {
        const response = await originalFetch.apply(this, args);
        send("network", method + " " + url + " · " + response.status + " · " +
          Math.round(performance.now() - started) + "ms");
        return response;
      } catch (error) {
        send("network", method + " " + url + " · FAILED · " +
          Math.round(performance.now() - started) + "ms · " + printable(error));
        throw error;
      }
    };
  }

  const XHR = window.XMLHttpRequest;
  if (XHR && XHR.prototype) {
    const originalOpen = XHR.prototype.open;
    const originalSend = XHR.prototype.send;
    XHR.prototype.open = function (method, url, ...rest) {
      this.__fxMethod = String(method || "GET").toUpperCase();
      this.__fxUrl = safeUrl(url);
      return originalOpen.call(this, method, url, ...rest);
    };
    XHR.prototype.send = function (...args) {
      const started = performance.now();
      this.addEventListener("loadend", () => {
        send("network", (this.__fxMethod || "GET") + " " + (this.__fxUrl || "") +
          " · " + this.status + " · " + Math.round(performance.now() - started) + "ms");
      }, { once: true });
      return originalSend.apply(this, args);
    };
  }

  // Capture resource loads that do not use fetch/XHR (scripts, styles, images).
  try {
    const observer = new PerformanceObserver((list) => {
      list.getEntries().forEach((entry) => {
        if (entry.entryType !== "resource") return;
        send("network", "RESOURCE " + safeUrl(entry.name) + " · " +
          Math.round(entry.duration) + "ms");
      });
    });
    observer.observe({ type: "resource", buffered: true });
  } catch (_) {}

  window.addEventListener("error", (event) => {
    if (event.target && event.target !== window) {
      const target = event.target;
      send("console:error", "Resource failed: " +
        safeUrl(target.src || target.href || location.href));
      return;
    }
    send("console:error", (event.message || "Script error") +
      (event.filename ? " · " + safeUrl(event.filename) : ""));
  });
  window.addEventListener("unhandledrejection", (event) => {
    send("console:error", "Unhandled promise rejection: " + printable(event.reason));
  });

  const collectInfo = () => ({
    title: document.title,
    url: safeUrl(location.href),
    host: location.host,
    readyState: document.readyState,
    viewport: innerWidth + " × " + innerHeight,
    screen: screen.width + " × " + screen.height,
    language: document.documentElement.lang || "not set",
    charset: document.characterSet,
    scripts: document.scripts.length,
    stylesheets: document.styleSheets.length,
    images: document.images.length,
    links: document.links.length,
    elements: document.getElementsByTagName("*").length
  });
  send("info", JSON.stringify(collectInfo()));
  send("system", "FX DevTools instrumentation ready");

  // Keep page metadata current for single-page applications.
  let lastUrl = location.href;
  const refreshInfo = () => {
    if (location.href !== lastUrl) {
      lastUrl = location.href;
      send("info", JSON.stringify(collectInfo()));
      send("system", "Page navigation detected");
    }
  };
  setInterval(refreshInfo, 1200);
})();