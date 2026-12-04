/* =====================================================================
   SAMP · Panel de Administración: barra de progreso real de ingesta
   ===================================================================== */
(() => {
  const form = document.getElementById('admin-ingest-form');
  const btn = document.getElementById('btn-run-ingest');
  const card = document.getElementById('ingest-progress-card');
  if (!form || !btn || !card) return;

  const fill = document.getElementById('ing-fill');
  const barRole = document.getElementById('ing-bar-role');
  const pctEl = document.getElementById('ing-pct');
  const msgEl = document.getElementById('ing-msg');
  const elapsedEl = document.getElementById('ing-elapsed');
  const titleEl = document.getElementById('ing-title');
  const chipEl = document.getElementById('ing-status-chip');
  const dotEl = document.getElementById('ing-dot');
  const storesEl = document.getElementById('ing-stores');
  const execEmpty = document.getElementById('recent-executions-empty');
  const execWrap = document.getElementById('recent-executions-wrap');
  const execBody = document.getElementById('recent-executions-body');

  let pollTimer = null;
  let wasRunning = false;

  function csrfHeaders() {
    const token = document.querySelector('meta[name="_csrf"]')?.content;
    const header = document.querySelector('meta[name="_csrf_header"]')?.content;
    const h = {};
    if (token && header) h[header] = token;
    return h;
  }

  function escapeHtml(value) {
    return String(value ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function statusBadgeClass(status) {
    if (status === 'SUCCESS' || status === 'COMPLETED') return 'real';
    if (status === 'PARTIAL' || status === 'RUNNING') return 'blue';
    if (status === 'FAILED') return 'bad';
    return 'line';
  }

  function statusHumanLabel(status) {
    switch (status) {
      case 'SUCCESS': return 'Exitosa';
      case 'COMPLETED': return 'Completada';
      case 'PARTIAL': return 'Parcial';
      case 'RUNNING': return 'En curso';
      case 'FAILED': return 'Con error';
      default: return status || 'En espera';
    }
  }

  // Cerrar el menú lateral móvil al elegir una sección
  document.querySelectorAll('#admin-sb [data-nav]').forEach(link => {
    link.addEventListener('click', () => {
      if (window.SAMP?.closeLayer) window.SAMP.closeLayer(false);
    });
  });

  function renderProgress(p) {
    if (!p || p.status === 'IDLE') return;
    card.hidden = false;
    const pct = Math.max(0, Math.min(100, Number(p.percent || 0)));
    fill.style.width = pct + '%';
    fill.classList.toggle('active', Boolean(p.running));
    barRole.setAttribute('aria-valuenow', String(pct));
    pctEl.textContent = pct + '%';
    msgEl.textContent = p.currentMessage || '';
    elapsedEl.textContent = ((Number(p.elapsedMs || 0)) / 1000).toFixed(1) + ' s';

    titleEl.textContent = p.running
      ? 'Actualización de precios en progreso'
      : (p.status === 'COMPLETED' ? 'Actualización completada' : 'Actualización finalizada con avisos');
    chipEl.textContent = statusHumanLabel(p.status);
    chipEl.className = 'chip ' + statusBadgeClass(p.status);
    dotEl.className = p.running ? 'sdot ok pulse' : 'sdot ok';

    btn.disabled = Boolean(p.running);
    const labelSpan = btn.querySelector('span');
    if (labelSpan) {
      labelSpan.textContent = p.running ? `Actualizando (${pct}%)...` : 'Actualizar precios ahora';
    }

    if (Array.isArray(p.stores) && p.stores.length) {
      storesEl.innerHTML = p.stores.map(st => `
        <div class="ing-store">
          <div class="top">
            <b>${escapeHtml(st.storeName)}</b>
            <span class="chip ${statusBadgeClass(st.status)}" style="height:22px;font-size:11px">${escapeHtml(statusHumanLabel(st.status))}</span>
          </div>
          <small>${escapeHtml(st.connectorType)} · ${Number(st.itemsFetched || 0)} ofertas</small>
          <small>${escapeHtml(st.note)}</small>
        </div>
      `).join('');
    }
  }

  function renderExecutions(list) {
    if (!Array.isArray(list) || !list.length || !execBody) return;
    if (execEmpty) execEmpty.hidden = true;
    if (execWrap) execWrap.hidden = false;
    execBody.innerHTML = list.map(ex => {
      const cls = ex.status === 'SUCCESS' ? 'real' : (ex.status === 'PARTIAL' ? 'warn' : 'bad');
      return `
        <tr>
          <td><b>${escapeHtml(ex.storeName)}</b></td>
          <td class="mono" style="font-size:12px">${escapeHtml(ex.connectorType)}</td>
          <td><span class="chip ${cls}">${escapeHtml(statusHumanLabel(ex.status))}</span></td>
          <td class="mono" style="font-size:12px">${escapeHtml(ex.trigger)} / ${escapeHtml(ex.runner)}</td>
          <td class="num">${Number(ex.itemsFetched || 0)}</td>
          <td class="num">${escapeHtml(ex.completenessPct)}%</td>
          <td style="font-size:13px">${escapeHtml(ex.note)}</td>
        </tr>`;
    }).join('');
  }

  async function pollOnce() {
    try {
      const res = await fetch('/api/admin/ingesta/progreso', { headers: { Accept: 'application/json' } });
      if (!res.ok) return;
      const data = await res.json();
      const progress = data.progress;
      renderProgress(progress);
      if (data.recentExecutions) renderExecutions(data.recentExecutions);

      if (progress && progress.running) {
        wasRunning = true;
        pollTimer = setTimeout(pollOnce, 350);
      } else if (wasRunning) {
        wasRunning = false;
        window.toast && window.toast(progress?.currentMessage || 'Ingesta completada.', { icon: 'check' });
      }
    } catch {
      pollTimer = null;
    }
  }

  form.addEventListener('submit', async e => {
    e.preventDefault();
    if (pollTimer) clearTimeout(pollTimer);
    btn.disabled = true;
    card.hidden = false;
    fill.style.width = '5%';
    fill.classList.add('active');
    pctEl.textContent = '5%';
    msgEl.textContent = 'Iniciando ingesta en paralelo...';

    try {
      const res = await fetch('/api/admin/ingesta/iniciar', {
        method: 'POST',
        headers: { Accept: 'application/json', ...csrfHeaders() }
      });
      if (!res.ok) throw new Error('HTTP ' + res.status);
      const progress = await res.json();
      wasRunning = true;
      renderProgress(progress);
      pollTimer = setTimeout(pollOnce, 300);
    } catch {
      btn.disabled = false;
      window.toast && window.toast('No se pudo iniciar la ingesta asíncrona.', { icon: 'alert' });
    }
  });

  // Si ya hay una ingesta corriendo al cargar la página, reconectar la barra de progreso
  pollOnce();
})();
