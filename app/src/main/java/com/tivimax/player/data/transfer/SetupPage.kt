package com.tivimax.player.data.transfer

/** Telefonun tarayıcısında açılan kurulum sayfası: tek dosya, dış kaynak yok. */
object SetupPage {
    fun html(canExport: Boolean): String = PAGE
        .replace("<!--EXPORT-->", if (canExport) EXPORT else "")
        .replace("MAX_BACKUP", LocalSetupServer.MAX_BACKUP_BYTES.toString())

    fun message(text: String): String =
        "<!doctype html><html lang=\"tr\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>JAW IPTV</title>" +
            "<style>body{margin:0;padding:32px 20px;background:#0b0c0f;color:#f3f3f1;font:17px/1.5 system-ui,sans-serif}</style>" +
            "</head><body><p>$text</p></body></html>"

    private const val EXPORT = """
  <section class="card">
    <h2>Yedeği indir</h2>
    <p class="note">Listelerin, profillerin ve favorilerin tek dosyada telefonuna iner. Dosyada liste bilgilerin bulunur, başkasıyla paylaşma.</p>
    <a class="button quiet" id="download" href="#">Yedeği indir</a>
  </section>"""

    private const val PAGE = """<!doctype html>
<html lang="tr">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="color-scheme" content="dark">
<meta name="theme-color" content="#0b0c0f">
<title>JAW IPTV kurulum</title>
<style>
  *{box-sizing:border-box}
  body{margin:0;background:#0b0c0f;color:#f3f3f1;font:16px/1.5 system-ui,-apple-system,Roboto,sans-serif;-webkit-text-size-adjust:100%}
  main{max-width:520px;margin:0 auto;padding:28px 16px calc(32px + env(safe-area-inset-bottom))}
  h1{font-size:24px;line-height:1.25;margin:0 0 4px}
  h2{font-size:18px;margin:0 0 4px}
  p{margin:0}
  .lead,.note{color:#a9abb2}
  .lead{margin-bottom:20px}
  .note{font-size:14px}
  .tabs{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin-bottom:16px}
  .tabs button{min-height:48px;padding:6px;border:1px solid #2a2c33;border-radius:12px;background:#15171c;color:#a9abb2;font:inherit;font-size:14px;line-height:1.25}
  .tabs button[aria-selected=true]{background:#2b2c30;border-color:#f3f3f1;color:#f3f3f1;font-weight:600}
  .card{background:#15171c;border:1px solid #2a2c33;border-radius:16px;padding:18px 16px;margin-bottom:16px}
  label{display:block;margin-top:16px;font-size:14px;font-weight:600}
  label small{font-weight:400;color:#a9abb2;font-size:14px}
  input,select{display:block;width:100%;min-height:50px;margin-top:6px;padding:12px 14px;border:1px solid #3a3d46;border-radius:12px;background:#0b0c0f;color:#f3f3f1;font:inherit}
  input::placeholder{color:#7f828b}
  input[type=file]{padding:11px 12px;font-size:15px}
  :focus-visible{outline:2px solid #f3f3f1;outline-offset:2px}
  .reveal{display:flex;align-items:center;gap:10px;min-height:48px;margin-top:4px;font-weight:400}
  .reveal input{width:22px;min-height:22px;height:22px;margin:0;accent-color:#f3f3f1}
  .button{display:flex;align-items:center;justify-content:center;width:100%;min-height:52px;margin-top:18px;border:0;border-radius:12px;background:#f3f3f1;color:#0b0c0f;font:inherit;font-weight:700;text-decoration:none}
  .button:disabled{opacity:.5}
  .quiet{background:transparent;border:1px solid #3a3d46;color:#f3f3f1;font-weight:600}
  .result{margin-bottom:16px;padding:14px 16px;border-radius:12px;border:1px solid #3a3d46;background:#1d1f26;overflow-wrap:anywhere}
  .result.good{border-color:#4cc38a;background:#12261d}
  .result.bad{border-color:#e8655a;background:#2b1715}
  [hidden]{display:none!important}
</style>
</head>
<body>
<main>
  <h1>JAW IPTV kurulum</h1>
  <p class="lead">Bilgileri buraya yaz, televizyonuna kendiliğinden geçsin.</p>
  <noscript><p class="result bad">Bu sayfa için tarayıcında JavaScript açık olmalı.</p></noscript>

  <div class="tabs" role="tablist">
    <button type="button" role="tab" id="tab-hesap" aria-controls="hesap" aria-selected="true">Hesap bilgileri</button>
    <button type="button" role="tab" id="tab-liste" aria-controls="liste" aria-selected="false">Liste adresi (M3U)</button>
    <button type="button" role="tab" id="tab-yedek" aria-controls="yedek" aria-selected="false">Yedek</button>
  </div>

  <div id="result" class="result" role="status" aria-live="polite" hidden></div>

  <div id="hesap" role="tabpanel" aria-labelledby="tab-hesap">
  <form class="card" data-route="hesap" autocomplete="off">
    <h2>Hesap bilgileri</h2>
    <p class="note">Sağlayıcından aldığın kullanıcı adı ve şifreyle ekle.</p>
    <label>Liste adı <small>(isteğe bağlı)</small><input name="name" maxlength="60" placeholder="Ana liste"></label>
    <label>Sunucu <small>(isteğe bağlı)</small><input name="server" type="text" inputmode="url" maxlength="2000" autocapitalize="none" autocorrect="off" spellcheck="false" placeholder="Boş bırakırsan JAW sunucusu"></label>
    <label>Bağlantı<select name="connection"><option value="normal">Normal bağlantı</option><option value="secure">Güvenli bağlantı</option></select></label>
    <label>Kullanıcı adı<input name="username" required maxlength="500" autocapitalize="none" autocorrect="off" spellcheck="false"></label>
    <label>Şifre<input name="password" id="password" type="password" required maxlength="500" autocapitalize="none" autocorrect="off" spellcheck="false"></label>
    <label class="reveal"><input type="checkbox" id="reveal">Şifreyi göster</label>
    <button class="button" type="submit">Televizyona gönder</button>
  </form>
  </div>

  <div id="liste" role="tabpanel" aria-labelledby="tab-liste" hidden>
  <form class="card" data-route="liste" autocomplete="off">
    <h2>Liste adresi (M3U)</h2>
    <p class="note">Sağlayıcın sana tek bir adres verdiyse buraya yapıştır.</p>
    <label>Liste adı <small>(isteğe bağlı)</small><input name="name" maxlength="60" placeholder="Ana liste"></label>
    <label>Liste adresi<input name="url" type="text" inputmode="url" required maxlength="4000" autocapitalize="none" autocorrect="off" spellcheck="false"></label>
    <label>Program rehberi adresi <small>(isteğe bağlı)</small><input name="epg" type="text" inputmode="url" maxlength="4000" autocapitalize="none" autocorrect="off" spellcheck="false" placeholder="Boş bırakılabilir"></label>
    <button class="button" type="submit">Televizyona gönder</button>
  </form>
  </div>

  <div id="yedek" role="tabpanel" aria-labelledby="tab-yedek" hidden>
  <form class="card" data-route="yedek">
    <h2>Yedekten yükle</h2>
    <p class="note">Daha önce indirdiğin yedek dosyasını seç.</p>
    <label>Yedek dosyası<input name="file" type="file" required></label>
    <button class="button" type="submit">Televizyona yükle</button>
  </form><!--EXPORT-->
  </div>
</main>
<script>
(function () {
  var base = location.pathname.replace(/\/+$/, '');
  var result = document.getElementById('result');
  var tabs = [].slice.call(document.querySelectorAll('[role=tab]'));
  var buttons = [].slice.call(document.querySelectorAll('button[type=submit]'));
  var busy = false;

  function show(text, kind) {
    result.textContent = text;
    result.className = 'result ' + (kind || '');
    result.hidden = false;
    result.scrollIntoView({ block: 'nearest' });
  }

  tabs.forEach(function (tab) {
    tab.onclick = function () {
      tabs.forEach(function (other) {
        other.setAttribute('aria-selected', String(other === tab));
        document.getElementById(other.getAttribute('aria-controls')).hidden = other !== tab;
      });
      if (!busy) result.hidden = true;
    };
  });

  document.getElementById('reveal').onchange = function () {
    document.getElementById('password').type = this.checked ? 'text' : 'password';
  };

  // Adresin başında yazan http/https ile seçim birbirine uyar
  var account = document.querySelector('form[data-route=hesap]').elements;
  account.server.oninput = function () {
    var scheme = /^\s*(https?):\/\//i.exec(this.value);
    if (scheme) account.connection.value = scheme[1].toLowerCase() === 'https' ? 'secure' : 'normal';
  };
  account.connection.onchange = function () {
    account.server.value = account.server.value.replace(/^\s*https?:\/\//i, this.value === 'secure' ? 'https://' : 'http://');
  };

  var download = document.getElementById('download');
  if (download) download.href = base + '/yedek';

  function send(route, body, type) {
    busy = true;
    buttons.forEach(function (button) { button.disabled = true; });
    show(route === 'yedek' ? 'Yükleniyor…' : 'Bağlanıyor…');
    fetch(base + '/' + route, { method: 'POST', headers: { 'Content-Type': type }, body: body })
      .then(function (response) {
        if (!response.ok) throw new Error();
        return response.json();
      })
      .then(function (reply) { show(reply.message, reply.ok ? 'good' : 'bad'); })
      .catch(function () {
        show('Televizyondan cevap gelmedi. Televizyonda kurulum ekranının açık olduğuna ve telefonunun aynı ağa bağlı olduğuna bak.', 'bad');
      })
      .then(function () {
        busy = false;
        buttons.forEach(function (button) { button.disabled = false; });
      });
  }

  [].slice.call(document.forms).forEach(function (form) {
    form.onsubmit = function (event) {
      event.preventDefault();
      if (busy) return;
      var route = form.getAttribute('data-route');
      if (route === 'yedek') {
        var file = form.elements.file.files[0];
        if (!file) return show('Önce yedek dosyasını seç.', 'bad');
        if (file.size > MAX_BACKUP) return show('Bu dosya çok büyük, JAW IPTV yedeği olamaz.', 'bad');
        return send(route, file, 'application/json');
      }
      var data = {};
      [].slice.call(form.elements).forEach(function (input) {
        if (input.name) data[input.name] = input.value.trim();
      });
      send(route, JSON.stringify(data), 'application/json');
    };
  });
})();
</script>
</body>
</html>
"""
}
