'use strict';

// The page of ethip ui. Text from devices is data: it goes into the page as text nodes only.

const state = { info: null, device: null, tag: null, tags: [], values: new Map(), busy: 0, plan: null };
const $ = (id) => document.getElementById(id);

// Values are read for this many tags at most: the rest shows their type only.
const MAX_VALUES = 100;

function el(tag, attrs, ...children) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (k === 'class') {
      e.className = v;
    } else if (k.startsWith('on')) {
      e.addEventListener(k.slice(2), v);
    } else if (v !== null && v !== undefined && v !== false) {
      e.setAttribute(k, v === true ? '' : String(v));
    }
  }
  for (const c of children) {
    if (c !== null && c !== undefined) {
      e.append(c instanceof Node ? c : String(c));
    }
  }
  return e;
}

function status(text, error) {
  $('status').textContent = text || '';
  $('status').className = error ? 'error' : '';
}

async function post(path, body) {
  state.busy++;
  try {
    const r = await fetch(path, {
      method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body)
    });
    let data;
    try {
      data = await r.json();
    } catch (e) {
      data = { error: 'the server answered HTTP ' + r.status };
    }
    return data;
  } catch (e) {
    return { error: 'no answer from ethip ui: is it still running?' };
  } finally {
    state.busy--;
  }
}

async function call(tool, args) {
  const data = await post('/api/call', { tool: tool, arguments: args });
  if (data.error && data.code !== 0) {
    status(data.error, true);
  }
  return data;
}

function plain(v) {
  if (v === null || v === undefined) {
    return '';
  }
  const text = typeof v === 'object' ? JSON.stringify(v) : String(v);
  return text.length > 200 ? text.slice(0, 200) + '…' : text;
}

// Devices.

function addToList(address, note) {
  const list = $('device-list');
  if ([...list.children].some((li) => li.dataset.device === address)) {
    return;
  }
  const li = el('li', {
    tabindex: 0, onclick: () => selectDevice(address),
    onkeydown: (e) => { if (e.key === 'Enter') { selectDevice(address); } }
  }, address, el('span', { class: 'sub' }, note || ''));
  li.dataset.device = address;
  list.append(li);
}

async function discover(e) {
  e.preventDefault();
  status('Discovering…');
  const data = await call('discover', {});
  const found = (data.result && data.result.devices) || [];
  for (const d of found) {
    addToList(d.address, d.productName);
  }
  if (data.code === 0) {
    status(found.length + ' device(s) answered.');
  }
}

function add(e) {
  e.preventDefault();
  const device = $('add-device').value.trim();
  if (device) {
    addToList(device, '');
    selectDevice(device);
  }
}

async function selectDevice(device) {
  state.device = device;
  state.tag = null;
  state.values = new Map();
  for (const li of $('device-list').children) {
    li.setAttribute('aria-selected', String(li.dataset.device === device));
  }
  $('refresh').disabled = false;
  status('Reading ' + device + '…');
  const identity = await call('identify', { device: device });
  const health = await call('audit_health', { device: device });
  const tags = await call('list_tags', { device: device });
  if (state.device !== device) {
    return;
  }
  state.tags = (tags.result && tags.result.tags) || [];
  showDevice(identity.result, health.result);
  await readValues();
  if (identity.code === 0 && tags.code === 0) {
    status(state.tags.length + ' tag(s).');
  }
}

function rows(pairs) {
  return el('table', {}, el('tbody', {}, ...pairs.map(([k, v]) => el('tr', {}, el('th', {}, k), el('td', {}, v)))));
}

function showDevice(identity, health) {
  const body = $('detail-body');
  body.replaceChildren();
  if (identity) {
    body.append(el('h3', {}, 'Identity'), rows(Object.entries(identity)
      .filter(([k]) => k !== 'schema').map(([k, v]) => [k, plain(v)])));
  }
  if (health) {
    const findings = health.findings || [];
    body.append(el('h3', {}, 'Health'), findings.length
      ? rows(findings.map((f) => [f.severity, f.check + ': ' + f.message]))
      : el('p', { class: 'muted' }, 'No finding.'));
  }
}

