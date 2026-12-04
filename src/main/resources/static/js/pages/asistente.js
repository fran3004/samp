/* =====================================================================
   SAMP · Interactividad segura del asistente y armador general de IA
   ===================================================================== */
(() => {
  const form = document.getElementById('ai-form');
  const input = document.getElementById('ai-input');
  const msgs = document.getElementById('msgs');
  const modeSel = document.getElementById('ai-mode');
  const catInp = document.getElementById('ai-cat');
  const budInp = document.getElementById('ai-budget');
  if (!form || !input || !msgs) return;

  const TOOL_LABELS = {
    buscar_productos: 'Buscó productos',
    obtener_producto: 'Consultó ficha',
    comparar_ofertas: 'Comparó tiendas',
    historial_precios: 'Revisó historial 30 días',
    prediccion_compra: 'Evaluó momento de compra',
    listar_tiendas: 'Consultó tiendas activas',
    buscar_componentes: 'Seleccionó artículos',
    validar_compatibilidad: 'Validó presupuesto y compatibilidad',
    calcular_total: 'Calculó total en COP',
    consultar_ayuda: 'Consultó guía SAMP'
  };

  const history = [];
  let pending = false;
  let lastGroupKeys = [];

  function createSvg(iconId, cls = 'ic') {
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.setAttribute('class', cls);
    svg.setAttribute('aria-hidden', 'true');
    const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
    use.setAttribute('href', `#i-${iconId}`);
    svg.appendChild(use);
    return svg;
  }

  function appendAssistantBubble(data) {
    const aDiv = document.createElement('div');
    aDiv.className = 'm a';

    const av = document.createElement('span');
    av.className = 'av';
    av.appendChild(createSvg('spark'));
    aDiv.appendChild(av);

    const body = document.createElement('div');
    body.className = 'body';

    const tools = Array.isArray(data.toolsInvoked) ? data.toolsInvoked : [];
    if (tools.length) {
      const toolsWrap = document.createElement('div');
      toolsWrap.className = 'tools';
      tools.forEach(t => {
        const chip = document.createElement('span');
        chip.className = 'tc';
        chip.textContent = (TOOL_LABELS[t] || t) + ' ✓';
        toolsWrap.appendChild(chip);
      });
      body.appendChild(toolsWrap);
    }

    const txt = document.createElement('div');
    txt.className = 'txt';
    txt.textContent = String(data.answer || 'No recibimos una respuesta del asistente.');
    body.appendChild(txt);

    const val = document.createElement('div');
    val.className = 'val';
    val.appendChild(createSvg('shield', 'ic sm'));
    const label = document.createElement('span');
    label.textContent = 'Verificado con el catálogo de SAMP';
    val.appendChild(label);

    const det = document.createElement('details');
    const sum = document.createElement('summary');
    sum.textContent = 'Ver detalle de verificación';
    det.appendChild(sum);
    const meta = document.createElement('div');
    meta.className = 'tech-meta';
    const prov = data.providerUsed === 'gemini' ? 'Google Gemini' : 'Modo local de respaldo';
    meta.textContent = `Motor: ${prov} (${data.modelUsed || 'estándar'}) · Tiempo: ${Number(data.latencyMs || 0)} ms`;
    det.appendChild(meta);
    val.appendChild(det);

    body.appendChild(val);
    aDiv.appendChild(body);
    msgs.appendChild(aDiv);
    aDiv.scrollIntoView({ behavior: 'smooth', block: 'end' });
    msgs.scrollTop = msgs.scrollHeight;
  }

  function syncSaveForms(latestPrompt) {
    document.querySelectorAll('.js-save-build-form').forEach(f => {
      const sc = f.querySelector('[name="category"]');
      const sb = f.querySelector('[name="budget"]');
      const sp = f.querySelector('[name="purpose"]');
      if (sc && catInp) sc.value = catInp.value || 'GENERAL';
      if (sb && budInp && budInp.value) sb.value = budInp.value;
      if (sp && latestPrompt) sp.value = latestPrompt.slice(0, 180);

      f.querySelectorAll('input[name="groupKeys"]').forEach(el => el.remove());
      lastGroupKeys.forEach(key => {
        const hidden = document.createElement('input');
        hidden.type = 'hidden';
        hidden.name = 'groupKeys';
        hidden.value = key;
        f.appendChild(hidden);
      });
    });
  }

  async function sendPrompt(text) {
    const clean = text.trim();
    if (!clean || pending) return;
    pending = true;

    const uDiv = document.createElement('div');
    uDiv.className = 'm u';
    const uBub = document.createElement('div');
    uBub.className = 'bub';
    uBub.textContent = clean;
    uDiv.appendChild(uBub);
    msgs.appendChild(uDiv);

    const typingDiv = document.createElement('div');
    typingDiv.className = 'm a';
    const av = document.createElement('span');
    av.className = 'av';
    av.appendChild(createSvg('spark'));
    const tBody = document.createElement('div');
    tBody.className = 'body';
    const tTxt = document.createElement('div');
    tTxt.className = 'txt';
    tTxt.style.opacity = '0.7';
    tTxt.textContent = 'Consultando precios en las 5 tiendas...';
    tBody.appendChild(tTxt);
    typingDiv.appendChild(av);
    typingDiv.appendChild(tBody);
    msgs.appendChild(typingDiv);
    typingDiv.scrollIntoView({ behavior: 'smooth', block: 'end' });

    const payload = {
      message: clean,
      mode: modeSel ? modeSel.value : 'CHAT',
      category: catInp?.value || 'GENERAL',
      budgetCop: budInp?.value ? Number(budInp.value) : null,
      history: history.slice(-10)
    };

    try {
      const res = await fetch('/api/ai/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify(payload)
      });
      if (!res.ok) throw new Error('HTTP ' + res.status);
      const data = await res.json();
      typingDiv.remove();

      appendAssistantBubble(data);
      history.push({ role: 'user', text: clean });
      history.push({ role: 'model', text: String(data.answer || '') });

      if (Array.isArray(data.recommendedGroupKeys) && data.recommendedGroupKeys.length) {
        lastGroupKeys = data.recommendedGroupKeys;
      }

      const cp = document.getElementById('ctx-prov');
      if (cp) cp.textContent = data.providerUsed === 'gemini' ? 'Google Gemini' : 'Modo local de respaldo';
      const cm = document.getElementById('ctx-mod');
      if (cm) cm.textContent = String(data.modelUsed || 'estándar');
      syncSaveForms(clean);
    } catch {
      typingDiv.remove();
      window.toast && window.toast('No pudimos conectar con el asistente en este momento. Intenta de nuevo.', { icon: 'alert' });
    } finally {
      pending = false;
    }
  }

  if (catInp) catInp.addEventListener('input', () => syncSaveForms());
  if (budInp) budInp.addEventListener('input', () => syncSaveForms());

  input.addEventListener('input', () => {
    input.style.height = 'auto';
    input.style.height = Math.min(140, input.scrollHeight) + 'px';
  });

  form.addEventListener('submit', e => {
    e.preventDefault();
    const val = input.value;
    input.value = '';
    input.style.height = 'auto';
    sendPrompt(val);
  });

  input.addEventListener('keydown', e => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      const val = input.value;
      input.value = '';
      input.style.height = 'auto';
      sendPrompt(val);
    }
  });

  document.querySelectorAll('[data-prompt]').forEach(btn => {
    btn.addEventListener('click', () => {
      if (btn.dataset.build && modeSel) modeSel.value = 'BUILD';
      if (btn.dataset.cat && catInp) catInp.value = btn.dataset.cat;
      if (btn.dataset.budget && budInp) budInp.value = btn.dataset.budget;
      sendPrompt(btn.dataset.prompt);
    });
  });

  // Auto-consulta asíncrona si el usuario llegó con ?q=... o ?modo=BUILD
  const autoPrompt = msgs.dataset.autoPrompt;
  if (autoPrompt && autoPrompt.trim()) {
    sendPrompt(autoPrompt);
  }
})();
