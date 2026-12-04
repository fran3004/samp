/* =====================================================================
   SAMP · Componentes de interfaz compartidos (pestañas ARIA, favoritos, reveal)
   ===================================================================== */
(() => {
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const REDUCE = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const I = window.SAMP?.I || (() => '');

  function initSlider(group, selector, indicatorClass) {
    const bar = document.createElement('span');
    bar.className = indicatorClass;
    bar.setAttribute('role', 'presentation');
    bar.setAttribute('aria-hidden', 'true');
    group.prepend(bar);

    const buttons = $$(selector, group);
    const isTablist = group.getAttribute('role') === 'tablist';

    const place = (btn, instant) => {
      if (!btn) return;
      if (instant) bar.style.transition = 'none';
      bar.style.width = btn.offsetWidth + 'px';
      bar.style.transform = `translateX(${btn.offsetLeft - (indicatorClass === 'pill' ? 4 : 0)}px)`;
      if (instant) { bar.offsetWidth; bar.style.transition = ''; }
    };

    const activate = (btn, moveFocus = false) => {
      buttons.forEach(x => {
        const selected = x === btn;
        x.setAttribute('aria-selected', String(selected));
        if (isTablist) x.setAttribute('tabindex', selected ? '0' : '-1');
      });
      place(btn);
      if (moveFocus) btn.focus();
      const pane = btn.dataset.show;
      if (pane) {
        const scope = group.closest('[data-tabs-scope]') || document;
        $$('[data-pane]', scope).forEach(p => { p.hidden = p.dataset.pane !== pane; });
        document.dispatchEvent(new CustomEvent('samp:tabchange', { detail: { pane, scope } }));
      }
    };

    buttons.forEach((btn, idx) => {
      if (isTablist && !btn.getAttribute('role')) btn.setAttribute('role', 'tab');
      btn.addEventListener('click', () => activate(btn, false));
      btn.addEventListener('keydown', e => {
        if (!isTablist) return;
        let next = null;
        if (e.key === 'ArrowRight') next = buttons[(idx + 1) % buttons.length];
        else if (e.key === 'ArrowLeft') next = buttons[(idx - 1 + buttons.length) % buttons.length];
        else if (e.key === 'Home') next = buttons[0];
        else if (e.key === 'End') next = buttons[buttons.length - 1];
        if (next) {
          e.preventDefault();
          activate(next, true);
        }
      });
    });

    const active = buttons.find(b => b.getAttribute('aria-selected') === 'true') || buttons[0];
    if (active) {
      buttons.forEach(x => {
        const sel = x === active;
        x.setAttribute('aria-selected', String(sel));
        if (isTablist) x.setAttribute('tabindex', sel ? '0' : '-1');
      });
      requestAnimationFrame(() => place(active, true));
    }
    window.addEventListener('resize', () => {
      const current = buttons.find(b => b.getAttribute('aria-selected') === 'true');
      current && place(current, true);
    });
  }
  $$('.seg').forEach(g => initSlider(g, 'button', 'pill'));
  $$('.tabs').forEach(g => initSlider(g, 'button', 'bar'));

  document.addEventListener('click', async e => {
    const fav = e.target.closest('.fav');
    if (!fav) return;
    e.preventDefault();
    e.stopPropagation();

    const groupKey = fav.dataset.favKey;
    if (!groupKey) {
      fav.classList.toggle('on');
      return;
    }

    const csrfToken = $('meta[name="_csrf"]')?.content;
    const csrfHeader = $('meta[name="_csrf_header"]')?.content;
    const headers = { 'Content-Type': 'application/json' };
    if (csrfToken && csrfHeader) headers[csrfHeader] = csrfToken;

    try {
      const res = await fetch('/api/favoritos/toggle', {
        method: 'POST',
        headers,
        body: JSON.stringify({ groupKey })
      });
      if (res.status === 401 || res.status === 403 || res.redirected) {
        window.toast && window.toast('Inicia sesión para guardar favoritos en tu cuenta.', {
          action: 'Entrar',
          onAction: () => { window.location.href = '/entrar'; },
          icon: 'user'
        });
        return;
      }
      if (!res.ok) throw new Error('HTTP ' + res.status);
      const data = await res.json();
      $$(`.fav[data-fav-key="${CSS.escape(groupKey)}"]`).forEach(btn => {
        btn.classList.toggle('on', Boolean(data.saved));
        btn.setAttribute('aria-pressed', String(Boolean(data.saved)));
      });
      if (window.toast) {
        window.toast(data.saved ? 'Guardado en tus favoritos.' : 'Retirado de tus favoritos.', { icon: 'heart' });
      }
    } catch {
      window.toast && window.toast('No se pudo actualizar favoritos en este momento.', { icon: 'alert' });
    }
  });

  const observer = new IntersectionObserver(entries => {
    entries.forEach(entry => {
      if (!entry.isIntersecting) return;
      entry.target.classList.add('in');
      observer.unobserve(entry.target);
    });
  }, { rootMargin: '0px 0px -4% 0px' });
  $$('.io').forEach(el => REDUCE ? el.classList.add('in') : observer.observe(el));

  $$('[data-type]').forEach(inp => {
    const words = inp.dataset.type.split('|');
    if (REDUCE) { inp.placeholder = words[0]; return; }
    let w = 0, i = 0, del = false, stop = false;
    ['focus', 'keydown', 'pointerdown'].forEach(ev => inp.addEventListener(ev, () => {
      stop = true;
      inp.placeholder = 'Escribe el producto o marca que buscas';
    }));
    (function step() {
      if (stop) return;
      const word = words[w];
      inp.placeholder = word.slice(0, i) + '▍';
      if (!del && i < word.length) i++;
      else if (!del) { del = true; return setTimeout(step, 1500); }
      else if (i > 0) i--;
      else { del = false; w = (w + 1) % words.length; }
      setTimeout(step, del ? 35 : 75);
    })();
  });

  // Render inmediato del estado real de cada tienda sin retardo artificial ni CLS
  $$('[data-progress]').forEach(box => {
    $$('.pstore', box).forEach(item => {
      const failed = item.dataset.fail === 'true';
      item.classList.add(failed ? 'fail' : 'done');
      const st = $('.st', item);
      if (st) {
        st.className = 'st ' + (failed ? 'bad' : 'ok');
        st.innerHTML = I(failed ? 'alert' : 'check');
      }
      const lbl = $('.lbl2', item);
      if (lbl && item.dataset.result) lbl.textContent = item.dataset.result;
    });
  });

  const views = $$('[data-view]');
  if (views.length) {
    const syncView = () => {
      const hash = window.location.hash.slice(1) || views[0].dataset.view;
      views.forEach(v => { v.hidden = v.dataset.view !== hash; });
      $$('[data-nav]').forEach(a => a.setAttribute('aria-current', a.dataset.nav === hash ? 'page' : 'false'));
    };
    window.addEventListener('hashchange', syncView);
    syncView();
  }

  document.addEventListener('click', e => {
    const copyBtn = e.target.closest('[data-copy]');
    if (copyBtn) {
      navigator.clipboard && navigator.clipboard.writeText(copyBtn.dataset.copy);
      window.toast && window.toast('Copiado: ' + copyBtn.dataset.copy, { icon: 'copy' });
    }
    const revealBtn = e.target.closest('[data-reveal]');
    if (revealBtn) {
      const target = $(revealBtn.dataset.reveal);
      if (target) {
        target.type = target.type === 'password' ? 'text' : 'password';
        revealBtn.setAttribute('aria-pressed', String(target.type === 'text'));
      }
    }
  });
})();