// Tags.

async function readValues() {
  const device = state.device;
  const names = state.tags.filter((t) => t.type !== 'STRUCT' && t.count === 1).slice(0, MAX_VALUES)
    .map((t) => t.name);
  if (names.length) {
    const data = await call('read', { device: device, names: names });
    if (state.device !== device) {
      return;
    }
    for (const v of (data.result && data.result.values) || []) {
      state.values.set(v.name, v.error ? v.error : plain(v.value));
    }
  }
  showTags();
}

function showTags() {
  const filter = $('filter').value.toLowerCase();
  const body = document.querySelector('#tag-table tbody');
  body.replaceChildren();
  for (const t of state.tags.filter((x) => x.name.toLowerCase().includes(filter))) {
    body.append(el('tr', {
      class: 'pick', tabindex: 0, 'aria-selected': String(state.tag === t.name), onclick: () => selectTag(t),
      onkeydown: (e) => { if (e.key === 'Enter') { selectTag(t); } }
    }, el('td', {}, t.name), el('td', {}, t.type + (t.count === 1 ? '' : '[]')),
      el('td', { class: 'num' }, state.values.get(t.name) || '')));
  }
}

function selectTag(tag) {
  state.tag = tag.name;
  showTags();
  const body = $('detail-body');
  body.replaceChildren(el('h3', {}, tag.name),
    rows([['Type', tag.type], ['Value', state.values.get(tag.name) || '']]));
  if (tag.type !== 'STRUCT' && tag.count === 1 && !state.info.readOnly) {
    const input = el('input', { 'aria-label': 'New value', maxlength: 200, required: true });
    const device = state.device;
    body.append(el('h3', {}, 'Write'), el('form', {
      class: 'row', onsubmit: (e) => { e.preventDefault(); plan(device, tag.name, input.value); }
    }, input, el('button', { type: 'submit' }, 'Plan…')));
  }
}

// A change: first the plan, then the send of that plan only.

async function plan(device, name, value) {
  const data = await post('/api/plan', { tool: 'write', arguments: { device: device, name: name, values: [value] } });
  if (!data.plan) {
    status(data.error || 'the change was not planned', true);
    return;
  }
  state.plan = data.plan;
  $('question').textContent = data.question;
  $('confirm').showModal();
}

async function send() {
  const id = state.plan;
  state.plan = null;
  $('confirm').close();
  const data = await post('/api/send', { plan: id });
  if (data.code !== 0 || (data.error && !data.result)) {
    status(data.error || 'not sent', true);
    return;
  }
  status('Sent.');
  await readValues();
}

async function cancel() {
  const id = state.plan;
  state.plan = null;
  $('confirm').close();
  if (id) {
    await post('/api/cancel', { plan: id });
  }
  status('Cancelled: nothing was sent.');
}

async function start() {
  $('discover-form').addEventListener('submit', discover);
  $('add-form').addEventListener('submit', add);
  $('filter').addEventListener('input', showTags);
  $('refresh').addEventListener('click', () => selectDevice(state.device));
  $('send').addEventListener('click', send);
  $('cancel').addEventListener('click', cancel);
  $('confirm').addEventListener('cancel', (e) => { e.preventDefault(); cancel(); });
  setInterval(() => {
    if ($('live').checked && state.device && !state.busy && !$('confirm').open) {
      readValues();
    }
  }, 5000);
  const r = await fetch('/api/info', { credentials: 'same-origin' });
  state.info = await r.json();
  $('version').textContent = state.info.version;
  $('site').textContent = state.info.site ? 'site ' + state.info.site : '';
  if (state.info.readOnly) {
    $('lock').textContent = 'read-only: ' + state.info.readOnly;
    $('lock').hidden = false;
  }
}

start();
