/* Connect - frontend (plain JavaScript, talks to the Spring Boot REST API + WebSocket) */
'use strict';

// Where the backend lives. Empty = the same server that served this page (localhost / Render).
// On a separate frontend host (Vercel) config.js holds the Render address.
const CFG = window.APP_CONFIG || {};
const SAME_ORIGIN = /^(localhost|127\.0\.0\.1)$|\.onrender\.com$/.test(location.hostname);
const BASE = (!CFG.apiBase || CFG.apiBase.includes('YOUR-APP-NAME') || SAME_ORIGIN) ? '' : CFG.apiBase.replace(/\/+$/, '');
const API = BASE + '/api';
let token = localStorage.getItem('token');
let me = null;          // logged-in user
let socket = null;      // WebSocket for real-time events
let chatWith = null;    // user object of the open conversation
let unreadChats = 0;
let currentView = 'feed';
let route = '';         // the address part after '#/', for example 'profile/123'
let feedTab = 'feed';   // 'feed' (following) or 'explore'
const typingFrom = new Map();   // userId -> timer, people who are typing to us right now

const $ = (sel) => document.querySelector(sel);
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/* ---------- light / dark theme ---------- */

function currentTheme() { return document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light'; }

function paintThemeButtons() {
  document.querySelectorAll('[data-theme-toggle]').forEach((b) =>
    b.replaceChildren(icon(currentTheme() === 'dark' ? 'sun' : 'moon')));
}

function applyTheme(theme) {
  document.documentElement.dataset.theme = theme;
  try { localStorage.setItem('theme', theme); } catch (e) { /* storage blocked */ }
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.content = theme === 'dark' ? '#0F1013' : '#F4F5F1';
  paintThemeButtons();
}

/* ---------- talking to a sleeping free server ---------- */

let activeRequests = 0;

/**
 * fetch() that copes with a free host that is still waking up: after 2.5 s a friendly banner appears,
 * and while the hosting proxy answers with its own "starting" page the request is quietly retried.
 */
async function fetchWithWake(url, options = {}) {
  const safeToRepeat = !options.method || options.method === 'GET';
  activeRequests += 1;
  const timer = setTimeout(() => $('#wake-banner').classList.remove('hidden'), 2500);
  try {
    for (let attempt = 0; ; attempt++) {
      let res;
      try {
        res = await fetch(url, options);
      } catch (e) {
        if (safeToRepeat && attempt < 6) { await sleep(4000); continue; }
        throw new Error('Cannot reach the server. Check your internet connection and try again.');
      }
      const type = res.headers.get('content-type') || '';
      const proxyPage = type.includes('text/html') && (res.ok || [502, 503, 504].includes(res.status));
      const proxyError = [502, 503, 504].includes(res.status) && !type.includes('application/json');
      if ((proxyPage || proxyError) && attempt < 12) { await sleep(4000); continue; }
      return res;
    }
  } finally {
    clearTimeout(timer);
    activeRequests -= 1;
    if (activeRequests === 0) $('#wake-banner').classList.add('hidden');
  }
}

/* ---------- images: smaller copies from the ImageKit CDN ---------- */

function optimized(url, width) {
  if (!url || !/^https:\/\/ik\.imagekit\.io\//.test(url) || url.includes('?')) return url;
  return url + '?tr=w-' + width + ',q-80';
}

function openLightbox(src) {
  $('#lightbox-img').src = src;
  $('#lightbox').classList.remove('hidden');
  // its own history entry, so the phone's Back button closes the picture
  history.pushState({ ...history.state, lightbox: true }, '');
}

function hideLightbox() {
  $('#lightbox').classList.add('hidden');
  $('#lightbox-img').removeAttribute('src');
}

function closeLightbox() {
  if ($('#lightbox').classList.contains('hidden')) return;
  hideLightbox();
  if (history.state && history.state.lightbox) history.back();
}

/* ---------- loading placeholders (skeletons) ---------- */

function skRow() {
  return h('div', { class: 'sk-row' }, h('span', { class: 'sk sk-circle' }),
    h('div', { class: 'sk-body' }, h('div', { class: 'sk sk-line', style: 'width:40%' }), h('div', { class: 'sk sk-line', style: 'width:75%' })));
}

function skPost() {
  return h('div', { class: 'post' }, h('span', { class: 'sk sk-circle' }),
    h('div', { class: 'sk-body' },
      h('div', { class: 'sk sk-line', style: 'width:30%' }), h('div', { class: 'sk sk-line', style: 'width:90%' }),
      h('div', { class: 'sk sk-line', style: 'width:65%' }), h('div', { class: 'sk sk-block' })));
}

/** Fills an empty list with shimmering placeholders; a list that already has content is left alone. */
function skeleton(box, kind, count) {
  if (box.children.length) return;
  box.replaceChildren(...Array.from({ length: count }, () => (kind === 'post' ? skPost() : skRow())));
}

/* ---------- small helpers ---------- */

// Builds DOM elements. Strings become text nodes, so user content can never inject HTML.
function h(tag, attrs, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs || {})) {
    if (key === 'class') node.className = value;
    else if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else if (value !== undefined && value !== null && value !== false) node.setAttribute(key, value);
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

const ICONS = {
  heart: '<path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z"/>',
  message: '<path d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z"/>',
  userPlus: '<path d="M16 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="8.5" cy="7" r="4"/><line x1="20" y1="8" x2="20" y2="14"/><line x1="23" y1="11" x2="17" y2="11"/>',
  send: '<line x1="22" y1="2" x2="11" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/>',
  trash: '<polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6"/><path d="M14 11v6"/><path d="M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2"/>',
  logout: '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/>',
  moon: '<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M4.93 19.07l1.41-1.41M17.66 6.34l1.41-1.41"/>',
  back: '<line x1="19" y1="12" x2="5" y2="12"/><polyline points="12 19 5 12 12 5"/>',
  camera: '<path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/><circle cx="12" cy="13" r="4"/>',
};

function icon(name) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('class', 'icon');
  svg.setAttribute('aria-hidden', 'true');
  svg.innerHTML = ICONS[name];
  return svg;
}

function timeAgo(iso) {
  const seconds = Math.floor((Date.now() - new Date(iso).getTime()) / 1000);
  if (seconds < 60) return 'just now';
  if (seconds < 3600) return Math.floor(seconds / 60) + ' min ago';
  if (seconds < 86400) return Math.floor(seconds / 3600) + ' h ago';
  return new Date(iso).toLocaleDateString();
}

function clock(iso) {
  return new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
}

function toast(text) {
  const t = h('div', { class: 'toast' }, text);
  $('#toasts').append(t);
  setTimeout(() => t.remove(), 4000);
}

async function api(path, method = 'GET', body) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (token) headers['Authorization'] = 'Bearer ' + token;
  const res = await fetchWithWake(API + path, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  if (res.status === 401 && token && !path.startsWith('/auth/')) {
    logout();
    throw new Error('Your session expired. Please log in again.');
  }
  let data = null;
  try { data = await res.json(); } catch (e) { /* empty body */ }
  if (!res.ok) throw new Error((data && data.message) || 'Request failed (' + res.status + ')');
  return data;
}

/** Like api(), but sends multipart form data (used for image upload). */
async function apiForm(path, form) {
  const res = await fetchWithWake(API + path, {
    method: 'POST',
    headers: token ? { Authorization: 'Bearer ' + token } : {},
    body: form,   // the browser sets the multipart boundary itself
  });
  if (res.status === 401 && token) {
    logout();
    throw new Error('Your session expired. Please log in again.');
  }
  let data = null;
  try { data = await res.json(); } catch (e) { /* empty body */ }
  if (!res.ok) throw new Error((data && data.message) || 'Upload failed (' + res.status + ')');
  return data;
}

/* ---------- avatars: a stable colour per username ---------- */

const AVATAR_COLORS = ['#2F55E8', '#B8264B', '#127A4C', '#A8480A', '#046B9E', '#6B32C9', '#8C2A6B', '#0E6B63'];

function colorFor(seed) {
  let hash = 0;
  for (const ch of String(seed || '')) hash = (hash * 31 + ch.charCodeAt(0)) >>> 0;
  return AVATAR_COLORS[hash % AVATAR_COLORS.length];
}

function avatarEl(seed, label, size, url) {
  const letter = String(label || seed || '?').charAt(0).toUpperCase();
  const el = h('span', { class: 'avatar' + (size ? ' ' + size : ''), style: 'background:' + colorFor(seed), 'aria-hidden': 'true' }, url ? null : letter);
  if (url) {
    const img = h('img', { src: optimized(url, size === 'xl' ? 300 : 140), alt: '', loading: 'lazy', decoding: 'async' });
    img.onerror = () => { img.remove(); el.textContent = letter; };   // fall back to the letter
    el.append(img);
  }
  return el;
}

function avatar(user, size) {
  return avatarEl(user.username, user.displayName || user.username, size, user.avatarUrl);
}

/* ---------- online / offline status ---------- */

function statusText(u) {
  if (u.online) return 'Online';
  if (u.lastSeen) return 'Last seen ' + timeAgo(u.lastSeen);
  return 'Offline';
}

/** Wraps an avatar with a small green (online) or grey (offline) dot that updates live. */
function withDot(u, av) {
  return h('span', { class: 'avatar-wrap' }, av,
    h('span', { class: 'dot' + (u.online ? ' online' : ''), 'data-presence': u.id, title: statusText(u) }));
}

function renderChatStatus() {
  const el = $('#chat-status');
  if (!el || !chatWith) return;
  el.textContent = statusText(chatWith);
  el.classList.toggle('online', !!chatWith.online);
}

function onPresence({ userId, online, lastSeen }) {
  document.querySelectorAll('.dot[data-presence="' + userId + '"]').forEach((d) => d.classList.toggle('online', online));
  if (chatWith && chatWith.id === userId) {
    chatWith.online = online;
    if (lastSeen) chatWith.lastSeen = lastSeen;
    renderChatStatus();
  }
}

function emptyState(title, text, action) {
  return h('div', { class: 'empty' }, h('b', {}, title), text ? h('span', {}, text) : null, action || null);
}

function renderMeCard() {
  $('#me-avatar').replaceChildren(avatar(me, 'sm'));
  $('#composer-avatar').replaceChildren(avatar(me));
  $('#me-name').textContent = me.displayName;
  $('#me-handle').textContent = '@' + me.username;
}

/* ---------- authentication ---------- */

function showAuth() {
  $('#app').classList.add('hidden');
  $('#auth').classList.remove('hidden');
}

function showTab(which) {
  const login = which === 'login';
  $('#login-form').classList.toggle('hidden', !login);
  $('#register-form').classList.toggle('hidden', login);
  $('#tab-login').classList.toggle('active', login);
  $('#tab-register').classList.toggle('active', !login);
  $('#auth-title').textContent = login ? 'Welcome back' : 'Create your account';
  $('#auth-sub').textContent = login ? 'Log in to see what your people are posting.' : 'Pick a username and verify your email to start posting.';
  $('#auth-error').textContent = '';
}

function finishAuth(res) {
  history.replaceState({ depth: 0 }, '', location.pathname);
  token = res.token;
  localStorage.setItem('token', token);
  me = res.user;
  $('#login-form').reset();
  $('#register-form').reset();
  toggleParentEmail();
  $('#otp-form').reset();
  showOtpStep(false);
  showTab('login');
  startApp();
}

async function handleAuth(path, form) {
  const data = Object.fromEntries(new FormData(form));
  try {
    finishAuth(await api(path, 'POST', data));
  } catch (e) {
    $('#auth-error').textContent = e.message;
  }
}

/* ---------- sign up with an email code (OTP) ---------- */

let pendingEmail = null;
let resendTimer = null;
let needsParent = false;

/** True when the chosen date of birth makes the person younger than 18. */
function isUnder18(dob) {
  if (!dob) return false;
  const [y, m, d] = dob.split('-').map(Number);
  return new Date(y + 18, m - 1, d) > new Date();
}

function toggleParentEmail() {
  const form = $('#register-form');
  const minor = isUnder18(form.elements.dob.value);
  $('#parent-email-field').classList.toggle('hidden', !minor);
  form.elements.parentEmail.required = minor;
  if (!minor) form.elements.parentEmail.value = '';
}

function startResendCountdown(seconds = 60) {
  clearInterval(resendTimer);
  const btn = $('#otp-resend');
  let left = seconds;
  btn.disabled = true;
  btn.textContent = 'Resend code (' + left + 's)';
  resendTimer = setInterval(() => {
    left -= 1;
    if (left <= 0) {
      clearInterval(resendTimer);
      btn.disabled = false;
      btn.textContent = 'Resend code';
    } else {
      btn.textContent = 'Resend code (' + left + 's)';
    }
  }, 1000);
}

function showOtpStep(on) {
  $('#auth-main').classList.toggle('hidden', on);
  $('#otp-form').classList.toggle('hidden', !on);
  $('#auth-error').textContent = '';
  if (on) {
    $('#auth-title').textContent = 'Verify your email';
    $('#auth-sub').textContent = 'Enter the 6-digit code we sent to ' + pendingEmail + '.';
    $('#otp-help').textContent = 'The code expires in 10 minutes. Check your spam folder if you cannot find it.';
    $('#parent-otp-field').classList.toggle('hidden', !needsParent);
    $('#otp-form').elements.parentOtp.required = needsParent;
    if (needsParent) $('#auth-sub').textContent += ' Ask your parent for the code sent to them.';
    startResendCountdown();
    $('#otp-form input[name="otp"]').focus();
  } else {
    clearInterval(resendTimer);
    showTab('register');
  }
}

async function requestSignupCode(form) {
  const data = Object.fromEntries(new FormData(form));
  const btn = form.querySelector('button[type="submit"]');
  btn.disabled = true;
  try {
    await api('/auth/signup/request', 'POST', data);
    pendingEmail = data.email.trim().toLowerCase();
    needsParent = isUnder18(data.dob);
    showOtpStep(true);
  } catch (e) {
    $('#auth-error').textContent = e.message;
  }
  btn.disabled = false;
}

async function verifySignupCode(form) {
  const otp = new FormData(form).get('otp').trim();
  const parentOtp = new FormData(form).get('parentOtp').trim();
  const btn = form.querySelector('button[type="submit"]');
  btn.disabled = true;
  try {
    finishAuth(await api('/auth/signup/verify', 'POST', { email: pendingEmail, otp, parentOtp }));
  } catch (e) {
    $('#auth-error').textContent = e.message;
  }
  btn.disabled = false;
}

async function resendSignupCode() {
  try {
    await api('/auth/signup/resend', 'POST', { email: pendingEmail });
    toast('A new code was sent.');
    $('#auth-error').textContent = '';
    startResendCountdown();
  } catch (e) {
    $('#auth-error').textContent = e.message;
  }
}

/* ---------- Continue with Google ---------- */

function loadScript(src) {
  return new Promise((resolve, reject) => {
    const s = document.createElement('script');
    s.src = src;
    s.async = true;
    s.onload = resolve;
    s.onerror = reject;
    document.head.append(s);
  });
}

async function setupGoogle() {
  try {
    const cfg = await api('/auth/config');
    if (!cfg.googleClientId) return;            // not configured: the button stays hidden
    await loadScript('https://accounts.google.com/gsi/client');
    google.accounts.id.initialize({
      client_id: cfg.googleClientId,
      callback: async (response) => {
        try {
          finishAuth(await api('/auth/google', 'POST', { credential: response.credential }));
        } catch (e) { $('#auth-error').textContent = e.message; }
      },
    });
    google.accounts.id.renderButton($('#google-btn'), {
      theme: 'outline', size: 'large', shape: 'pill', text: 'continue_with',
      width: Math.min(360, window.innerWidth - 40),
    });
    $('#google-box').classList.remove('hidden');
  } catch (e) { /* Google sign-in is optional */ }
}

function logout() {
  token = null;
  me = null;
  chatWith = null;
  localStorage.removeItem('token');
  typingFrom.clear();
  resetThread();
  $('#chat-panel').classList.remove('has-chat');
  document.body.classList.remove('in-thread');
  hideLightbox();
  history.replaceState({ depth: 0 }, '', location.pathname);
  if (socket) { socket.onclose = null; socket.close(); socket = null; }
  showAuth();
}

async function init() {
  $('#tab-login').onclick = () => showTab('login');
  $('#tab-register').onclick = () => showTab('register');
  $('#login-form').onsubmit = (e) => { e.preventDefault(); handleAuth('/auth/login', e.target); };
  $('#register-form').elements.dob.onchange = toggleParentEmail;
  $('#register-form').onsubmit = (e) => { e.preventDefault(); requestSignupCode(e.target); };
  $('#otp-form').onsubmit = (e) => { e.preventDefault(); verifySignupCode(e.target); };
  $('#otp-resend').onclick = resendSignupCode;
  $('#otp-back').onclick = () => showOtpStep(false);
  setupGoogle();
  $('#logout').onclick = logout;
  document.querySelectorAll('[data-theme-toggle]').forEach((b) => {
    b.onclick = () => applyTheme(currentTheme() === 'dark' ? 'light' : 'dark');
  });
  paintThemeButtons();
  $('#lightbox').onclick = closeLightbox;
  setupNavigation();
  setupChatInput();
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeLightbox(); });
  const postBox = $('#post-content');
  postBox.oninput = () => {
    postBox.style.height = 'auto';
    postBox.style.height = Math.min(postBox.scrollHeight, 260) + 'px';
    const count = $('#char-count');
    count.textContent = postBox.value.length + '/1000';
    count.classList.toggle('near', postBox.value.length > 900);
  };
  $('#photo-btn').onclick = () => $('#post-file').click();
  $('#post-file').onchange = onPhotoPicked;
  $('#image-remove').onclick = clearPhoto;
  $('#post-btn').onclick = createPost;
  $('#chat-form').onsubmit = sendChat;
  let timer;
  $('#search-input').oninput = (e) => {
    clearTimeout(timer);
    timer = setTimeout(() => searchPeople(e.target.value), 300);
  };

  if (token) {
    try {
      me = await api('/users/me');
      startApp();
      return;
    } catch (e) { /* fall through to login */ }
  }
  showAuth();
}

