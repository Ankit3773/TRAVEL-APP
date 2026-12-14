/*
 * Narayan Travels — account button, account drawer and passwordless login modal.
 *
 * Exposes window.NarayanAuth = { currentUser, openLogin, requireLogin, logout, onChange, beforeLogout }.
 * The session lives in localStorage under `authToken` and `authUser` (the keys app.js and admin.js read).
 * Everything else stays inside this IIFE: app.js declares top-level names such as APP_CONFIG and api.
 */
(function () {
  'use strict';

  const CONFIG = window.NARAYAN_TRAVELS_CONFIG || {};
  const API_BASE = String(CONFIG.apiBaseUrl || '').trim().replace(/\/+$/, '');
  const GOOGLE_CLIENT_ID = String(CONFIG.googleClientId || '').trim();
  const TURNSTILE_SITE_KEY = String(CONFIG.turnstileSiteKey || '').trim();
  const SMS_ENABLED = CONFIG.smsEnabled === true;

  const TOKEN_KEY = 'authToken';
  const USER_KEY = 'authUser';
  const RETURN_KEY = 'ntReturnTo';
  const FLASH_KEY = 'ntFlashToast';
  const GIS_SRC = 'https://accounts.google.com/gsi/client';
  const TURNSTILE_SRC = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
  const GOOGLE_REDIRECT_PATH = '/oauth2/authorization/google';

  // Same rules as the server (OtpService): HTML5 email plus a dot in the domain; Indian mobiles.
  const EMAIL_RE = /^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/i;
  const MOBILE_RE = /^[6-9]\d{9}$/;
  const MSG = {
    email: 'Please enter a valid email address',
    mobile: 'Please enter a valid mobile number',
    name: 'Please enter your name',
    network: 'Network error. Check your connection and try again.',
    generic: 'Something went wrong. Please try again.',
    captcha: 'Verification failed, try again',
    google: 'Google sign-in failed. Please try again.'
  };
  const OAUTH_ERRORS = {
    oauth_failed: 'Google sign-in was cancelled or failed. Please try again.',
    account_inactive: 'Your account is inactive. Please contact support.',
    admin_account: 'Admin accounts sign in on the admin console.'
  };

  const reducedMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  /* ── Icons (decorative; labels carry the meaning) ──────────────── */

  const ICON_PATHS = {
    user: '<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4 3.6-6 8-6s8 2 8 6"/>',
    ticket: '<path d="M4 7h16v3a2 2 0 0 0 0 4v3H4v-3a2 2 0 0 0 0-4z"/><path d="M14 7v10"/>',
    card: '<rect x="3" y="5" width="18" height="14" rx="2"/><circle cx="9" cy="11" r="2"/><path d="M6 16c.6-1.3 1.7-2 3-2s2.4.7 3 2M15 10h3M15 14h3"/>',
    route: '<circle cx="6" cy="18" r="2"/><circle cx="18" cy="6" r="2"/><path d="M8 18h7a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h7"/>',
    bus: '<rect x="4" y="3" width="16" height="15" rx="3"/><path d="M4 11h16M8 18v3M16 18v3"/>',
    help: '<circle cx="12" cy="12" r="9"/><path d="M9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14M12 17h.01"/>',
    cancel: '<path d="M4 7h16v3a2 2 0 0 0 0 4v3H4v-3a2 2 0 0 0 0-4z"/><path d="M10 10l4 4M14 10l-4 4"/>',
    shield: '<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/>',
    logout: '<path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 16l-4-4 4-4M6 12h10"/>',
    chevron: '<path d="M9 6l6 6-6 6"/>',
    close: '<path d="M6 6l12 12M18 6L6 18"/>'
  };

  function icon(name, extraClass) {
    return '<svg class="nt-icon' + (extraClass ? ' ' + extraClass : '') + '" viewBox="0 0 24 24" fill="none" stroke="currentColor"'
      + ' stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">'
      + ICON_PATHS[name] + '</svg>';
  }

  const GOOGLE_MARK = '<svg class="nt-google-mark" viewBox="0 0 48 48" aria-hidden="true" focusable="false">'
    + '<path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"/>'
    + '<path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"/>'
    + '<path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z"/>'
    + '<path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"/>'
    + '</svg>';

  /* ── Small helpers ─────────────────────────────────────────────── */

  function escapeHtml(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, ch => (
      { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]
    ));
  }

  function firstName(user) {
    const name = String(user?.name || '').trim();
    return name ? name.split(/\s+/)[0] : 'there';
  }

  function initials(user) {
    const parts = String(user?.name || user?.email || '?').trim().split(/\s+/).filter(Boolean);
    const letters = parts.length > 1 ? parts[0][0] + parts[parts.length - 1][0] : (parts[0] || '?')[0];
    return letters.toUpperCase();
  }

  // Whitespace or control characters: browsers strip tabs/newlines from URLs, so "/\t/evil.com" becomes "//evil.com".
  const UNSAFE_URL_CHARS = /[\s\u0000-\u001F\u007F-\u009F]/;

  /**
   * A same-origin path to send the user back to, or null. The value is resolved the way the browser
   * would resolve it, and only path + query + hash of a same-origin URL is returned. The login page
   * itself is refused so login never loops.
   */
  function safeReturnPath(value) {
    if (typeof value !== 'string' || value === '' || UNSAFE_URL_CHARS.test(value)) {
      return null;
    }
    let url;
    try {
      url = new URL(value, window.location.origin);
    } catch (err) {
      return null;
    }
    // "//" would be read as another host when used as a link (e.g. "/x/..//evil.com" normalises to it).
    if (url.origin !== window.location.origin || url.pathname.startsWith('//')) {
      return null;
    }
    if (/^\/login(\.html)?$/.test(url.pathname)) {
      return null;
    }
    return url.pathname + url.search + url.hash;
  }

  function formatCountdown(seconds) {
    const s = Math.max(0, Math.ceil(seconds));
    return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
  }

  const scriptLoads = {};
  function loadScript(src, timeoutMs) {
    if (!scriptLoads[src]) {
      scriptLoads[src] = new Promise((resolve, reject) => {
        const script = document.createElement('script');
        const timer = window.setTimeout(() => reject(new Error('timeout')), timeoutMs);
        script.src = src;
        script.async = true;
        script.onload = () => { window.clearTimeout(timer); resolve(); };
        script.onerror = () => { window.clearTimeout(timer); reject(new Error('load failed')); };
        document.head.appendChild(script);
      }).catch(error => {
        delete scriptLoads[src];
        throw error;
      });
    }
    return scriptLoads[src];
  }

  async function request(path, { method = 'GET', body, auth = false } = {}) {
    const headers = { Accept: 'application/json' };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    const token = getToken();
    if (auth && token) headers.Authorization = 'Bearer ' + token;
    let response;
    try {
      response = await fetch(API_BASE + path, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body)
      });
    } catch {
      return { ok: false, status: 0, data: { error: MSG.network } };
    }
    let data = {};
    if ((response.headers.get('content-type') || '').includes('application/json')) {
      try {
        data = (await response.json()) || {};
      } catch {
        data = {};
      }
    }
    return { ok: response.ok, status: response.status, data };
  }

  /* ── Session ───────────────────────────────────────────────────── */

  const listeners = new Set();
  const beforeLogoutHandlers = new Set();

  function getToken() {
    return localStorage.getItem(TOKEN_KEY);
  }

  function decodeJwt(token) {
    try {
      const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
      const json = decodeURIComponent(Array.from(atob(payload), ch => '%' + ch.charCodeAt(0).toString(16).padStart(2, '0')).join(''));
      return JSON.parse(json);
    } catch {
      return null;
    }
  }

  function currentUser() {
    if (!getToken()) return null;
    try {
      return JSON.parse(localStorage.getItem(USER_KEY) || 'null');
    } catch {
      return null;
    }
  }

  function saveSession(authResponse) {
    const { newUser, ...user } = authResponse;
    localStorage.setItem(TOKEN_KEY, user.token);
    localStorage.setItem(USER_KEY, JSON.stringify(user));
  }

  function clearSession() {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
  }

  function notify() {
    const user = currentUser();
    renderAccountButtons();
    if (isDrawerOpen()) renderDrawer();
    listeners.forEach(callback => {
      try {
        callback(user);
      } catch (error) {
        console.error('NarayanAuth listener failed', error);
      }
    });
  }

  /** A token that has already expired is the same as being logged out. */
  function dropExpiredSession() {
    const token = getToken();
    if (!token) return;
    const payload = decodeJwt(token);
    if (payload && typeof payload.exp === 'number' && payload.exp * 1000 <= Date.now()) {
      clearSession();
    }
  }

  /* ── Toast and screen-reader announcements ─────────────────────── */

  let toastEl = null;
  let toastTimer = null;

  function toast(message) {
    if (!toastEl) {
      toastEl = document.createElement('div');
      toastEl.className = 'nt-toast';
      toastEl.setAttribute('role', 'status');
      toastEl.setAttribute('aria-live', 'polite');
      document.body.appendChild(toastEl);
    }
    window.clearTimeout(toastTimer);
    toastEl.textContent = message;
    toastEl.classList.add('is-visible');
    toastTimer = window.setTimeout(() => toastEl.classList.remove('is-visible'), 4000);
  }

  function flashToastAfterRedirect(message) {
    try {
      sessionStorage.setItem(FLASH_KEY, message);
    } catch {
      // Private mode: no toast after the redirect, which is fine.
    }
  }

  function showFlashToast() {
    try {
      const message = sessionStorage.getItem(FLASH_KEY);
      if (message) {
        sessionStorage.removeItem(FLASH_KEY);
        toast(message);
      }
    } catch {
      // ignore
    }
  }

  /* ── Layers: focus trap, Esc, overlay click, scroll lock ───────── */

  const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), select:not([disabled]),'
    + ' textarea:not([disabled]), iframe, [tabindex]:not([tabindex="-1"])';
  const openLayers = [];

  function visibleFocusables(container) {
    return Array.from(container.querySelectorAll(FOCUSABLE))
      .filter(el => el.offsetParent !== null || el === document.activeElement);
  }

  function lockScroll() {
    if (document.body.classList.contains('nt-scroll-locked')) return;
    const scrollbar = window.innerWidth - document.documentElement.clientWidth;
    if (scrollbar > 0) document.body.style.paddingRight = scrollbar + 'px';
    document.body.classList.add('nt-scroll-locked');
  }

  function unlockScroll() {
    if (openLayers.length > 0) return;
    document.body.classList.remove('nt-scroll-locked');
    document.body.style.paddingRight = '';
  }

  /**
   * A page wider than the phone (horizontal overflow) widens the layout viewport, and fixed
   * elements follow it, so the sheet and drawer would hang off-screen. Pin them to what is visible.
   */
  function fitLayersToScreen() {
    const vv = window.visualViewport;
    openLayers.forEach(layer => {
      const style = layer.panel.style;
      const overflowing = vv && window.innerWidth - vv.width > 1;
      if (!overflowing) {
        style.left = style.right = style.width = '';
        return;
      }
      if (layer.panel.classList.contains('nt-drawer')) {
        style.width = Math.min(400, vv.width) + 'px';
        style.right = (window.innerWidth - vv.offsetLeft - vv.width) + 'px';
      } else if (vv.width < 600) {
        style.left = vv.offsetLeft + 'px';
        style.right = 'auto';
        style.width = vv.width + 'px';
      }
    });
  }

  if (window.visualViewport) {
    window.visualViewport.addEventListener('resize', fitLayersToScreen);
    window.visualViewport.addEventListener('scroll', fitLayersToScreen);
  }

  function showLayer(layer, opener) {
    layer.opener = opener && opener.focus ? opener : document.activeElement;
    layer.overlay.hidden = false;
    layer.panel.hidden = false;
    openLayers.push(layer);
    lockScroll();
    fitLayersToScreen();
    void layer.panel.offsetWidth; // flush styles so the transition starts from the closed state
    layer.overlay.classList.add('is-open');
    layer.panel.classList.add('is-open');
  }

  function hideLayer(layer, { restoreFocus = true } = {}) {
    const index = openLayers.indexOf(layer);
    if (index === -1) return;
    openLayers.splice(index, 1);
    layer.overlay.classList.remove('is-open');
    layer.panel.classList.remove('is-open');
    const finish = () => {
      if (openLayers.includes(layer)) return;
      layer.overlay.hidden = true;
      layer.panel.hidden = true;
    };
    if (reducedMotion) finish();
    else window.setTimeout(finish, 260);
    unlockScroll();
    if (restoreFocus && layer.opener && document.contains(layer.opener)) {
      layer.opener.focus();
    }
  }

  document.addEventListener('keydown', event => {
    const layer = openLayers[openLayers.length - 1];
    if (!layer) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      layer.requestClose();
      return;
    }
    if (event.key !== 'Tab') return;
    const items = visibleFocusables(layer.panel);
    if (items.length === 0) {
      event.preventDefault();
      layer.panel.focus();
      return;
    }
    const first = items[0];
    const last = items[items.length - 1];
    if (!layer.panel.contains(document.activeElement)) {
      event.preventDefault();
      first.focus();
    } else if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  });

  // Focus that escapes a modal layer (e.g. a click on the page behind) is pulled back in.
  document.addEventListener('focusin', event => {
    const layer = openLayers[openLayers.length - 1];
    if (layer && !layer.panel.contains(event.target) && !event.target.closest?.('.nt-toast')) {
      const items = visibleFocusables(layer.panel);
      (items[0] || layer.panel).focus();
    }
  });

  function createLayer(panelHtml, panelAttrs) {
    const overlay = document.createElement('div');
    overlay.className = 'nt-overlay';
    overlay.hidden = true;
    const panel = document.createElement(panelAttrs.tag || 'div');
    Object.entries(panelAttrs).forEach(([key, value]) => {
      if (key !== 'tag') panel.setAttribute(key, value);
    });
    panel.hidden = true;
    panel.tabIndex = -1;
    panel.innerHTML = panelHtml;
    document.body.append(overlay, panel);
    return { overlay, panel, opener: null, requestClose: () => {} };
  }

  /* ── Header account buttons ────────────────────────────────────── */

  function renderAccountButtons() {
    const user = currentUser();
    document.querySelectorAll('[data-nt-account-btn]').forEach(button => {
      button.setAttribute('aria-haspopup', 'dialog');
      button.setAttribute('aria-controls', 'nt-account-drawer');
      button.setAttribute('aria-expanded', isDrawerOpen() ? 'true' : 'false');
      if (user) {
        button.innerHTML = '<span class="nt-avatar is-initials" aria-hidden="true">' + escapeHtml(initials(user)) + '</span>'
          + '<span class="nt-account-label">' + escapeHtml(firstName(user)) + '</span>';
        button.setAttribute('aria-label', 'Account menu, logged in as ' + (user.name || user.email || 'you'));
      } else {
        button.innerHTML = '<span class="nt-avatar" aria-hidden="true">' + icon('user') + '</span>'
          + '<span class="nt-account-label">Account</span>';
        button.setAttribute('aria-label', 'Account menu');
      }
    });
  }

  /* ── Account drawer ────────────────────────────────────────────── */

  const drawer = { overlay: null, panel: null, body: null, layer: null };

  function isDrawerOpen() {
    return Boolean(drawer.layer) && openLayers.includes(drawer.layer);
  }

  function myBookingsHref() {
    return document.getElementById('my-bookings-section') ? '#my-bookings-section' : '/index.html#my-bookings-section';
  }

  function menuRow(item) {
    const inner = icon(item.icon) + '<span>' + escapeHtml(item.label) + '</span>' + icon('chevron', 'nt-chevron');
    const data = (item.requiresLogin ? ' data-nt-requires-login' : '') + (item.action ? ' data-nt-action="' + item.action + '"' : '');
    if (item.href) {
      return '<li><a class="nt-menu-row" href="' + escapeHtml(item.href) + '"' + data + '>' + inner + '</a></li>';
    }
    return '<li><button type="button" class="nt-menu-row"' + data + '>' + inner + '</button></li>';
  }

  function menuGroup(title, items) {
    return '<section class="nt-menu-group" aria-label="' + escapeHtml(title) + '"><h3>' + escapeHtml(title) + '</h3><ul>'
      + items.map(menuRow).join('') + '</ul></section>';
  }

  function renderDrawer() {
    const user = currentUser();
    const top = user
      ? '<div class="nt-profile"><span class="nt-avatar nt-avatar-lg is-initials" aria-hidden="true">' + escapeHtml(initials(user)) + '</span>'
        + '<div class="nt-profile-text"><strong>' + escapeHtml(user.name || 'Traveller') + '</strong>'
        + '<span>' + escapeHtml(user.email || '') + '</span></div></div>'
      : '<div class="nt-drawer-intro"><h3>Log in to manage your bookings</h3>'
        + '<button type="button" class="nt-btn nt-btn-primary" data-nt-action="login">Log in</button>'
        + '<p>Don’t have an account? <button type="button" class="nt-link" data-nt-action="signup">Sign up</button></p></div>';

    const moreItems = [
      { icon: 'route', label: 'Routes & fares', href: '/routes-guide.html' },
      { icon: 'bus', label: 'Travel experience', href: '/experience.html' },
      { icon: 'help', label: 'Help centre', href: '/help-center.html' },
      // Work without an account: PNR + mobile number on /ticket.html.
      { icon: 'ticket', label: 'Find my ticket', href: '/ticket.html' },
      { icon: 'cancel', label: 'Cancel ticket', href: '/ticket.html' }
    ];
    if (user && user.role === 'ADMIN') {
      moreItems.push({ icon: 'shield', label: 'Admin console', href: '/admin.html' });
    }

    drawer.body.innerHTML = top
      + menuGroup('My details', [
        { icon: 'ticket', label: 'My bookings', href: myBookingsHref(), requiresLogin: true },
        { icon: 'card', label: 'Personal information', action: 'profile', requiresLogin: true }
      ])
      + menuGroup('More', moreItems)
      + (user
        ? '<section class="nt-menu-group" aria-label="Session"><ul><li><button type="button" class="nt-menu-row nt-danger" data-nt-action="logout">'
          + icon('logout') + '<span>Log out</span></button></li></ul></section>'
        : '');
  }

  function ensureDrawer() {
    if (drawer.panel) return;
    const layer = createLayer(
      '<div class="nt-drawer-head"><h2 id="nt-drawer-title">Account</h2>'
      + '<button type="button" class="nt-icon-btn" data-nt-action="close" aria-label="Close account menu">' + icon('close') + '</button></div>'
      + '<div class="nt-drawer-body"></div>',
      { tag: 'aside', id: 'nt-account-drawer', class: 'nt-drawer', role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': 'nt-drawer-title' }
    );
    drawer.layer = layer;
    drawer.overlay = layer.overlay;
    drawer.panel = layer.panel;
    drawer.body = layer.panel.querySelector('.nt-drawer-body');
    layer.requestClose = () => closeDrawer();
    layer.overlay.addEventListener('click', () => closeDrawer());
    layer.panel.addEventListener('click', onDrawerClick);
  }

  function openDrawer(opener) {
    ensureDrawer();
    if (isDrawerOpen()) return;
    renderDrawer();
    showLayer(drawer.layer, opener);
    renderAccountButtons();
    window.requestAnimationFrame(() => {
      const first = drawer.panel.querySelector('[data-nt-action="login"]') || drawer.panel.querySelector('.nt-menu-row');
      (first || drawer.panel).focus();
    });
  }

  function closeDrawer(options) {
    if (!isDrawerOpen()) return;
    hideLayer(drawer.layer, options);
    renderAccountButtons();
  }

  function goToSamePageAnchor(hash) {
    const target = document.getElementById(hash.slice(1));
    if (!target) return false;
    // index.html keeps My bookings inside the Bus tab; show that tab if another one is active.
    const tabPanel = target.closest('.tab-panel');
    if (tabPanel && tabPanel.id && tabPanel.id.startsWith('tab-') && getComputedStyle(tabPanel).display === 'none') {
      document.querySelector('[data-tab="' + tabPanel.id.slice(4) + '"]')?.click();
    }
    if (!target.hasAttribute('tabindex')) target.setAttribute('tabindex', '-1');
    target.scrollIntoView({ behavior: reducedMotion ? 'auto' : 'smooth', block: 'start' });
    target.focus({ preventScroll: true });
    history.replaceState(null, '', hash);
    return true;
  }

  async function onDrawerClick(event) {
    const control = event.target.closest('[data-nt-action], a.nt-menu-row');
    if (!control || !drawer.panel.contains(control)) return;
    const action = control.dataset.ntAction;
    const opener = drawer.layer.opener;

    if (action === 'close') {
      closeDrawer();
      return;
    }
    if (action === 'login' || action === 'signup') {
      closeDrawer({ restoreFocus: false });
      openLogin({ opener });
      return;
    }
    if (action === 'logout') {
      if (control.classList.contains('is-loading')) return;
      control.classList.add('is-loading');
      control.setAttribute('aria-busy', 'true');
      await logout();
      return;
    }

    if (control.hasAttribute('data-nt-requires-login') && !currentUser()) {
      event.preventDefault();
      closeDrawer({ restoreFocus: false });
      const user = await requireLogin({ opener });
      if (!user) return;
    } else if (action === 'profile') {
      closeDrawer({ restoreFocus: false });
    }

    if (action === 'profile') {
      openProfileEditor(opener);
      return;
    }

    const href = control.getAttribute('href') || '';
    if (href.startsWith('#')) {
      event.preventDefault();
      closeDrawer({ restoreFocus: false });
      if (!goToSamePageAnchor(href)) window.location.href = '/index.html' + href;
    } else if (event.defaultPrevented) {
      // We stopped the navigation to log in first; carry on now.
      window.location.href = href;
    }
  }

  /* ── Login modal ───────────────────────────────────────────────── */

  const modal = { layer: null, panel: null, form: null, main: null, actions: null, captchaSlot: null, title: null, announcer: null };
  const flow = {
    step: 'identify',
    mode: 'login',           // 'login' or 'profile' (editing details from the drawer)
    channel: 'EMAIL',
    destination: '',
    challengeId: null,
    masked: '',
    resendAt: 0,
    expiresAt: 0,
    timer: null,
    busy: false,
    touched: false,
    newUser: false,
    loggedInDuringFlow: false,
    oauthError: ''
  };
  const pendingLogins = [];

  const captcha = { ready: null, widgetId: null, token: '', failed: false, waiters: [] };

  function ensureModal() {
    if (modal.panel) return;
    const layer = createLayer(
      '<div class="nt-modal-head"><p class="nt-modal-title" id="nt-modal-title">Log in or sign up</p>'
      + '<button type="button" class="nt-icon-btn" data-nt-close aria-label="Close">' + icon('close') + '</button></div>'
      + '<form class="nt-modal-body" novalidate>'
      + '<div class="nt-sr-only" aria-live="polite" data-nt-announcer></div>'
      + '<div class="nt-step" data-nt-main></div>'
      + '<div class="nt-captcha" data-nt-captcha></div>'
      + '<div class="nt-step" data-nt-actions></div>'
      + '</form>',
      { id: 'nt-login-modal', class: 'nt-modal', role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': 'nt-step-heading' }
    );
    modal.layer = layer;
    modal.panel = layer.panel;
    modal.form = layer.panel.querySelector('form');
    modal.main = layer.panel.querySelector('[data-nt-main]');
    modal.actions = layer.panel.querySelector('[data-nt-actions]');
    modal.captchaSlot = layer.panel.querySelector('[data-nt-captcha]');
    modal.title = layer.panel.querySelector('#nt-modal-title');
    modal.announcer = layer.panel.querySelector('[data-nt-announcer]');
    layer.requestClose = () => closeModal();
    layer.overlay.addEventListener('click', () => closeModal());
    layer.panel.querySelector('[data-nt-close]').addEventListener('click', () => closeModal());
    modal.form.addEventListener('submit', event => {
      event.preventDefault();
      onSubmit();
    });
    modal.form.addEventListener('click', onModalClick);
    modal.form.addEventListener('input', onModalInput);
    modal.form.addEventListener('focusout', onModalFocusOut);
    modal.form.addEventListener('focusin', event => {
      if (event.target.matches('[data-nt-identify]')) ensureTurnstile();
    });
  }

  function announce(message) {
    modal.announcer.textContent = '';
    window.setTimeout(() => {
      modal.announcer.textContent = message;
    }, 50);
  }

  function setFormError(message) {
    const el = modal.actions.querySelector('[data-nt-form-error]');
    if (el) el.textContent = message || '';
  }

  function setBusy(button, busy) {
    flow.busy = busy;
    if (!button) return;
    button.classList.toggle('is-loading', busy);
    if (busy) button.setAttribute('aria-busy', 'true');
    else button.removeAttribute('aria-busy');
  }

  function stopTimer() {
    window.clearInterval(flow.timer);
    flow.timer = null;
  }

  function closeModal({ restoreFocus = true } = {}) {
    if (!modal.panel || !openLayers.includes(modal.layer)) return;
    stopTimer();
    hideLayer(modal.layer, { restoreFocus });
    if (flow.loggedInDuringFlow) {
      finishLogin({ alreadyClosed: true });
    } else {
      resolvePending(null);
    }
  }

  function resolvePending(user) {
    pendingLogins.splice(0).forEach(resolve => resolve(user));
  }

  function openLogin(options = {}) {
    ensureModal();
    if (currentUser() && !options.force) {
      resolvePending(currentUser());
      return;
    }
    if (openLayers.includes(modal.layer) && flow.mode === 'login') return; // keep the user's progress
    flow.mode = 'login';
    flow.channel = 'EMAIL';
    flow.destination = '';
    flow.loggedInDuringFlow = false;
    flow.newUser = false;
    modal.title.textContent = 'Log in or sign up';
    renderIdentify();
    if (!openLayers.includes(modal.layer)) showLayer(modal.layer, options.opener);
    focusStepInput();
    if (flow.oauthError) {
      setFormError(flow.oauthError);
      flow.oauthError = '';
    }
  }

  function requireLogin(options = {}) {
    const user = currentUser();
    if (user) return Promise.resolve(user);
    return new Promise(resolve => {
      pendingLogins.push(resolve);
      openLogin(options);
    });
  }

  function focusStepInput() {
    window.requestAnimationFrame(() => {
      const input = modal.main.querySelector('input');
      (input || modal.main.querySelector('h2') || modal.panel).focus();
    });
  }

  /* Step 1: who are you? */

  function renderIdentify() {
    stopTimer();
    flow.step = 'identify';
    flow.touched = false;
    flow.busy = false;
    const mobile = flow.channel === 'SMS';
    modal.captchaSlot.hidden = false;
    modal.main.innerHTML = '<h2 id="nt-step-heading" class="nt-step-heading" tabindex="-1">'
      + (mobile ? 'What’s your mobile number?' : 'What’s your email?') + '</h2>'
      + '<div class="nt-field"><div class="nt-input-row">'
      + (mobile ? '<span class="nt-chip" id="nt-country-code">+91 (IND)</span>' : '')
      + '<div class="nt-float">'
      + (mobile
        ? '<input id="nt-identify-input" class="nt-input" data-nt-identify type="tel" inputmode="numeric" maxlength="10"'
          + ' autocomplete="tel-national" placeholder=" " aria-describedby="nt-country-code nt-identify-error" aria-invalid="false">'
          + '<label for="nt-identify-input">Mobile number</label>'
        : '<input id="nt-identify-input" class="nt-input" data-nt-identify type="email" inputmode="email" maxlength="120"'
          + ' autocomplete="email" autocapitalize="off" spellcheck="false" placeholder=" " aria-describedby="nt-identify-error" aria-invalid="false">'
          + '<label for="nt-identify-input">Email address</label>')
      + '</div></div>'
      + '<p id="nt-identify-error" class="nt-field-error" aria-live="polite"></p></div>'
      + (SMS_ENABLED
        ? '<div class="nt-row-links"><button type="button" class="nt-link" data-nt-action="switch-channel">'
          + (mobile ? 'Use email instead' : 'Use mobile number instead') + '</button></div>'
        : '');
    modal.actions.innerHTML = '<p class="nt-form-error" data-nt-form-error aria-live="polite"></p>'
      + '<button type="submit" class="nt-btn nt-btn-primary" data-nt-submit disabled>Continue</button>'
      + '<div class="nt-divider" aria-hidden="true">or</div>'
      + '<div class="nt-google" data-nt-google></div>'
      + '<p class="nt-legal">By logging in, I agree to the <a href="/terms.html" target="_blank" rel="noopener">Terms &amp; Conditions</a>'
      + ' and <a href="/privacy.html" target="_blank" rel="noopener">Privacy Policy</a></p>';

    const input = modal.main.querySelector('[data-nt-identify]');
    if (flow.destination) {
      input.value = mobile ? flow.destination.replace(/^\+91/, '') : flow.destination;
      validateIdentify(true);
    }
    mountGoogle(modal.actions.querySelector('[data-nt-google]'));
  }

  function identifyError(value) {
    if (flow.channel === 'SMS') return MOBILE_RE.test(value) ? '' : MSG.mobile;
    const email = value.trim();
    return email.length <= 120 && EMAIL_RE.test(email) ? '' : MSG.email;
  }

  function validateIdentify(showError) {
    const input = modal.main.querySelector('[data-nt-identify]');
    const error = identifyError(input.value);
    const visible = Boolean(error) && (showError || flow.touched) && input.value.trim() !== '';
    input.setAttribute('aria-invalid', visible ? 'true' : 'false');
    modal.main.querySelector('#nt-identify-error').textContent = visible ? error : '';
    modal.actions.querySelector('[data-nt-submit]').disabled = Boolean(error);
    return !error;
  }

  async function submitIdentify() {
    const input = modal.main.querySelector('[data-nt-identify]');
    flow.touched = true;
    if (!validateIdentify(true)) {
      input.focus();
      return;
    }
    flow.destination = flow.channel === 'SMS' ? input.value : input.value.trim().toLowerCase();
    await sendCode(modal.actions.querySelector('[data-nt-submit]'));
  }

  /** Requests a code for flow.destination; used by Continue and by Resend. */
  async function sendCode(button) {
    if (flow.busy) return;
    setBusy(button, true);
    setFormError('');
    try {
      let captchaToken = null;
      if (TURNSTILE_SITE_KEY) {
        captchaToken = await getCaptchaToken();
        if (!captchaToken) {
          showStepError(MSG.captcha);
          return;
        }
      }
      const { ok, status, data } = await request('/api/auth/otp/request', {
        method: 'POST',
        body: { channel: flow.channel, destination: flow.destination, captchaToken }
      });
      resetCaptcha();
      if (!ok) {
        if (status === 429 && flow.step === 'verify' && data.retryAfterSeconds) {
          flow.resendAt = Date.now() + data.retryAfterSeconds * 1000;
          tickResend();
        }
        showStepError(data.error || MSG.generic);
        return;
      }
      flow.challengeId = data.challengeId;
      flow.masked = data.maskedDestination;
      flow.resendAt = Date.now() + (data.resendAfterSeconds || 30) * 1000;
      flow.expiresAt = Date.now() + (data.expiresInSeconds || 300) * 1000;
      if (flow.step === 'verify') {
        clearCode();
        setCodeError('');
        announce('A new code has been sent to ' + flow.masked);
        modal.main.querySelector('[data-nt-code]').focus();
      } else {
        renderVerify();
      }
    } finally {
      setBusy(button, false);
    }
  }

  function showStepError(message) {
    if (flow.step === 'verify') setCodeError(message);
    else setFormError(message);
  }

  /* Step 2: the code */

  function renderVerify() {
    flow.step = 'verify';
    flow.busy = false;
    const where = flow.channel === 'SMS' ? 'Check your messages' : 'Check your email';
    modal.main.innerHTML = '<h2 id="nt-step-heading" class="nt-step-heading" tabindex="-1">' + where + '</h2>'
      + '<p class="nt-step-text">Enter the 6-digit code sent to <strong>' + escapeHtml(flow.masked) + '</strong> '
      + '<button type="button" class="nt-link" data-nt-action="edit" aria-label="Edit ' + (flow.channel === 'SMS' ? 'mobile number' : 'email address') + '">Edit</button></p>'
      + '<div class="nt-field"><label class="nt-sr-only" for="nt-code-input">6-digit code</label>'
      + '<div class="nt-otp" data-nt-otp><div class="nt-otp-boxes" aria-hidden="true">'
      + '<span class="nt-otp-box"></span>'.repeat(6) + '</div>'
      + '<input id="nt-code-input" class="nt-otp-input" data-nt-code type="text" inputmode="numeric" autocomplete="one-time-code"'
      + ' maxlength="6" pattern="[0-9]*" aria-describedby="nt-code-error" aria-invalid="false"></div>'
      + '<p id="nt-code-error" class="nt-field-error" aria-live="polite"></p></div>'
      + '<div class="nt-row-links" data-nt-resend></div>';
    modal.actions.innerHTML = '<button type="submit" class="nt-btn nt-btn-primary" data-nt-submit disabled>Continue</button>';
    renderCodeBoxes();
    tickResend();
    stopTimer();
    flow.timer = window.setInterval(tickResend, 1000);
    focusStepInput();
    announce('Code sent to ' + flow.masked);
  }

  function tickResend() {
    const slot = modal.main.querySelector('[data-nt-resend]');
    if (!slot) {
      stopTimer();
      return;
    }
    const now = Date.now();
    if (flow.expiresAt && now >= flow.expiresAt && !modal.main.querySelector('#nt-code-error').textContent) {
      setCodeError('Code expired, request a new one');
    }
    const wait = (flow.resendAt - now) / 1000;
    const hasButton = Boolean(slot.querySelector('[data-nt-action="resend"]'));
    if (wait > 0) {
      slot.textContent = 'Resend code in ' + formatCountdown(wait);
    } else if (!hasButton) {
      slot.innerHTML = '<span>Didn’t get it?</span> <button type="button" class="nt-link" data-nt-action="resend">Resend code</button>';
    }
  }

  function codeInput() {
    return modal.main.querySelector('[data-nt-code]');
  }

  function renderCodeBoxes() {
    const value = codeInput().value;
    modal.main.querySelectorAll('.nt-otp-box').forEach((box, index) => {
      box.textContent = value[index] || '';
      box.classList.toggle('is-active', index === Math.min(value.length, 5));
    });
    modal.actions.querySelector('[data-nt-submit]').disabled = value.length !== 6;
  }

  function clearCode() {
    codeInput().value = '';
    renderCodeBoxes();
  }

  function setCodeError(message) {
    const input = codeInput();
    if (!input) return;
    input.setAttribute('aria-invalid', message ? 'true' : 'false');
    modal.main.querySelector('[data-nt-otp]').classList.toggle('is-invalid', Boolean(message));
    modal.main.querySelector('#nt-code-error').textContent = message || '';
  }

  async function submitCode() {
    const input = codeInput();
    const code = input.value;
    if (flow.busy || code.length !== 6) return;
    const button = modal.actions.querySelector('[data-nt-submit]');
    setBusy(button, true);
    setCodeError('');
    try {
      const { ok, status, data } = await request('/api/auth/otp/verify', {
        method: 'POST',
        body: { challengeId: flow.challengeId, code }
      });
      if (ok) {
        saveSession(data);
        flow.loggedInDuringFlow = true;
        flow.newUser = data.newUser === true;
        notify();
        if (flow.newUser) renderProfile();
        else finishLogin();
        return;
      }
      clearCode();
      if (status === 400 && data.attemptsLeft === 0) {
        flow.expiresAt = Date.now();
        flow.resendAt = Math.min(flow.resendAt, Date.now());
      }
      setCodeError(data.error || MSG.generic);
      tickResend();
      input.focus();
    } finally {
      setBusy(button, false);
      if (flow.step === 'verify') renderCodeBoxes();
    }
  }

  /* Step 3: the name (new customers, or "Personal information" from the drawer) */

  function renderProfile() {
    stopTimer();
    flow.step = 'profile';
    flow.busy = false;
    modal.captchaSlot.hidden = true;
    const user = currentUser() || {};
    const editing = flow.mode === 'profile';
    modal.main.innerHTML = '<h2 id="nt-step-heading" class="nt-step-heading" tabindex="-1">'
      + (editing ? 'Personal information' : 'What should we call you?') + '</h2>'
      + (editing
        ? '<p class="nt-step-text">Logged in as <strong>' + escapeHtml(user.email || '') + '</strong></p>'
        : '<p class="nt-step-text">We’ll use this name to greet you.</p>')
      + '<div class="nt-field"><div class="nt-float">'
      + '<input id="nt-name-input" class="nt-input" data-nt-name type="text" autocomplete="name" maxlength="80"'
      + ' placeholder=" " aria-describedby="nt-name-error" aria-invalid="false" value="' + escapeHtml(user.name || '') + '">'
      + '<label for="nt-name-input">Full name</label></div>'
      + '<p id="nt-name-error" class="nt-field-error" aria-live="polite"></p></div>';
    modal.actions.innerHTML = '<p class="nt-form-error" data-nt-form-error aria-live="polite"></p>'
      + '<button type="submit" class="nt-btn nt-btn-primary" data-nt-submit>Save</button>';
    validateName(false);
    focusStepInput();
  }

  function validateName(showError) {
    const input = modal.main.querySelector('[data-nt-name]');
    const value = input.value.trim();
    const error = value === '' || value.length > 80 ? MSG.name : '';
    const visible = Boolean(error) && showError;
    input.setAttribute('aria-invalid', visible ? 'true' : 'false');
    modal.main.querySelector('#nt-name-error').textContent = visible ? error : '';
    modal.actions.querySelector('[data-nt-submit]').disabled = Boolean(error);
    return !error;
  }

  async function submitProfile() {
    if (flow.busy || !validateName(true)) return;
    const button = modal.actions.querySelector('[data-nt-submit]');
    setBusy(button, true);
    setFormError('');
    try {
      const name = modal.main.querySelector('[data-nt-name]').value.trim();
      const { ok, status, data } = await request('/api/auth/profile', { method: 'PATCH', body: { name }, auth: true });
      if (!ok) {
        if (status === 401) {
          clearSession();
          notify();
          setFormError('Your session has expired. Please log in again.');
          return;
        }
        setFormError(data.error || MSG.generic);
        return;
      }
      saveSession(data);
      notify();
      if (flow.mode === 'profile') {
        closeModal();
        toast('Your details have been saved');
      } else {
        finishLogin();
      }
    } finally {
      setBusy(button, false);
    }
  }

  function openProfileEditor(opener) {
    if (!currentUser()) return;
    ensureModal();
    flow.mode = 'profile';
    flow.loggedInDuringFlow = false;
    modal.title.textContent = 'Your account';
    renderProfile();
    if (!openLayers.includes(modal.layer)) showLayer(modal.layer, opener);
  }

  /* After a successful login */

  function finishLogin({ alreadyClosed = false } = {}) {
    const user = currentUser();
    flow.loggedInDuringFlow = false;
    stopTimer();
    if (!alreadyClosed) hideLayer(modal.layer);
    const greeting = (flow.newUser ? 'Welcome, ' : 'Welcome back, ') + firstName(user);
    resolvePending(user);
    if (isLoginPage()) {
      flashToastAfterRedirect(greeting);
      window.location.assign(loginPageReturnPath());
      return;
    }
    toast(greeting);
  }

  /* Modal events */

  function onSubmit() {
    if (flow.step === 'identify') submitIdentify();
    else if (flow.step === 'verify') submitCode();
    else if (flow.step === 'profile') submitProfile();
  }

  function onModalInput(event) {
    const target = event.target;
    if (target.matches('[data-nt-identify]')) {
      if (flow.channel === 'SMS') {
        const digits = target.value.replace(/\D/g, '').slice(0, 10);
        if (digits !== target.value) target.value = digits;
      }
      setFormError('');
      validateIdentify(false);
    } else if (target.matches('[data-nt-code]')) {
      const digits = target.value.replace(/\D/g, '').slice(0, 6);
      if (digits !== target.value) target.value = digits;
      if (modal.main.querySelector('#nt-code-error').textContent && digits.length > 0) setCodeError('');
      renderCodeBoxes();
      if (digits.length === 6) submitCode();
    } else if (target.matches('[data-nt-name]')) {
      validateName(true);
    }
  }

  function onModalFocusOut(event) {
    if (event.target.matches('[data-nt-identify]') && event.target.value.trim() !== '') {
      flow.touched = true;
      validateIdentify(true);
    }
  }

  function onModalClick(event) {
    const control = event.target.closest('[data-nt-action]');
    if (!control) {
      if (event.target.closest('[data-nt-otp]')) codeInput()?.focus();
      return;
    }
    const action = control.dataset.ntAction;
    if (action === 'switch-channel') {
      flow.channel = flow.channel === 'SMS' ? 'EMAIL' : 'SMS';
      flow.destination = '';
      renderIdentify();
      focusStepInput();
    } else if (action === 'edit') {
      renderIdentify();
      focusStepInput();
    } else if (action === 'resend') {
      sendCode(control);
    } else if (action === 'google-redirect') {
      rememberReturnPath();
    }
  }

  /* ── Google ────────────────────────────────────────────────────── */

  let gisInitialized = false;

  function renderGoogleFallback(container) {
    container.innerHTML = '<a class="nt-btn nt-btn-outline" href="' + GOOGLE_REDIRECT_PATH + '" data-nt-action="google-redirect">'
      + GOOGLE_MARK + '<span>Continue with Google</span></a>';
  }

  async function mountGoogle(container) {
    if (!container) return;
    if (!GOOGLE_CLIENT_ID) {
      renderGoogleFallback(container);
      return;
    }
    try {
      await loadScript(GIS_SRC, 8000);
      const gis = window.google && window.google.accounts && window.google.accounts.id;
      if (!gis) throw new Error('GIS unavailable');
      if (!gisInitialized) {
        gis.initialize({ client_id: GOOGLE_CLIENT_ID, callback: onGoogleCredential, ux_mode: 'popup', auto_select: false });
        gisInitialized = true;
      }
      if (!document.contains(container)) return;
      container.innerHTML = '';
      const width = Math.round(Math.max(200, Math.min(400, container.getBoundingClientRect().width || 320)));
      gis.renderButton(container, { type: 'standard', theme: 'outline', size: 'large', text: 'signin_with', shape: 'pill', logo_alignment: 'left', width });
    } catch {
      if (document.contains(container)) renderGoogleFallback(container);
    }
  }

  async function onGoogleCredential(response) {
    if (flow.busy || !response || !response.credential) return;
    flow.busy = true;
    setFormError('');
    announce('Signing you in with Google');
    try {
      const { ok, data } = await request('/api/auth/google', { method: 'POST', body: { credential: response.credential } });
      if (!ok) {
        setFormError(data.error || MSG.google);
        return;
      }
      saveSession(data);
      flow.newUser = data.newUser === true;
      flow.loggedInDuringFlow = true;
      notify();
      finishLogin();
    } finally {
      flow.busy = false;
    }
  }

  /* ── Cloudflare Turnstile (loaded on first focus of the input) ──── */

  function ensureTurnstile() {
    if (!TURNSTILE_SITE_KEY) return Promise.resolve();
    if (captcha.ready) return captcha.ready;
    captcha.failed = false;
    captcha.ready = loadScript(TURNSTILE_SRC, 10000)
      .then(() => {
        captcha.widgetId = window.turnstile.render(modal.captchaSlot, {
          sitekey: TURNSTILE_SITE_KEY,
          appearance: 'interaction-only',
          size: 'flexible',
          theme: 'light',
          callback: token => {
            captcha.token = token;
            captcha.waiters.splice(0).forEach(resolve => resolve(token));
          },
          'expired-callback': () => {
            captcha.token = '';
          },
          'error-callback': () => {
            captcha.token = '';
            captcha.waiters.splice(0).forEach(resolve => resolve(''));
            return true;
          }
        });
      })
      .catch(() => {
        captcha.failed = true;
        captcha.ready = null;
      });
    return captcha.ready;
  }

  async function getCaptchaToken() {
    await ensureTurnstile();
    if (captcha.failed || captcha.widgetId === null) return '';
    if (captcha.token) return captcha.token;
    return new Promise(resolve => {
      captcha.waiters.push(resolve);
      window.setTimeout(() => resolve(''), 20000);
    });
  }

  /** Tokens are single use: get a fresh one ready for the next request. */
  function resetCaptcha() {
    captcha.token = '';
    if (captcha.widgetId !== null && window.turnstile) {
      try {
        window.turnstile.reset(captcha.widgetId);
      } catch {
        // The next getCaptchaToken() waits for a new token anyway.
      }
    }
  }

  /* ── Logout ────────────────────────────────────────────────────── */

  async function logout() {
    for (const handler of Array.from(beforeLogoutHandlers)) {
      try {
        await Promise.race([Promise.resolve(handler()), new Promise(resolve => window.setTimeout(resolve, 4000))]);
      } catch (error) {
        console.error('NarayanAuth beforeLogout handler failed', error);
      }
    }
    clearSession();
    closeDrawer();
    notify();
    toast('You have been logged out');
  }

  /* ── /login.html ───────────────────────────────────────────────── */

  function isLoginPage() {
    return document.body.hasAttribute('data-nt-login-page');
  }

  function rememberReturnPath() {
    const path = isLoginPage()
      ? safeReturnPath(new URLSearchParams(window.location.search).get('returnTo') || '')
      : safeReturnPath(window.location.pathname + window.location.search + window.location.hash);
    try {
      if (path) sessionStorage.setItem(RETURN_KEY, path);
      else sessionStorage.removeItem(RETURN_KEY);
    } catch {
      // ignore
    }
  }

  function loginPageReturnPath() {
    let stored = null;
    try {
      stored = sessionStorage.getItem(RETURN_KEY);
      sessionStorage.removeItem(RETURN_KEY);
    } catch {
      // ignore
    }
    const fromQuery = new URLSearchParams(window.location.search).get('returnTo');
    return safeReturnPath(fromQuery || '') || safeReturnPath(stored || '') || '/index.html';
  }

  /** Google's redirect flow lands here with ?token= or ?error= (see OAuth2AuthenticationSuccessHandler). */
  function handleOAuthRedirect() {
    const params = new URLSearchParams(window.location.search);
    const token = params.get('token');
    const error = params.get('error');
    if (!token && !error) return false;

    params.delete('token');
    params.delete('error');
    const clean = window.location.pathname + (params.toString() ? '?' + params.toString() : '');
    history.replaceState(null, '', clean);

    if (error) {
      flow.oauthError = OAUTH_ERRORS[error] || MSG.google;
      return false;
    }
    const payload = decodeJwt(token);
    if (!payload || !payload.sub) {
      flow.oauthError = MSG.google;
      return false;
    }
    saveSession({ token, tokenType: 'Bearer', name: payload.name, email: payload.sub, role: payload.role });
    flashToastAfterRedirect('Welcome back, ' + firstName({ name: payload.name }));
    window.location.replace(loginPageReturnPath());
    return true;
  }

  function initLoginPage() {
    if (handleOAuthRedirect()) return;
    rememberReturnPath();
    if (currentUser()) {
      window.location.replace(loginPageReturnPath());
      return;
    }
    openLogin({ opener: document.querySelector('[data-nt-open-login]') });
  }

  /* ── Wiring ────────────────────────────────────────────────────── */

  document.addEventListener('click', event => {
    const accountButton = event.target.closest('[data-nt-account-btn]');
    if (accountButton) {
      event.preventDefault();
      if (isDrawerOpen()) closeDrawer();
      else openDrawer(accountButton);
      return;
    }
    const loginTrigger = event.target.closest('[data-nt-open-login]');
    if (loginTrigger) {
      event.preventDefault();
      if (currentUser()) openDrawer(loginTrigger);
      else openLogin({ opener: loginTrigger });
    }
  });

  // Another tab logged in or out.
  window.addEventListener('storage', event => {
    if (event.key === TOKEN_KEY || event.key === USER_KEY || event.key === null) notify();
  });

  function init() {
    dropExpiredSession();
    renderAccountButtons();
    showFlashToast();
    if (isLoginPage()) initLoginPage();
  }

  window.NarayanAuth = Object.freeze({
    currentUser,
    openLogin: options => openLogin(options || {}),
    requireLogin: options => requireLogin(options || {}),
    logout,
    onChange(callback) {
      listeners.add(callback);
      return () => listeners.delete(callback);
    },
    /** Runs (and awaits, up to 4 s) before the session is cleared, while the token still works. */
    beforeLogout(callback) {
      beforeLogoutHandlers.add(callback);
      return () => beforeLogoutHandlers.delete(callback);
    }
  });

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
