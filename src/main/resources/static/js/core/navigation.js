/* =====================================================================
   SAMP · Navegación, overlays, foco accesible, mega menú, paleta Ctrl+K y toasts
   ===================================================================== */
(() => {
  const $ = (s, r = document) => r.querySelector(s);
  const FOCUSABLE = 'a[href],button:not([disabled]),input:not([disabled]):not([type="hidden"]),select:not([disabled]),textarea:not([disabled]),[tabindex]:not([tabindex="-1"])';

  const nav = $('#nav');
  if (nav) {
    const onScroll = () => nav.classList.toggle('s', window.scrollY > 4);
    window.addEventListener('scroll', onScroll, { passive: true });
    onScroll();
  }

  let openPop = null;
  function closePop(restoreFocus = false) {
    if (!openPop) return;
    const btn = openPop.btn;
    openPop.pop.classList.remove('open');
    btn.setAttribute('aria-expanded', 'false');
    openPop = null;
    if (restoreFocus) btn.focus({ preventScroll: true });
  }

  document.addEventListener('click', e => {
    const btn = e.target.closest('[data-pop]');
    if (btn) {
      e.preventDefault();
      const pop = $('#' + btn.dataset.pop);
      if (!pop) return;
      if (openPop && openPop.pop === pop) return closePop(true);
      closePop();
      const rect = btn.getBoundingClientRect();
      pop.style.top = (rect.bottom + window.scrollY + 8) + 'px';
      pop.style.left = Math.max(12, Math.min(rect.right - pop.offsetWidth, window.innerWidth - pop.offsetWidth - 12)) + 'px';
      pop.classList.add('open');
      btn.setAttribute('aria-expanded', 'true');
      openPop = { pop, btn };
      return;
    }
    if (openPop && !e.target.closest('.pop')) closePop();
  });

  const mega = $('#mega');
  const megaBtn = $('[data-mega]');
  const closeMega = (restoreFocus = false) => {
    if (!mega || !megaBtn) return;
    const wasOpen = mega.classList.contains('open');
    mega.classList.remove('open');
    megaBtn.setAttribute('aria-expanded', 'false');
    if (restoreFocus && wasOpen) megaBtn.focus({ preventScroll: true });
  };
  if (mega && megaBtn) {
    let timer;
    const toggle = open => {
      mega.classList.toggle('open', open);
      megaBtn.setAttribute('aria-expanded', String(open));
    };
    megaBtn.addEventListener('click', () => toggle(!mega.classList.contains('open')));
    megaBtn.addEventListener('pointerenter', e => {
      if (e.pointerType === 'mouse') { clearTimeout(timer); timer = setTimeout(() => toggle(true), 120); }
    });
    nav && nav.addEventListener('pointerleave', () => { clearTimeout(timer); timer = setTimeout(() => toggle(false), 200); });
    mega.addEventListener('pointerenter', () => clearTimeout(timer));
  }

  const backdrop = $('#bd');
  let activeLayer = null;
  let lastTrigger = null;

  function getFocusable(container) {
    return [...container.querySelectorAll(FOCUSABLE)].filter(el => el.offsetParent !== null);
  }

  document.querySelectorAll('.drawer[aria-hidden="true"], .modal[aria-hidden="true"], .palette[aria-hidden="true"]').forEach(el => {
    el.inert = true;
  });

  function openLayer(el, trigger = null) {
    closeLayer(false);
    activeLayer = el;
    lastTrigger = trigger || document.activeElement;
    el.inert = false;
    el.classList.add('open');
    el.setAttribute('aria-hidden', 'false');
    backdrop && backdrop.classList.add('open');
    document.body.style.overflow = 'hidden';
    const focusables = getFocusable(el);
    if (focusables.length) {
      setTimeout(() => focusables[0].focus({ preventScroll: true }), 60);
    }
  }

  function closeLayer(restoreFocus = true) {
    if (!activeLayer) return;
    activeLayer.classList.remove('open');
    activeLayer.setAttribute('aria-hidden', 'true');
    if (activeLayer.matches('.drawer, .modal, .palette')) {
      activeLayer.inert = true;
    }
    backdrop && backdrop.classList.remove('open');
    document.body.style.overflow = '';
    const toRestore = lastTrigger;
    activeLayer = null;
    lastTrigger = null;
    if (restoreFocus && toRestore && typeof toRestore.focus === 'function') {
      toRestore.focus({ preventScroll: true });
    }
  }

  document.addEventListener('click', e => {
    const trigger = e.target.closest('[data-drawer],[data-modal],[data-sheet],[data-palette]');
    if (trigger) {
      e.preventDefault();
      const id = trigger.dataset.drawer || trigger.dataset.modal || trigger.dataset.sheet || 'pal';
      const target = $('#' + id);
      target && openLayer(target, trigger);
      return;
    }
    if (e.target === backdrop || e.target.closest('[data-close]')) closeLayer(true);
  });

  document.addEventListener('keydown', e => {
    if (e.key === 'Tab' && activeLayer) {
      const focusables = getFocusable(activeLayer);
      if (!focusables.length) return;
      const first = focusables[0];
      const last = focusables[focusables.length - 1];
      if (e.shiftKey && (document.activeElement === first || !activeLayer.contains(document.activeElement))) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && (document.activeElement === last || !activeLayer.contains(document.activeElement))) {
        e.preventDefault();
        first.focus();
      }
      return;
    }
    if (e.key === 'Escape') {
      closeLayer(true);
      closePop(true);
      closeMega(true);
    }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      const palette = $('#pal');
      if (palette) activeLayer === palette ? closeLayer(true) : openLayer(palette, document.activeElement);
    }
  });

  function createIconSvg(iconName) {
    const safeName = /^[a-z0-9-]+$/i.test(iconName || '') ? iconName : 'check';
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.setAttribute('class', 'ic');
    svg.setAttribute('aria-hidden', 'true');
    const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
    use.setAttribute('href', `#i-${safeName}`);
    svg.appendChild(use);
    return svg;
  }

  function toast(msg, opts = {}) {
    const container = $('#toasts');
    if (!container) return;
    const el = document.createElement('div');
    el.className = 'toast enter';
    el.setAttribute('role', 'status');
    el.appendChild(createIconSvg(opts.icon || 'check'));
    const span = document.createElement('span');
    span.textContent = String(msg ?? '');
    el.appendChild(span);

    let actionBtn = null;
    if (opts.action) {
      actionBtn = document.createElement('button');
      actionBtn.type = 'button';
      actionBtn.textContent = String(opts.action);
      el.appendChild(actionBtn);
    }

    container.append(el);
    requestAnimationFrame(() => requestAnimationFrame(() => el.classList.remove('enter')));
    const dismiss = () => { el.classList.add('leave'); setTimeout(() => el.remove(), 380); };
    let timer = setTimeout(dismiss, opts.ms || 4000);
    el.addEventListener('pointerenter', () => clearTimeout(timer));
    el.addEventListener('pointerleave', () => { timer = setTimeout(dismiss, 2000); });
    if (actionBtn) {
      actionBtn.addEventListener('click', () => { opts.onAction && opts.onAction(); clearTimeout(timer); dismiss(); });
    }
  }

  window.toast = toast;
  window.SAMP = Object.assign(window.SAMP || {}, { openLayer, closeLayer, toast });

  document.addEventListener('click', e => {
    const trigger = e.target.closest('[data-toast]');
    if (trigger) {
      e.preventDefault();
      toast(trigger.dataset.toast, { icon: trigger.dataset.toastIcon });
    }
  });
})();