function startApp() {
  $('#auth').classList.add('hidden');
  $('#app').classList.remove('hidden');
  renderMeCard();
  setupNotificationPermission();
  connectSocket();
  refreshNotifBadge();
  history.replaceState({ depth: 0 }, '', location.hash || '#/feed');
  render();
}

/* ---------- navigation ---------- */
// Every screen has its own address (#/feed, #/chat/ID, #/profile/ID/followers ...), so the phone's
// Back button and browser gestures move between screens inside the app instead of leaving it.

function go(path, replace) {
  if (path === route && !replace) { window.scrollTo(0, 0); render(); return; }
  const depth = (history.state && history.state.depth) || 0;
  history[replace ? 'replaceState' : 'pushState']({ depth: replace ? depth : depth + 1 }, '', '#/' + path);
  render();
}

/** In-app back arrow: same as the phone's Back button, with a fallback when there is no history. */
function goBack(fallback) {
  if (history.state && history.state.depth > 0) history.back();
  else go(fallback || 'feed', true);
}

function show(view, arg) {
  go(arg && !(view === 'profile' && me && arg === me.id) ? view + '/' + arg : view);
}

function setupNavigation() {
  document.querySelectorAll('[data-view]').forEach((b) => (b.onclick = () => go(b.dataset.view === 'feed' ? feedTab : b.dataset.view)));
  document.querySelectorAll('[data-feed]').forEach((b) => (b.onclick = () => go(b.dataset.feed)));
  document.querySelectorAll('[data-follows]').forEach((b) =>
    (b.onclick = () => go('profile/' + route.split('/')[1] + '/' + b.dataset.follows, true)));
  document.querySelectorAll('[data-back]').forEach((b) => {
    b.replaceChildren(icon('back'));
    b.onclick = () => goBack(route.split('/')[2] ? 'profile/' + route.split('/')[1] : 'feed');
  });
  $('#chat-back').onclick = () => goBack('chat');
  window.addEventListener('popstate', () => {
    if (!me) return;
    hideLightbox();
    if (location.hash.replace(/^#\/?/, '') !== route) render();
  });
}

/** Draws the screen that matches the current address. */
function render() {
  if (!me) return;
  route = location.hash.replace(/^#\/?/, '') || 'feed';
  const [page, id, sub] = route.split('/');
  let view = ['feed', 'explore', 'people', 'chat', 'notifications', 'profile'].includes(page) ? page : 'feed';
  if (view === 'explore' || view === 'feed') { feedTab = view; view = 'feed'; }
  if (view === 'profile' && (sub === 'followers' || sub === 'following')) view = 'follows';
  currentView = view;
  document.body.dataset.screen = view;
  document.querySelectorAll('.view').forEach((v) => v.classList.add('hidden'));
  $('#view-' + view).classList.remove('hidden');
  const navView = view === 'follows' ? 'profile' : view;
  const ownProfile = navView !== 'profile' || !id || id === me.id;
  document.querySelectorAll('[data-view]').forEach((b) =>
    b.classList.toggle('active', b.dataset.view === navView && ownProfile));
  document.querySelectorAll('[data-feed]').forEach((b) => b.classList.toggle('active', b.dataset.feed === feedTab));
  if (!(view === 'chat' && id)) leaveThread();
  window.scrollTo(0, 0);

  if (view === 'feed') loadFeed();
  if (view === 'people') { $('#search-input').value = ''; searchPeople(''); }
  if (view === 'chat') {
    unreadChats = 0;
    updateChatBadge();
    if (id) loadThread(id); else loadConversations();
  }
  if (view === 'notifications') loadNotifications();
  if (view === 'profile') loadProfile(id || me.id);
  if (view === 'follows') loadFollows(id, sub);
}

/* ---------- posts ---------- */

let selectedPhoto = null;   // the (resized) image file chosen from the device

/** Shrinks big phone photos (often 5 MB+) before upload so posting is fast on mobile data. */
function resizeImage(file, maxSide = 1600, quality = 0.85) {
  return new Promise((resolve) => {
    if (!file.type.startsWith('image/') || file.type === 'image/gif') return resolve(file);
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(url);
      const scale = Math.min(1, maxSide / Math.max(img.width, img.height));
      if (scale === 1 && file.size < 1.5 * 1024 * 1024) return resolve(file);
      const canvas = document.createElement('canvas');
      canvas.width = Math.round(img.width * scale);
      canvas.height = Math.round(img.height * scale);
      canvas.getContext('2d').drawImage(img, 0, 0, canvas.width, canvas.height);
      canvas.toBlob((blob) => resolve(blob ? new File([blob], 'photo.jpg', { type: 'image/jpeg' }) : file),
        'image/jpeg', quality);
    };
    img.onerror = () => { URL.revokeObjectURL(url); resolve(file); };
    img.src = url;
  });
}

/** Centre-crops an image to exactly width x height (used for profile pictures and banners). */
function cropImage(file, width, height, quality = 0.88) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(url);
      const scale = Math.max(width / img.width, height / img.height);
      const w = img.width * scale, hgt = img.height * scale;
      const canvas = document.createElement('canvas');
      canvas.width = width;
      canvas.height = height;
      canvas.getContext('2d').drawImage(img, (width - w) / 2, (height - hgt) / 2, w, hgt);
      canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error('Could not process the image.'))),
        'image/jpeg', quality);
    };
    img.onerror = () => { URL.revokeObjectURL(url); reject(new Error('Could not read that image.')); };
    img.src = url;
  });
}

