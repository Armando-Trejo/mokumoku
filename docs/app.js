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
      canvas.parentNode.addEventListener('pointermove', function (e) { var r = canvas.getBoundingClientRect(); pointer.x = e.clientX - r.left; pointer.y = e.clientY - r.top; pointer.to = 1; });
      canvas.parentNode.addEventListener('pointerleave', function () { pointer.to = 0; });
    }
  });

  var look = document.querySelector('.look');

  // Escenas: el teléfono se queda y la historia avanza con el scroll.
  var story = document.querySelector('.story'), scenes = all('.scene'), giants = all('.giant'), marks = all('.track i'), now = -1;
  var bar = document.querySelector('.top'), dark = all('.story, .end, footer, .look');
  function scene() {
    bar.classList.toggle('dark', dark.some(function (s) {
      var q = s.getBoundingClientRect(), night = s !== look || look.dataset.dark === 'yes';
      return night && q.top <= 34 && q.bottom > 34;
    }));
    var r = story.getBoundingClientRect(), p = -r.top / (r.height - innerHeight);
    var i = Math.min(scenes.length - 1, Math.max(0, Math.floor(p * scenes.length)));
    if (i === now) return;
    now = i;
    scenes.forEach(function (s, k) { s.classList.toggle('on', k === i); s.classList.toggle('past', k < i); giants[k].classList.toggle('on', k === i); marks[k].classList.toggle('on', k === i); });
  }
  addEventListener('scroll', scene, { passive: true }); addEventListener('resize', scene); scene();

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
    document.getElementById('version').textContent = 'Versión ' + rel.tag_name.replace(/^v/, '');
    if (!apk) return;
    all('.js-apk').forEach(function (a) { a.href = apk.browser_download_url; });
    document.getElementById('size').textContent = 'Pesa ' + Math.round(apk.size / 1e6) + ' MB.';
  }).catch(function () {});
})();
