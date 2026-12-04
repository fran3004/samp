/* =====================================================================
   SAMP · Interactividad de la ficha de producto (gráfica SVG 30 días)
   ===================================================================== */
(() => {
  const fmt = n => Math.round(n).toLocaleString('es-CO');
  document.querySelectorAll('.chart[data-points]').forEach(chart => {
    const points = JSON.parse(chart.dataset.points || '[]');
    if (points.length < 2) return;
    const svg = chart.querySelector('svg');
    const W = +svg.viewBox.baseVal.width;
    const H = +svg.viewBox.baseVal.height;
    const pad = 8;
    const min = Math.min(...points.map(p => p[1])) * 0.97;
    const max = Math.max(...points.map(p => p[1])) * 1.02;
    const X = i => pad + i * (W - pad * 2) / (points.length - 1);
    const Y = v => H - 28 - (v - min) / Math.max(1, max - min) * (H - 48);

    const pathD = points.map((p, i) => (i ? 'L' : 'M') + X(i).toFixed(1) + ' ' + Y(p[1]).toFixed(1)).join(' ');
    const line = svg.querySelector('.line');
    const area = svg.querySelector('.area');
    line.setAttribute('d', pathD);
    area.setAttribute('d', pathD + ` L${X(points.length - 1)} ${H - 28} L${X(0)} ${H - 28} Z`);
    line.style.setProperty('--len', line.getTotalLength());

    const cursor = svg.querySelector('.cursor');
    const knob = svg.querySelector('.knob');
    const tip = chart.querySelector('.ctip');
    const minIndex = points.reduce((best, p, i) => p[1] < points[best][1] ? i : best, 0);
    let currentIndex = minIndex;

    const moveTo = idx => {
      currentIndex = idx;
      const rect = svg.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return;
      const x = X(idx);
      const y = Y(points[idx][1]);
      cursor.setAttribute('x1', x);
      cursor.setAttribute('x2', x);
      knob.setAttribute('cx', x);
      knob.setAttribute('cy', y);
      const rawLeft = x / W * rect.width;
      const clampedLeft = Math.max(78, Math.min(rect.width - 78, rawLeft));
      tip.style.left = clampedLeft + 'px';
      tip.style.top = (y / H * rect.height) + 'px';
      tip.textContent = '';
      const strong = document.createElement('b');
      strong.textContent = `$ ${fmt(points[idx][1])} COP`;
      tip.appendChild(strong);
      tip.appendChild(document.createTextNode(String(points[idx][0])));
    };

    svg.addEventListener('pointermove', e => {
      const rect = svg.getBoundingClientRect();
      if (rect.width <= 0) return;
      const idx = Math.round(((e.clientX - rect.left) / rect.width * W - pad) / ((W - pad * 2) / (points.length - 1)));
      moveTo(Math.max(0, Math.min(points.length - 1, idx)));
    });

    chart.classList.add('show');
    moveTo(minIndex);

    document.addEventListener('samp:tabchange', e => {
      if (e.detail?.pane === 'hi') {
        requestAnimationFrame(() => moveTo(currentIndex));
      }
    });
    if (typeof ResizeObserver !== 'undefined') {
      new ResizeObserver(() => moveTo(currentIndex)).observe(svg);
    }
    window.addEventListener('resize', () => moveTo(currentIndex));
  });
})();