async function onPhotoPicked(e) {
  const file = e.target.files[0];
  if (!file) return;
  if (!file.type.startsWith('image/')) { e.target.value = ''; return toast('Please choose an image file.'); }
  selectedPhoto = await resizeImage(file);
  const preview = $('#image-preview-img');
  if (preview.src) URL.revokeObjectURL(preview.src);
  preview.src = URL.createObjectURL(selectedPhoto);
  $('#image-preview').classList.remove('hidden');
}

function clearPhoto() {
  selectedPhoto = null;
  $('#post-file').value = '';
  const preview = $('#image-preview-img');
  if (preview.src) URL.revokeObjectURL(preview.src);
  preview.removeAttribute('src');
  $('#image-preview').classList.add('hidden');
}

async function createPost() {
  const content = $('#post-content').value.trim();
  if (!content && !selectedPhoto) return toast('Write something or add a photo first.');
  const btn = $('#post-btn');
  btn.disabled = true;
  btn.textContent = selectedPhoto ? 'Uploading...' : 'Posting...';
  try {
    if (selectedPhoto) {
      const form = new FormData();
      form.append('content', content);
      form.append('image', selectedPhoto, selectedPhoto.name || 'photo.jpg');
      await apiForm('/posts/with-image', form);
    } else {
      await api('/posts', 'POST', { content });
    }
    $('#post-content').value = '';
    $('#post-content').dispatchEvent(new Event('input'));
    clearPhoto();
    loadFeed();
  } catch (e) { toast(e.message); }
  btn.disabled = false;
  btn.textContent = 'Post';
}

