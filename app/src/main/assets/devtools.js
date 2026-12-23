(function () {
  if (window.__FX_DEVTOOLS_INSTALLED__) return;
  window.__FX_DEVTOOLS_INSTALLED__ = true;

  const bridge = window.FXDevToolsBridge;
  const send = (type, message) => {
    try {
      if (bridge && typeof bridge.post === 'function') {
        bridge.post(type, String(message).slice(0, 1200));
      }
    } catch (_) {}
  };
  const safeUrl = (value) => {
    try {
      const url = new URL(value, location.href);
      url.search = '';
      url.hash = '';
      return url.origin + url.pathname;
    } catch (_) {
      return String(value || '').split('?')[0].slice(0, 300);
    }
  };
  const printable = (value) => {
    if (typeof value === 'string') return value.slice(0, 400);
    try { return JSON.stringify(value).slice(0, 400); }
    catch (_) { return Object.prototype.toString.call(value); }
  };

  ['log', 'info', 'warn', 'error', 'debug'].forEach((level) => {
    const original = console[level].bind(console);
    console[level] = (...args) => {
      send('console:' + level, args.map(printable).join(' '));
      return original(...args);
    };
  });

  const originalFetch = window.fetch;
  if (originalFetch) {
    window.fetch = async function (...args) {
      const input = args[0];
      const init = args[1] || {};
      const method = (init.method || (input && input.method) || 'GET').toUpperCase();
      const url = safeUrl(typeof input === 'string' ? input : (input && input.url));
      const started = performance.now();
      try {
        const response = await originalFetch.apply(this, args);
        send('network', method + ' ' + url + ' · ' + response.status + ' · ' + Math.round(performance.now() - started) + 'ms');
        return response;
      } catch (error) {
        send('network', method + ' ' + url + ' · FAILED · ' + Math.round(performance.now() - started) + 'ms');
        throw error;
      }
    };
  }

  const XHR = window.XMLHttpRequest;
  if (XHR) {
    const originalOpen = XHR.prototype.open;
    const originalSend = XHR.prototype.send;
    XHR.prototype.open = function (method, url, ...rest) {
      this.__fxMethod = String(method || 'GET').toUpperCase();
      this.__fxUrl = safeUrl(url);
      return originalOpen.call(this, method, url, ...rest);
    };
    XHR.prototype.send = function (...args) {
      const started = performance.now();
      this.addEventListener('loadend', () => {
        send('network', (this.__fxMethod || 'GET') + ' ' + (this.__fxUrl || '') + ' · ' + this.status + ' · ' + Math.round(performance.now() - started) + 'ms');
      }, { once: true });
      return originalSend.apply(this, args);
    };
  }

  window.addEventListener('error', (event) => {
    send('console:error', (event.message || 'Script error') + (event.filename ? ' · ' + safeUrl(event.filename) : ''));
  });
  window.addEventListener('unhandledrejection', (event) => {
    send('console:error', 'Unhandled promise rejection: ' + printable(event.reason));
  });

  const info = {
    title: document.title,
    url: safeUrl(location.href),
    host: location.host,
    scripts: document.scripts.length,
    stylesheets: document.styleSheets.length,
    images: document.images.length,
    links: document.links.length,
    elements: document.getElementsByTagName('*').length
  };
  send('info', JSON.stringify(info));
  send('system', 'FX DevTools instrumentation ready');
})();