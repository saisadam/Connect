/* Contact form and account deletion (the other policy pages need no script) */
'use strict';

(() => {
  const CFG = window.APP_CONFIG || {};
  const SAME_ORIGIN = /^(localhost|127\.0\.0\.1)$|\.onrender\.com$/.test(location.hostname);
  const API = ((!CFG.apiBase || SAME_ORIGIN) ? '' : CFG.apiBase.replace(/\/+$/, '')) + '/api';
  const $ = (id) => document.getElementById(id);

  function say(text, kind) {
    $('status').textContent = text;
    $('status').className = 'status-line ' + (kind || '');
  }

  async function call(path, method, body, token) {
    const headers = {};
    if (body) headers['Content-Type'] = 'application/json';
    if (token) headers.Authorization = 'Bearer ' + token;
    let res;
    try {
      res = await fetch(API + path, { method, headers, body: body ? JSON.stringify(body) : undefined });
    } catch (e) {
      throw new Error('Cannot reach the server. Wait a minute and try again.');
    }
    let data = null;
    try { data = await res.json(); } catch (e) { /* empty body */ }
    if (!res.ok || !data) {
      const err = new Error((data && data.message) || 'Request failed (' + res.status + '). Please try again.');
      err.status = res.status;
      throw err;
    }
    return data;
  }

  /** Disables the button while working and shows the result of the action. */
  async function run(button, action) {
    button.disabled = true;
    say('Please wait... the server can take a minute to wake up.');
    try { await action(); } catch (e) { say(e.message, 'bad'); }
    button.disabled = false;
  }

  const contact = $('contact-form');
  if (contact) {
    contact.onsubmit = (e) => {
      e.preventDefault();
      run(contact.querySelector('button'), async () => {
        const res = await call('/contact', 'POST', Object.fromEntries(new FormData(contact)));
        contact.reset();
        say(res.message, 'good');
      });
    };
  }

  if (!$('delete-login')) return;
  let token = null;
  try { token = localStorage.getItem('token'); } catch (e) { /* storage blocked */ }

  function step(id) {
    ['delete-login', 'delete-start', 'delete-confirm'].forEach((x) => $(x).classList.toggle('hidden', x !== id));
  }

  async function showAccount() {
    const user = await call('/users/me', 'GET', null, token);
    $('who').textContent = 'You are about to delete @' + user.username + '.';
    step('delete-start');
  }

  async function sendCode() {
    const res = await call('/account/delete-code', 'POST', null, token);
    step('delete-confirm');
    say(res.message, 'good');
  }

  $('delete-login').onsubmit = (e) => {
    e.preventDefault();
    run(e.target.querySelector('button'), async () => {
      const res = await call('/auth/login', 'POST', Object.fromEntries(new FormData(e.target)));
      token = res.token;   // kept only for this page
      await showAccount();
      say('');
    });
  };
  $('send-code').onclick = (e) => run(e.currentTarget, sendCode);
  $('resend-code').onclick = (e) => run(e.currentTarget, sendCode);
  $('delete-confirm').onsubmit = (e) => {
    e.preventDefault();
    run(e.target.querySelector('button[type=submit]'), async () => {
      const res = await call('/account/delete', 'POST', { otp: e.target.otp.value.trim() }, token);
      token = null;
      try { localStorage.removeItem('token'); } catch (err) { /* storage blocked */ }
      step(null);
      $('who').textContent = '';
      say(res.message, 'good');
    });
  };

  if (token) showAccount().catch(() => { token = null; step('delete-login'); });
  else step('delete-login');
})();