let feedSeq = 0;
let shownFeed = '';

async function loadFeed() {
  const box = $('#feed-list');
  const tab = feedTab;
  const seq = ++feedSeq;
  if (shownFeed !== tab) { box.replaceChildren(); shownFeed = tab; }
  skeleton(box, 'post', 3);
  try {
    const posts = await api('/posts/' + tab);
    if (seq !== feedSeq) return;
    renderPosts(box, posts, tab === 'feed'
      ? emptyState('Your feed is quiet', 'Follow people to see their posts here.',
        h('button', { class: 'btn sm', type: 'button', onclick: () => go('people') }, 'Find people'))
      : emptyState('No posts yet', 'Write the first one above.'));
  } catch (e) { toast(e.message); }
}

function renderPosts(container, posts, emptyNode) {
  container.replaceChildren();
  if (!posts.length) container.append(emptyNode);
  posts.forEach((p) => container.append(postCard(p)));
}

function postCard(post) {
  const row = h('article', { class: 'post' });
  const likeBtn = h('button', { class: 'act like', type: 'button', 'aria-label': 'Like' });
  const commentBtn = h('button', { class: 'act', type: 'button', 'aria-label': 'Show comments' });
  const commentsBox = h('div', { class: 'comments hidden' });

  function paint() {
    likeBtn.replaceChildren(icon('heart'), h('span', {}, post.likeCount));
    likeBtn.classList.toggle('liked', post.likedByMe);
    likeBtn.setAttribute('aria-pressed', String(post.likedByMe));
    commentBtn.replaceChildren(icon('message'), h('span', {}, post.commentCount));
  }
  paint();

  likeBtn.onclick = async () => {
    const wasLiked = post.likedByMe;
    try {
      post = await api('/posts/' + post.id + '/like', 'POST');
      paint();
      if (post.likedByMe && !wasLiked) {
        likeBtn.classList.add('pop');
        setTimeout(() => likeBtn.classList.remove('pop'), 400);
      }
    } catch (e) { toast(e.message); }
  };

  async function loadComments() {
    const list = await api('/posts/' + post.id + '/comments');
    commentsBox.replaceChildren(
      ...list.map((c) => h('div', { class: 'comment' },
        avatarEl(c.authorUsername, c.authorUsername, 'xs'),
        h('div', {}, h('b', {}, c.authorUsername), c.text))),
      commentForm());
  }

  function commentForm() {
    const input = h('input', { placeholder: 'Write a comment', maxlength: '500', 'aria-label': 'Write a comment' });
    const form = h('form', { class: 'comment-form' }, input, h('button', { class: 'btn sm', type: 'submit' }, 'Reply'));
    form.onsubmit = async (e) => {
      e.preventDefault();
      const text = input.value.trim();
      if (!text) return;
      try {
        await api('/posts/' + post.id + '/comments', 'POST', { text });
        post.commentCount += 1;
        paint();
        await loadComments();
      } catch (err) { toast(err.message); }
    };
    return form;
  }

  commentBtn.onclick = async () => {
    const opening = commentsBox.classList.contains('hidden');
    commentsBox.classList.toggle('hidden');
    if (opening) { try { await loadComments(); } catch (e) { toast(e.message); } }
  };

  const deleteBtn = post.authorId === me.id
    ? h('button', { class: 'act trash', type: 'button', 'aria-label': 'Delete post', onclick: async () => {
        if (!confirm('Delete this post?')) return;
        try { await api('/posts/' + post.id, 'DELETE'); row.remove(); }
        catch (e) { toast(e.message); }
      } }, icon('trash'))
    : null;

  row.append(
    h('button', { class: 'who', style: 'flex:none;align-self:flex-start', 'aria-label': 'Open profile', onclick: () => show('profile', post.authorId) },
      avatarEl(post.authorUsername, post.authorUsername, null, post.authorAvatarUrl)),
    h('div', { class: 'post-main' },
      h('div', { class: 'post-head' },
        h('button', { class: 'post-name', onclick: () => show('profile', post.authorId) }, post.authorUsername),
        h('span', { class: 'post-time' }, timeAgo(post.createdAt))),
      post.content ? h('p', { class: 'post-text' }, post.content) : null,
      post.imageUrl ? h('img', { class: 'post-img zoomable', src: optimized(post.imageUrl, 900), alt: 'Image in post', loading: 'lazy', decoding: 'async', onclick: () => openLightbox(post.imageUrl) }) : null,
      h('div', { class: 'post-actions' }, likeBtn, commentBtn, deleteBtn),
      commentsBox));
  return row;
}

