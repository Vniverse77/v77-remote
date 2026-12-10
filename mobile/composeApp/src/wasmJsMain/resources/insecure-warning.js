// Plain-HTTP warning (security audit M4). The browser app keeps its identity key in localStorage, so over plain
// HTTP outside the tailnet (a LAN or public address bound with --force-web-bind) anyone on the network path can
// tamper with the page and read that key. Over Tailscale the tunnel itself is encrypted and no banner is shown.
(function () {
  var h = location.hostname;
  var loopback = h === 'localhost' || h === '127.0.0.1' || h === '[::1]' || h === '::1';
  var m = /^100\.(\d+)\.\d+\.\d+$/.exec(h);
  var tailnetV4 = !!m && +m[1] >= 64 && +m[1] <= 127;
  var tailnetV6 = h.toLowerCase().indexOf('[fd7a:115c:a1e0:') === 0;
  var tsName = /\.ts\.net$/i.test(h);
  if (location.protocol !== 'http:' || loopback || tailnetV4 || tailnetV6 || tsName) return;
  var lang = (navigator.language || 'en').slice(0, 2).toLowerCase();
  var text = {
    en: 'Insecure connection: this page is plain HTTP outside your tailnet. Anyone on the network can read your device key. Use "tailscale serve" for HTTPS, or open it over Tailscale.',
    tr: 'Guvenli degil: bu sayfa tailnet disinda duz HTTP ile aciliyor. Aginizdaki herkes cihaz anahtarinizi okuyabilir. HTTPS icin "tailscale serve" kullanin ya da Tailscale uzerinden acin.',
    tk: 'Howpsuz dal: bu sahypa tailnetden daşarda ady HTTP bilen açylýar. Tordaky islendik adam enjam açaryňyzy okap biler. HTTPS üçin "tailscale serve" ulanyň ýa-da Tailscale arkaly açyň.'
  }[lang] || null;
  var msg = text || 'Insecure connection: this page is plain HTTP outside your tailnet. Anyone on the network can read your device key. Use "tailscale serve" for HTTPS, or open it over Tailscale.';
  var bar = document.createElement('div');
  bar.setAttribute('role', 'alert');
  bar.textContent = msg;
  bar.style.cssText = 'position:fixed;top:0;left:0;right:0;z-index:2147483647;padding:8px 12px;' +
    'background:#b3261e;color:#fff;font:600 13px/1.35 system-ui,sans-serif;text-align:center';
  document.addEventListener('DOMContentLoaded', function () { document.body.appendChild(bar); });
})();
