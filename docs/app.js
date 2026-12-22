(function () {
  var calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
  var all = function (q, root) { return Array.prototype.slice.call((root || document).querySelectorAll(q)); };

  // 目目 hecho de trama: cada punto crece donde hay tinta y se abre bajo el dedo o el cursor.
  all('canvas[data-eyes]').forEach(function (canvas) {
    var end = canvas.dataset.eyes === 'end', ctx = canvas.getContext('2d');
    var dots = [], w, h, step, started = 0, visible = false, pointer = { x: -999, y: -999, on: 0, to: 0 }, frame = 0;
    var color = getComputedStyle(canvas).getPropertyValue('--ink');

    function build() {
      var r = canvas.getBoundingClientRect(), dpr = Math.min(devicePixelRatio || 1, 2);
      if (!r.width) return;
      w = r.width; h = r.height;
      canvas.width = w * dpr; canvas.height = h * dpr; ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      var narrow = w < 960;
      step = narrow ? 9 : 13;
      // Los textos del arranque: el dibujo termina antes del título y la trama se aparta de ellos.
      var words = end ? [] : all('h1, .side', canvas.parentNode).map(function (e) {
        var q = e.getBoundingClientRect(); return [q.left - r.left, q.top - r.top, q.right - r.left, q.bottom - r.top];
      });
      function clear(x, y) {
        return words.reduce(function (m, q) {
          var dx = Math.max(q[0] - x, x - q[2], 0), dy = Math.max(q[1] - y, y - q[3], 0);
          return Math.min(m, Math.max(0, Math.min(1, (Math.hypot(dx, dy) - 14) / 70)));
        }, 1);
      }
      // Caja de los dos ojos
      var eh = end ? h * .8 : narrow ? words[0][1] - 92 - 30 : Math.min(words[0][1], words[1][1]) - 92 - 36, ew = Math.min(eh * (narrow ? .62 : 1.02), (w - 40) / 2.24), gap = ew * .2;
      var top = end ? h * .1 : 92, left = end ? (w - ew * 2 - gap) / 2 : narrow ? 20 : Math.max(20, (w - 1240) / 2);
      if (!end && !narrow) { ew = Math.min(ew, (Math.min(1240, w - 40) - gap) / 2); }
      var bar = Math.max(step * 2, Math.min(ew, eh) * .15);
      function ink(x, y) {
        for (var i = 0; i < 2; i++) {
          var px = x - left - i * (ew + gap), py = y - top;
          if (px < 0 || py < 0 || px > ew || py > eh) continue;
          if (px < bar || px > ew - bar || py < bar || py > eh - bar) return true;
          if (Math.abs(py - (eh * .35)) < bar / 2 || Math.abs(py - (eh * .65)) < bar / 2) return true;
        }
        return false;
      }
      dots = [];
      for (var row = 0, y = step / 2; y < h; y += step * .87, row++) {
        for (var x = (row % 2 ? step : step / 2); x < w; x += step) {
          var on = ink(x, y), fade = Math.max(0, 1 - Math.hypot((x - w) / w, y / h) * 1.05) * clear(x, y);
          var size = on ? step * .56 : step * .3 * fade;
          if (size > .35) dots.push([x, y, size, on ? 1 : 0, (x / w) * 420 + (y / h) * 380 + Math.random() * 160]);
        }
      }
    }
    function draw(now) {
      frame = 0;
      if (!started) started = now;
      var t = calm ? 9999 : now - started;
      pointer.on += (pointer.to - pointer.on) * .12;
      ctx.clearRect(0, 0, w, h); ctx.fillStyle = color; ctx.beginPath();
      for (var i = 0; i < dots.length; i++) {
        var d = dots[i], p = Math.min(1, Math.max(0, (t - d[4]) / 620));
        if (!p) continue;
        var size = d[2] * (1 - Math.pow(1 - p, 3));
        if (!calm && !d[3]) size *= 1 + .22 * Math.sin(now / 900 + d[0] / 90 + d[1] / 70);
        if (pointer.on > .01) {
          var near = Math.max(0, 1 - Math.hypot(d[0] - pointer.x, d[1] - pointer.y) / 150) * pointer.on;
          size = d[3] ? size * (1 - near * .72) : size + near * step * .34;
        }
        if (size < .3) continue;
        ctx.moveTo(d[0] + size, d[1]); ctx.arc(d[0], d[1], size, 0, 6.283);
      }
      ctx.fill();
      if (visible && !calm) next();
    }
    function next() { if (!frame) frame = requestAnimationFrame(draw); }
    build();
    if (document.fonts) document.fonts.ready.then(function () { build(); next(); });
    new IntersectionObserver(function (e) { visible = e[0].isIntersecting; if (visible) next(); }).observe(canvas);
    var last = innerWidth;
    addEventListener('resize', function () { if (innerWidth !== last || innerWidth > 960) { last = innerWidth; build(); next(); } });
    if (!calm) {
      ['pointermove', 'pointerdown'].forEach(function (n) { canvas.parentNode.addEventListener(n, function (e) { var r = canvas.getBoundingClientRect(); pointer.x = e.clientX - r.left; pointer.y = e.clientY - r.top; pointer.to = 1; }); });
      canvas.parentNode.addEventListener('pointerleave', function () { pointer.to = 0; });
    }
  });

  // La viñeta que está abierta en el teléfono sigue fuera de él, hecha de trama. Se abre bajo el dedo o el cursor.
  // PAGE: qué parte de la página enseña la captura, y qué parte cubre rostro.webp (medidas de la página original).
  var PAGE = { shotX: 481, shotY: 781, shotW: 375, faceY: 976, faceW: 1236, faceH: 1024 };
  var face = new Image();
  face.onload = function () {
    var map = document.createElement('canvas'), mw = map.width = face.naturalWidth, mh = map.height = face.naturalHeight, mc = map.getContext('2d', { willReadFrequently: true });
    mc.drawImage(face, 0, 0);
    var light = mc.getImageData(0, 0, mw, mh).data;
    all('canvas[data-face]').forEach(function (canvas) { halftone(canvas, light, mw, mh); });
  };
  face.src = 'assets/rostro.webp';

  function halftone(canvas, light, mw, mh) {
    var ctx = canvas.getContext('2d'), home = canvas.parentNode;
    var dots = [], w, h, step, started = 0, visible = false, pointer = { x: -999, y: -999, on: 0, to: 0 }, frame = 0;
    var color = '#0a0a0a';

    function build() {
      var r = canvas.getBoundingClientRect(), dpr = Math.min(devicePixelRatio || 1, 2);
      if (!r.width) return;
      w = r.width; h = r.height;
      canvas.width = w * dpr; canvas.height = h * dpr; ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      var scale, left, top, words = [];
      // offset*: el sitio final del teléfono, aunque la escena esté a media entrada.
      var p = home.querySelector('.phone'), q = p.getBoundingClientRect();
      scale = p.offsetWidth / PAGE.shotW; left = q.left - r.left - PAGE.shotX * scale; top = q.top - r.top + (PAGE.faceY - PAGE.shotY) * scale;
      words = all('.say', home).map(function (e) { return [e.offsetLeft, e.offsetTop, e.offsetLeft + e.offsetWidth, e.offsetTop + e.offsetHeight]; });
      // Las marcas de avance también se leen sobre papel limpio.
      var tr = document.querySelector('.track').getBoundingClientRect();
      words.push([tr.left - r.left, tr.top - r.top, tr.right - r.left, tr.bottom - r.top]);
      // En el teléfono el dibujo termina donde empieza el texto.
      var floor = w < 960 && w < h ? words[0][1] : h;
      step = Math.max(4.2, Math.min(6.4, PAGE.faceW * scale / 165));
      function clear(x, y) {
        return words.reduce(function (m, q) {
          var dx = Math.max(q[0] - x, x - q[2], 0), dy = Math.max(q[1] - y, y - q[3], 0);
          return Math.min(m, Math.max(0, Math.min(1, (Math.hypot(dx, dy) - 10) / 46)));
        }, 1);
      }
      dots = [];
      for (var row = 0, y = step / 2; y < floor; y += step * .87, row++) {
        for (var x = (row % 2 ? step : step / 2); x < w; x += step) {
          var u = Math.floor((x - left) / scale / PAGE.faceW * mw), v = Math.floor((y - top) / scale / PAGE.faceH * mh);
          if (u < 0 || v < 0 || u >= mw || v >= mh) continue;
          var l = light[(v * mw + u) * 4] / 255, ink = Math.pow(1 - l, 1.25);
          var size = step * .56 * Math.sqrt(ink) * clear(x, y);
          if (size > .55) dots.push([x, y, size, Math.hypot(x - left - PAGE.faceW * scale / 2, y - top - PAGE.faceH * scale * .4) * 1.1 + Math.random() * 160]);
        }
      }
    }
    function draw(now) {
      frame = 0;
      if (!started) started = now;
      var t = calm ? 9999 : now - started;
      pointer.on += (pointer.to - pointer.on) * .12;
      ctx.clearRect(0, 0, w, h); ctx.fillStyle = color; ctx.beginPath();
      for (var i = 0; i < dots.length; i++) {
        var d = dots[i], p = Math.min(1, Math.max(0, (t - d[3]) / 620));
        if (!p) continue;
        var size = d[2] * (1 - Math.pow(1 - p, 3)), x = d[0], y = d[1];
        if (pointer.on > .01) {
          var dx = x - pointer.x, dy = y - pointer.y, far = Math.hypot(dx, dy) || 1, near = Math.max(0, 1 - far / 130) * pointer.on;
          if (near) { x += dx / far * near * 26; y += dy / far * near * 26; size *= 1 - near * .45; }
        }
        if (size < .3) continue;
        ctx.moveTo(x + size, y); ctx.arc(x, y, size, 0, 6.283);
      }
      ctx.fill();
      // Solo se vuelve a dibujar mientras algo se mueve.
      if (visible && !calm && (t < 2600 || pointer.on > .01 || pointer.to)) next();
    }
    function next() { if (!frame) frame = requestAnimationFrame(draw); }
    build();
    if (document.fonts) document.fonts.ready.then(function () { build(); next(); });
    new IntersectionObserver(function (e) { visible = e[0].isIntersecting; if (visible) next(); }).observe(canvas);
    var last = innerWidth;
    addEventListener('resize', function () { if (innerWidth !== last || innerWidth > 960) { last = innerWidth; build(); next(); } });
    if (!calm) {
      ['pointermove', 'pointerdown'].forEach(function (n) { home.addEventListener(n, function (e) { var r = canvas.getBoundingClientRect(); pointer.x = e.clientX - r.left; pointer.y = e.clientY - r.top; pointer.to = 1; next(); }); });
      ['pointerleave', 'pointercancel', 'pointerup'].forEach(function (n) { home.addEventListener(n, function (e) { if (n !== 'pointerup' || e.pointerType !== 'mouse') pointer.to = 0; }); });
    }
  }

  var look = document.querySelector('.look');

  // Escenas: el teléfono se queda y la historia avanza con el scroll.
  var story = document.querySelector('.story'), scenes = all('.scene'), giants = all('.giant'), marks = all('.track i'), now = -1;
  var bar = document.querySelector('.top'), dark = all('.story, .end, footer, .look');
  function scene() {
    var r = story.getBoundingClientRect(), p = -r.top / (r.height - innerHeight);
    var i = Math.min(scenes.length - 1, Math.max(0, Math.floor(p * scenes.length)));
    // La primera escena es papel, como la portada; al pasar a la segunda cae la noche.
    story.classList.toggle('day', i === 0);
    // Sobre los fondos de la app, la cabecera toma el que esté elegido.
    var on = look.getBoundingClientRect(), over = on.top <= 34 && on.bottom > 34;
    ['--paper', '--ink'].forEach(function (c) { if (over) bar.style.setProperty(c, look.style.getPropertyValue(c)); else bar.style.removeProperty(c); });
    bar.classList.toggle('dark', dark.some(function (s) {
      var q = s.getBoundingClientRect(), night = s === story ? i > 0 : s !== look || look.dataset.dark === 'yes';
      return night && q.top <= 34 && q.bottom > 34;
    }));
    if (i === now) return;
    now = i;
    scenes.forEach(function (s, k) { s.classList.toggle('on', k === i); s.classList.toggle('past', k < i); giants[k].classList.toggle('on', k === i); marks[k].classList.toggle('on', k === i); });
  }
  addEventListener('scroll', scene, { passive: true }); addEventListener('resize', scene); scene();

  // Menú del teléfono: se cierra al elegir, al tocar fuera o con Escape.
  var menu = document.querySelector('.menu');
  addEventListener('click', function (e) { if (menu.open && (!menu.contains(e.target) || e.target.closest('nav a'))) menu.open = false; });
  addEventListener('keydown', function (e) { if (e.key === 'Escape' && menu.open) { menu.open = false; menu.firstElementChild.focus(); } });

  // Temas: los mismos colores que en la app.
  var themes = [['Papel', '#faf9f6', '#0a0a0a', 'papel'], ['Noche', '#000000', '#ffffff', 'noche'], ['Medianoche', '#0a1120', '#eaf0fb', 'medianoche'], ['Bosque', '#0b1510', '#eaf3ec', 'bosque'], ['Sakura', '#fbedef', '#2a1218', 'sakura'], ['Matcha', '#ebf0e2', '#141c10', 'matcha']];
  var box = document.querySelector('.swatches'), fan = document.querySelector('.fan'), chosen = 0;
  // La captura anterior se queda hasta que la nueva termina de cargar.
  function reveal(i) {
    if (i !== chosen) return;
    all('img', fan).forEach(function (m, k) { m.classList.toggle('on', k === i); if (k === i) m.removeAttribute('aria-hidden'); else m.setAttribute('aria-hidden', 'true'); });
  }
  function choose(i) {
    chosen = i;
    look.style.setProperty('--paper', themes[i][1]); look.style.setProperty('--ink', themes[i][2]);
    look.dataset.dark = i > 0 && i < 4 ? 'yes' : 'no'; scene();
    all('button', box).forEach(function (b, k) { b.setAttribute('aria-pressed', k === i); });
    var image = all('img', fan)[i];
    if (image.complete && image.naturalWidth) reveal(i); else image.addEventListener('load', function () { reveal(i); }, { once: true });
  }
  themes.forEach(function (t, i) {
    var b = document.createElement('button'); b.type = 'button';
    b.innerHTML = '<i style="--a:' + t[1] + ';--b:' + t[2] + '"></i>' + t[0];
    b.addEventListener('click', function () { choose(i); }); box.appendChild(b);
    var m = new Image(720, 1600); m.loading = 'lazy'; m.alt = 'MokuMoku con el fondo ' + t[0]; m.src = 'assets/tema-' + t[3] + '.webp'; fan.appendChild(m);
  });
  choose(0);

  var seen = new IntersectionObserver(function (es) { es.forEach(function (e) { if (e.isIntersecting) { e.target.classList.add('in'); seen.unobserve(e.target); } }); }, { rootMargin: '0px 0px -8% 0px' });
  all('.up').forEach(function (e) { seen.observe(e); });

  // Apunta cada botón al APK que sirve en todos los teléfonos. Si GitHub no responde, abre la página de la versión.
  fetch('https://api.github.com/repos/Armando-Trejo/mokumoku/releases/latest').then(function (r) { if (!r.ok) throw r; return r.json(); }).then(function (rel) {
    var apk = (rel.assets || []).filter(function (a) { return /^MokuMoku-[\d.]+\.apk$/.test(a.name); })[0];
    all('.js-version').forEach(function (e) { e.textContent = 'Versión ' + rel.tag_name.replace(/^v/, ''); });
    if (!apk) return;
    all('.js-apk').forEach(function (a) { a.href = apk.browser_download_url; });
    all('.js-size').forEach(function (e) { e.textContent = ' · ' + Math.round(apk.size / 1e6) + ' MB'; });
  }).catch(function () {});
})();