/* ---------- people, profiles, follow ---------- */

let peopleSeq = 0;

async function searchPeople(q) {
  const box = $('#people-list');
  skeleton(box, 'row', 4);
  const term = q.trim();
  const seq = ++peopleSeq;
  try {
    // empty search box -> everyone who has signed up; otherwise filter by the search text
    const users = (term ? await api('/users/search?q=' + encodeURIComponent(term)) : await api('/users'))
      .filter((u) => u.id !== me.id);
    if (seq !== peopleSeq) return;   // a newer search is already running
    box.replaceChildren();
    if (!users.length) {
      box.append(term
        ? emptyState('No one matches "' + term + '"', 'Check the spelling or try a username.')
        : emptyState('No one else has joined yet', 'When friends sign up they will show up here.'));
    }
    users.forEach((u) => box.append(personCard(u)));
  } catch (e) { toast(e.message); }
}

function followButton(user, onChange, small) {
  const following = user.followedByMe;
  const btn = h('button', { class: 'btn' + (small ? ' sm' : '') + (following ? ' ghost' : ''), type: 'button' },
    following ? 'Following' : 'Follow');
  btn.onclick = async () => {
    btn.disabled = true;
    try {
      onChange(await api('/users/' + user.id + '/follow', following ? 'DELETE' : 'POST'));
    } catch (e) { btn.disabled = false; toast(e.message); }
  };
  return btn;
}

function personCard(user) {
  const row = h('div', { class: 'person' });
  function paint(u) {
    user = u;
    row.replaceChildren(
      h('button', { class: 'who', type: 'button', onclick: () => show('profile', u.id) },
        withDot(u, avatar(u, 'lg')),
        h('span', { class: 'who-text' },
          h('b', {}, u.displayName),
          h('span', { class: 'muted small' }, '@' + u.username),
          u.bio ? h('span', { class: 'small' }, u.bio) : null)),
      u.id === me.id ? '' : h('div', { class: 'row-actions' },
        h('button', { class: 'icon-btn', type: 'button', title: 'Message', 'aria-label': 'Message ' + u.displayName, onclick: () => openChat(u) }, icon('message')),
        followButton(u, paint, true)));
  }
  paint(user);
  return row;
}

let followsSeq = 0;

async function loadFollows(id, kind) {
  const box = $('#follows-list');
  const seq = ++followsSeq;
  box.replaceChildren();
  skeleton(box, 'row', 3);
  $('#follows-title').textContent = kind === 'followers' ? 'Followers' : 'Following';
  document.querySelectorAll('[data-follows]').forEach((b) => b.classList.toggle('active', b.dataset.follows === kind));
  try {
    const list = await api('/users/' + id + '/' + kind);
    if (seq !== followsSeq) return;
    box.replaceChildren(...list.map(personCard));
    if (!list.length) {
      box.append(kind === 'followers'
        ? emptyState('No followers yet', 'People who follow this account will appear here.')
        : emptyState('Not following anyone yet', 'Accounts followed will appear here.'));
    }
  } catch (e) { box.replaceChildren(); toast(e.message); }
}

let profileSeq = 0;

async function loadProfile(id) {
  const box = $('#profile-box');
  const postsBox = $('#profile-posts');
  const seq = ++profileSeq;
  box.replaceChildren();
  postsBox.replaceChildren();
  $('.profile-head').classList.toggle('show', id !== me.id);
  let editing = false;
  try {
    const user = await api('/users/' + id);
    if (seq !== profileSeq) return;
    const isMe = user.id === me.id;
    const card = h('div', { class: 'panel profile' });

    function paint(u) {
      const actions = h('div', { class: 'profile-actions' });
      if (isMe) {
        actions.append(
          h('button', { class: 'btn sm', type: 'button', onclick: () => { editing = !editing; paint(u); } }, editing ? 'Done' : 'Edit profile'),
          h('button', { class: 'btn ghost sm', type: 'button', onclick: logout }, icon('logout'), 'Log out'));
      } else {
        actions.append(h('button', { class: 'icon-btn', type: 'button', title: 'Message', 'aria-label': 'Message ' + u.displayName, onclick: () => openChat(u) }, icon('message')));
        actions.append(followButton(u, paint));
      }
      const band = h('div', { class: 'band' });
      if (u.bannerUrl) band.append(h('img', { class: 'band-img', src: optimized(u.bannerUrl, 1300), alt: 'Profile banner', onclick: () => openLightbox(u.bannerUrl) }));
      const av = isMe ? avatar(u, 'xl') : withDot(u, avatar(u, 'xl'));
      if (u.avatarUrl) av.addEventListener('click', () => openLightbox(u.avatarUrl));
      const stat = (kind, n, label) => h('button', { type: 'button', onclick: () => go('profile/' + u.id + '/' + kind) }, h('b', {}, n), ' ' + label);
      card.replaceChildren(
        band,
        h('div', { class: 'profile-body' },
          h('div', { class: 'profile-top' }, h('div', { class: 'avatar-edit' }, av), actions),
          h('h2', { class: 'profile-name' }, u.displayName),
          h('div', { class: 'muted' }, '@' + u.username),
          u.bio
            ? h('p', { class: 'profile-bio' }, u.bio)
            : h('p', { class: 'profile-bio muted' }, isMe ? 'Add a short bio from Edit profile.' : 'No bio yet.'),
          h('div', { class: 'stats' },
            stat('followers', u.followers, u.followers === 1 ? 'follower' : 'followers'),
            stat('following', u.following, 'following')),
          isMe && editing ? h('div', { class: 'editor' },
            photoRow('Profile photo', 'avatar', u.avatarUrl),
            photoRow('Banner', 'banner', u.bannerUrl),
            editForm(u)) : null));
    }

    function photoRow(label, kind, url) {
      return h('div', { class: 'photo-row' }, h('b', {}, label),
        pickButton(url ? 'Change' : 'Upload', (file) => uploadProfileImage(kind, file)),
        url ? h('button', { class: 'btn ghost sm danger', type: 'button', onclick: () => removeProfileImage(kind) }, icon('trash'), 'Delete') : null);
    }

    /** A button that opens the device's photo picker (gallery or camera on phones). */
    function pickButton(label, onFile, cls) {
      const input = h('input', { type: 'file', accept: 'image/*', class: 'hidden', 'aria-label': label });
      const btn = h('button', { class: cls || 'btn ghost sm', type: 'button', title: label, 'aria-label': label,
        onclick: () => input.click() }, cls ? icon('camera') : label);
      input.onchange = () => { const f = input.files[0]; input.value = ''; if (f) onFile(f); };
      return h('span', { class: 'pick' }, btn, input);
    }

    async function uploadProfileImage(kind, file) {
      if (!file.type.startsWith('image/')) return toast('Please choose an image file.');
      try {
        toast(kind === 'avatar' ? 'Uploading profile photo...' : 'Uploading banner...');
        const img = kind === 'avatar' ? await cropImage(file, 512, 512) : await cropImage(file, 1500, 500);
        const form = new FormData();
        form.append('image', img, 'image.jpg');
        me = await apiForm('/users/me/' + kind, form);
        renderMeCard();
        toast(kind === 'avatar' ? 'Profile photo updated.' : 'Banner updated.');
        paint(me);
      } catch (err) { toast(err.message); }
    }

    async function removeProfileImage(kind) {
      const what = kind === 'avatar' ? 'profile photo' : 'banner';
      if (!confirm('Delete your ' + what + '?')) return;
      try {
        me = await api('/users/me/' + kind, 'DELETE');
        renderMeCard();
        toast(kind === 'avatar' ? 'Profile photo deleted.' : 'Banner deleted.');
        paint(me);
      } catch (err) { toast(err.message); }
    }

    function editForm(u) {
      const name = h('input', { value: u.displayName, maxlength: '60', placeholder: 'Display name', 'aria-label': 'Display name' });
      const bio = h('textarea', { rows: '3', maxlength: '300', placeholder: 'Write a short bio', 'aria-label': 'Bio' }, u.bio || '');
      const form = h('form', { class: 'edit-form' }, name, bio, h('button', { class: 'btn sm', type: 'submit' }, 'Save changes'));
      form.onsubmit = async (e) => {
        e.preventDefault();
        try {
          me = await api('/users/me', 'PUT', { displayName: name.value, bio: bio.value });
          renderMeCard();
          toast('Profile saved.');
          paint(me);
        } catch (err) { toast(err.message); }
      };
      return form;
    }

    paint(user);
    box.append(card);
    if (isMe) {
      box.append(h('nav', { class: 'legal-links', 'aria-label': 'Help and policies' },
        [['/privacy-policy', 'Privacy Policy'], ['/terms', 'Terms & Conditions'], ['/community-guidelines', 'Community Guidelines'], ['/contact', 'Contact / Grievance'], ['/delete-account', 'Account Deletion']].map(([href, label]) => h('a', { href }, label))));
    }

    const posts = await api('/users/' + id + '/posts');
    if (seq !== profileSeq) return;
    renderPosts(postsBox, posts, emptyState(isMe ? 'You have not posted yet' : 'No posts yet', isMe ? 'Your posts will show up here.' : null));
  } catch (e) { toast(e.message); }
}

/* ---------- chat ---------- */

let conversationSeq = 0;

async function loadConversations() {
  const box = $('#conversation-list');
  const seq = ++conversationSeq;
  skeleton(box, 'row', 3);
  try {
    const list = await api('/chat/conversations');
    if (seq !== conversationSeq) return;
    box.replaceChildren();
    if (!list.length) box.append(emptyState('No conversations', 'Message someone from the People tab or their profile.'));
    list.forEach((c) => {
      const typing = typingFrom.has(c.user.id);
      box.append(h('button', { class: 'conv' + (chatWith && chatWith.id === c.user.id ? ' active' : ''), type: 'button', 'data-conv': c.user.id, onclick: () => openChat(c.user) },
        withDot(c.user, avatar(c.user, 'lg')),
        h('span', { class: 'conv-text' },
          h('span', { class: 'conv-top' }, h('b', {}, c.user.displayName), h('span', { class: 'muted' }, timeAgo(c.lastAt))),
          h('span', { class: 'last' + (typing ? ' is-typing' : ''), 'data-last': c.lastMessage }, typing ? 'typing...' : c.lastMessage))));
    });
  } catch (e) { toast(e.message); }
}

function resetThread() {
  chatWith = null;
  $('#chat-header').replaceChildren();
  $('#chat-messages').replaceChildren();
  $('#chat-messages').classList.add('hidden');
  $('#chat-form').classList.add('hidden');
  $('#typing').classList.add('hidden');
  $('#chat-input').value = '';
  $('#chat-empty').classList.remove('hidden');
}

function leaveThread() {
  stopTyping();
  $('#chat-panel').classList.remove('has-chat');
  document.body.classList.remove('in-thread');
  if (chatWith) resetThread();
}

/** Opens a conversation (from a profile, the people list, an alert or the conversation list). */
function openChat(user) {
  // switching between conversations on a wide screen does not pile up history entries
  go('chat/' + user.id, route.startsWith('chat/'));
}

async function loadThread(userId) {
  if (chatWith && chatWith.id !== userId) { stopTyping(); resetThread(); }
  $('#chat-panel').classList.add('has-chat');
  document.body.classList.add('in-thread');
  $('#chat-empty').classList.add('hidden');
  $('#chat-messages').classList.remove('hidden');
  $('#chat-form').classList.remove('hidden');
  try {
    const [user, msgs] = await Promise.all([api('/users/' + userId), api('/chat/' + userId)]);
    if (route !== 'chat/' + userId) return;   // the user already moved elsewhere
    chatWith = user;
    $('#chat-header').replaceChildren(
      withDot(user, avatar(user, 'sm')),
      h('div', {}, h('b', {}, user.displayName), h('span', { id: 'chat-status', class: 'status small' })));
    renderChatStatus();
    $('#chat-messages').replaceChildren();
    msgs.forEach(addBubble);
    paintSeen();
    paintTyping();
    scrollChat();
    loadConversations();
    markSeen();
    api('/notifications/read-chat/' + userId, 'POST').then((r) => setNotifBadge(r.count)).catch(() => {});
    // on phones the keyboard opens only when the user taps the box
    if (matchMedia('(pointer: fine)').matches) $('#chat-input').focus();
  } catch (e) { toast(e.message); }
}

/* ----- seen ticks ----- */

function addBubble(m) {
  const box = $('#chat-messages');
  if (m.id && box.querySelector('[data-id="' + m.id + '"]')) return;
  const mine = m.senderId === me.id;
  box.append(h('div', { class: 'bubble ' + (mine ? 'mine' : 'theirs'), 'data-id': m.id, 'data-seen': mine && m.readAt ? '1' : null },
    m.text, h('span', { class: 'time' }, clock(m.createdAt), mine ? h('span', { class: 'ticks' }) : null)));
}

/** One tick = sent, two ticks = seen. "Seen" is written under the newest seen message. */
function paintSeen() {
  const box = $('#chat-messages');
  box.querySelectorAll('.seen-label').forEach((l) => l.remove());
  box.querySelectorAll('.bubble.mine').forEach((b) => {
    const ticks = b.querySelector('.ticks');
    ticks.textContent = b.dataset.seen ? '\u2713\u2713' : '\u2713';
    ticks.title = b.dataset.seen ? 'Seen' : 'Sent';
  });
  const last = box.lastElementChild;
  if (last && last.classList.contains('mine') && last.dataset.seen) box.append(h('span', { class: 'seen-label' }, 'Seen'));
}

/** Tells the sender their messages were seen (only while the chat is really on screen). */
function markSeen() {
  if (!chatWith || document.visibilityState !== 'visible') return;
  api('/chat/' + chatWith.id + '/read', 'POST').catch(() => {});
}

function onSeen({ byUserId }) {
  if (!chatWith || chatWith.id !== byUserId) return;
  $('#chat-messages').querySelectorAll('.bubble.mine').forEach((b) => (b.dataset.seen = '1'));
  paintSeen();
  scrollChatIfNear();
}

/* ----- typing indicator ----- */

let typingSentAt = 0;
let typingSentTo = null;
let idleTimer = null;

function sendTyping(to, typing) {
  if (socket && socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'typing', to, typing }));
}

function stopTyping() {
  clearTimeout(idleTimer);
  if (typingSentTo) sendTyping(typingSentTo, false);
  typingSentTo = null;
  typingSentAt = 0;
}

function onTypingInput() {
  if (!chatWith) return;
  if (!$('#chat-input').value.trim()) return stopTyping();
  if (Date.now() - typingSentAt > 2000) {     // at most one event every 2 seconds
    typingSentAt = Date.now();
    typingSentTo = chatWith.id;
    sendTyping(chatWith.id, true);
  }
  clearTimeout(idleTimer);
  idleTimer = setTimeout(stopTyping, 3000);
}

function paintTyping() {
  const on = !!chatWith && typingFrom.has(chatWith.id);
  $('#typing').classList.toggle('hidden', !on);
  if (on) $('#typing span').textContent = chatWith.displayName + ' is typing';
}

function onTyping({ from, typing }) {
  clearTimeout(typingFrom.get(from));
  if (typing) typingFrom.set(from, setTimeout(() => onTyping({ from, typing: false }), 4000));
  else typingFrom.delete(from);
  paintTyping();
  scrollChatIfNear();
  const last = document.querySelector('[data-conv="' + from + '"] .last');
  if (last) {
    last.textContent = typing ? 'typing...' : last.dataset.last;
    last.classList.toggle('is-typing', typing);
  }
}

/* ----- sending, and keeping the phone keyboard open ----- */

function scrollChat() {
  const box = $('#chat-messages');
  box.scrollTop = box.scrollHeight;
}

function scrollChatIfNear() {
  const box = $('#chat-messages');
  if (box.scrollHeight - box.scrollTop - box.clientHeight < 120) scrollChat();
}

function setupChatInput() {
  const input = $('#chat-input');
  input.addEventListener('input', onTypingInput);
  input.addEventListener('blur', stopTyping);
  // Tapping Send must not take focus away from the text box, otherwise the keyboard closes.
  const send = document.querySelector('.send');
  ['pointerdown', 'mousedown'].forEach((type) => send.addEventListener(type, (e) => e.preventDefault()));

  // Fit the open conversation into the part of the screen the keyboard does not cover.
  const vv = window.visualViewport;
  if (vv) {
    const fit = () => {
      document.documentElement.style.setProperty('--vv-height', vv.height + 'px');
      document.documentElement.style.setProperty('--vv-top', vv.offsetTop + 'px');
      if (document.activeElement === input) scrollChat();
    };
    vv.addEventListener('resize', fit);
    vv.addEventListener('scroll', fit);
    fit();
  }
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState !== 'visible' || !me) return stopTyping();
    connectSocket();
    markSeen();
  });
}

async function sendChat(e) {
  e.preventDefault();
  const input = $('#chat-input');
  const text = input.value.trim();
  if (!text || !chatWith) return;
  const to = chatWith.id;
  input.value = '';
  input.focus();
  stopTyping();
  try {
    const msg = await api('/chat/' + to, 'POST', { text });
    if (chatWith && chatWith.id === to) {
      addBubble(msg);
      paintSeen();
      scrollChat();
    }
    loadConversations();
  } catch (err) {
    if (chatWith && chatWith.id === to && !input.value) input.value = text;
    toast(err.message);
  }
}

function updateChatBadge() {
  const b = $('#chat-badge');
  b.textContent = unreadChats;
  b.classList.toggle('hidden', unreadChats === 0);
}

/* ---------- notifications ---------- */

async function refreshNotifBadge() {
  try {
    const { count } = await api('/notifications/unread-count');
    setNotifBadge(count);
  } catch (e) { /* ignore */ }
}

function setNotifBadge(count) {
  const b = $('#notif-badge');
  b.textContent = count;
  b.classList.toggle('hidden', !count);
}

const NOTIF_KIND = {
  LIKE: { cls: 'like', icon: 'heart' },
  COMMENT: { cls: 'comment', icon: 'message' },
  FOLLOW: { cls: 'follow', icon: 'userPlus' },
  MESSAGE: { cls: 'message', icon: 'send' },
};

async function loadNotifications() {
  const box = $('#notif-list');
  skeleton(box, 'row', 3);
  try {
    const list = await api('/notifications');
    box.replaceChildren();
    if (!list.length) box.append(emptyState('Nothing new', 'Likes, comments, follows and messages will show up here.'));
    list.forEach((n) => {
      const kind = NOTIF_KIND[n.type] || NOTIF_KIND.COMMENT;
      box.append(h('div', { class: 'notif' + (n.seen ? '' : ' unseen') },
        h('span', { class: 'notif-icon ' + kind.cls }, icon(kind.icon)),
        h('div', { class: 'notif-text' },
          h('button', { class: 'name', type: 'button', onclick: () => show('profile', n.actorId) }, '@' + n.actorUsername),
          ' ' + n.text,
          h('span', { class: 'when' }, timeAgo(n.createdAt))),
        n.type === 'MESSAGE'
          ? h('button', { class: 'btn ghost sm', type: 'button', onclick: () => openChatWith(n.actorId) }, 'Reply')
          : null));
    });
    await api('/notifications/read', 'POST');
    setNotifBadge(0);
  } catch (e) { toast(e.message); }
}

/* ---------- browser notifications ---------- */

function setupNotificationPermission() {
  if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js').catch(() => {});
  const banner = $('#perm-banner');
  // ask first: only show the banner while the user has neither allowed nor blocked
  if (!('Notification' in window) || Notification.permission !== 'default') return;
  banner.classList.remove('hidden');
  $('#perm-allow').onclick = async () => {
    const result = await Notification.requestPermission();
    banner.classList.add('hidden');
    if (result === 'granted') {
      toast('Notifications are on.');
      showSystemNotification('Connect', 'Notifications are on. You will be alerted here.', 'welcome', true);
    }
  };
  $('#perm-later').onclick = () => banner.classList.add('hidden');
}

async function showSystemNotification(title, body, tag, force) {
  if (!('Notification' in window) || Notification.permission !== 'granted') return;
  // when you are looking at the page, the in-app toast is enough
  if (!force && document.visibilityState === 'visible' && document.hasFocus()) return;
  try {
    const reg = 'serviceWorker' in navigator ? await navigator.serviceWorker.getRegistration() : null;
    if (reg) { await reg.showNotification(title, { body, tag, icon: '/img/icon-192.png' }); return; }
  } catch (e) { /* fall back below */ }
  try { new Notification(title, { body, tag }); } catch (e) { /* ignore */ }
}

async function openChatWith(userId) {
  try { openChat(await api('/users/' + userId)); } catch (e) { toast(e.message); }
}

/* ---------- real-time (WebSocket) ---------- */

function connectSocket() {
  if (socket || !token) return;
  const wsBase = BASE ? BASE.replace(/^http/, 'ws') : (location.protocol === 'https:' ? 'wss' : 'ws') + '://' + location.host;
  socket = new WebSocket(wsBase + '/ws?token=' + encodeURIComponent(token));

  socket.onmessage = (event) => {
    let msg;
    try { msg = JSON.parse(event.data); } catch (e) { return; }
    if (msg.type === 'notification') onLiveNotification(msg.data);
    if (msg.type === 'message') onLiveMessage(msg.data);
    if (msg.type === 'presence') onPresence(msg.data);
    if (msg.type === 'typing') onTyping(msg.data);
    if (msg.type === 'seen') onSeen(msg.data);
  };

  // after a dropped connection (common on phones) fetch anything that was missed
  socket.onopen = async () => {
    if (!chatWith) return;
    const id = chatWith.id;
    try {
      const msgs = await api('/chat/' + id);
      if (!chatWith || chatWith.id !== id) return;
      $('#chat-messages').replaceChildren();
      msgs.forEach(addBubble);
      paintSeen();
      scrollChat();
      markSeen();
    } catch (e) { /* the next event will catch up */ }
  };

  socket.onclose = () => {
    socket = null;
    if (token) setTimeout(connectSocket, 3000);   // reconnect while logged in
  };
}

function onLiveNotification(n) {
  const reading = n.type === 'MESSAGE' && currentView === 'chat' && chatWith
    && chatWith.id === n.actorId && document.hasFocus();
  if (reading) {
    // you are already reading this conversation: mark its alert as read, no popup
    api('/notifications/read-chat/' + n.actorId, 'POST').then((r) => setNotifBadge(r.count)).catch(() => {});
    return;
  }
  const text = '@' + n.actorUsername + ' ' + n.text;
  toast(text);
  showSystemNotification('Connect', text, n.type + ':' + n.actorId);
  if (currentView === 'notifications') loadNotifications();
  else refreshNotifBadge();
}

function onLiveMessage({ message }) {
  const isOpen = currentView === 'chat' && chatWith && chatWith.id === message.senderId;
  onTyping({ from: message.senderId, typing: false });
  if (isOpen) {
    addBubble(message);
    paintSeen();
    scrollChat();
    markSeen();
  } else {
    unreadChats += 1;      // the popup comes from the notification event
    updateChatBadge();
  }
  if (currentView === 'chat') loadConversations();
}

init().finally(() => $('#splash').classList.add('hidden'));
