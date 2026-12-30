// Long jobs, changes and files, for every view. A view starts a job or proposes a change; the frame asks.
import { answer, attach, content, forget, link, plan, read as acknowledge, run, send, stop, upload } from '/api.js';
import { C, button, clean, device, failure, icon, info, mark, outcomeLine, round, shown, text } from '/parts.js';
import { adopt, forgets, nameFor, siteName, state, useSettings } from '/state.js';
const { h, reactive, ref, watch } = window.Vue;

/** The name of a task, in the words of the views. */
export const tasks = { discover: 'Find devices', survey: 'Make the site report', ping: 'Response time', doctor: 'Check the setup', identify: 'Read the identity', health: 'Read the health', network: 'Read the network settings', chassis: 'Read the modules of the chassis', reset: 'Restart the device',
  tags: 'Read the tag list', programs: 'Read the programs', 'template': 'Read a structure', read: 'Read values', write: 'Write a value', watch: 'Follow values', objects: 'Read the object list', 'attr-get': 'Read an attribute', 'attr-list': 'Read the attributes', 'attr-set': 'Set an attribute',
  'assembly-get': 'Read an assembly', 'assembly-set': 'Set the data of an assembly', service: 'Send one service', 'pccc-read': 'Read data file addresses', 'pccc-write': 'Write a data file address', 'io-listen': 'I/O connection, inputs', 'io-run': 'I/O connection, outputs',
  snapshot: 'Take a snapshot', diff: 'Compare two snapshots', 'diff-live': 'Compare a snapshot with the device', restore: 'Write values of a snapshot back', 'tags-export': 'Export the tag list', 'tags-check': 'Check a tag list', 'tags-diff': 'Compare two tag lists', 'tags-diff-live': 'Compare a tag list with the device',
  'audit-log': 'Read the record of changes', undo: 'Undo a session', checkout: 'Checkout plan', probe: 'Device check', 'probe-write': 'Write check', sim: 'Simulated device', serve: 'Served configuration', 'serve-check': 'Check a configuration',
  sites: 'Read the site profiles', 'site-show': 'Read a site profile', 'site-add': 'Save a site profile', 'site-set': 'Change a site profile', 'site-use': 'Set the default site profile', 'site-remove': 'Remove a site profile', skills: 'Read the skills', 'skill-show': 'Read a skill',
  'skills-install': 'Install skills', 'skills-update': 'Update skills', 'skills-remove': 'Remove skills', completion: 'Completion script', describe: 'Read the commands', reference: 'Read the reference', version: 'Read the versions' };

/** One short sentence at the bottom of the page, for a moment. */
export const said = reactive({ open: false, text: '' });
export const say = (sentence) => Object.assign(said, { open: true, text: sentence });

/** The marks of the block of a task and of its result, for a check that reads the page. */
export const marks = (t) => ({ 'data-operation': t.operation || undefined, 'data-state': t.state || (t.busy ? 'run' : t.result || t.error ? 'end' : 'none'), 'data-code': t.code === null || t.code === undefined ? undefined : t.code });

// The last question of a job that this page showed.
const lately = ref(null);

// ---- a job that a view follows, also after the page loads again

const tracked = new Map();
const fresh = () => ({ id: null, state: 'none', data: [], steps: [], step: null, notes: [], result: null, code: null, error: null, files: [], end: null });
const KEEP = 2000;
// Another site: the results of the site before are not its own. A service of this computer goes on.
forgets.push(() => { tracked.forEach((t, k) => { if (k !== 'sim' && k !== 'serve') { Object.assign(t, fresh()); } }); settle(null); });

/** The last job of an operation. `start` runs a new one, `stop` ends it. */
export function track(operation, onData) {
  let t = tracked.get(operation);
  if (!t) {
    t = reactive({ ...fresh(), operation });
    tracked.set(operation, t);
    const pick = () => {
      const last = link.jobs.filter((j) => j.operation === operation && !j.plan && (j.service || j.site === siteName())).pop();
      if (t.state === 'none' && last) {
        t.id = last.id;
        follow(t, (on) => attach(last.id, on));
      }
    };
    if (link.ready) {
      pick();
    } else {
      const off = watch(() => link.ready, () => { off(); pick(); });
    }
  }
  t.onData = onData;
  return t;
}

async function follow(t, begin) {
  t.state = 'run';
  const turn = state.turn;
  const end = await begin({
    started: (id) => { t.id = id; },
    data: (v, time) => {
      if (t.onData) {
        t.onData(v, time);
      }
      t.data.push({ value: v, time });
      if (t.data.length > KEEP) {
        t.data.shift();
      }
    },
    step: (e) => { t.steps.push(e); t.step = e; },
    note: (text) => { t.notes.push(text); if (t.notes.length > KEEP) { t.notes.shift(); } },
  });
  if (turn !== state.turn && t.operation !== 'sim' && t.operation !== 'serve') {
    return t;
  }
  Object.assign(t, { state: 'end', result: end.result || null, code: end.code, error: end.code === 0 ? null : end.error, files: end.files || [], end });
  return t;
}

export async function start(t, args) {
  Object.assign(t, fresh());
  return follow(t, (on) => run(t.operation, args, on));
}

export const halt = (t) => { if (t.id) { stop(t.id); } };
export const running = (t) => t.state === 'run';
const listed = (t) => link.jobs.find((j) => j.id === t.id);

/** What the job does now, its progress and its Stop button. */
export function progress(t, words = 'Running') {
  const j = listed(t);
  const s = t.step;
  const queued = j && j.state === 'queued';
  return h('div', { class: 'progress', role: 'status', ...marks(t) }, [
    h(C.VProgressLinear, { indeterminate: !(s && s.total) || queued, modelValue: s && s.total ? s.done / s.total * 100 : 0, color: 'primary', height: 4 }),
    h('div', { class: 'form' }, [h('span', { class: 'num wrap' }, j && j.question ? 'Waits for your answer' : queued ? 'Waits for another change to end' : j && j.stopping ? 'Stops: it finishes its work first'
      : s ? `${s.total ? `${s.done} of ${s.total}: ` : ''}${clean(s.step)}` : words), h('span', { class: 'grow' }),
      h(C.VBtn, { class: 'stop', variant: 'outlined', disabled: !!(j && j.stopping), onClick: () => halt(t) }, () => 'Stop')])]);
}

/** The command of the last job, so that its device is always visible. */
export const source = (t) => { const j = listed(t); return j ? h('p', { class: 'wrap small' }, h('code', clean(j.command, 300))) : null; };

/** The lines that a command wrote for a person. */
export const notes = (list) => (list.length ? h('ul', { class: 'plain log', tabindex: 0 }, list.slice(-200).map((n, i) => h('li', { key: i }, clean(n, 1000)))) : null);

// ---- one change: plan, question, send

const pending = reactive({ open: false, operation: '', title: '', changes: [], notes: [], name: null, typed: '', busy: false, error: null, checked: false, answer: null });

const titles = {
  reset: ['Restart this device?', 'The device stops for some time. The process that it controls stops with it.'],
  'io-run': ['Drive the outputs of this device?', 'The device applies the data in run mode: equipment can move.'],
  'io-idle': ['Take the outputs of this device?', 'The connection owns the outputs. In idle, the device sets them as it is configured.'],
  'io-input-only': ['Open an input connection to this device?', 'It uses one connection of the device and sends heartbeats only.'],
  'io-listen-only': ['Join the connection of another scanner?', 'Some devices stop the data of the owner when this connection closes. Do not use it on a device that controls equipment.'],
};
const resets = { 0: '0, power cycle', 1: '1, factory defaults', 2: '2, factory defaults, but keep the network settings' };

function words(changes) {
  const known = changes.map((c) => titles[c.service]).filter(Boolean);
  const custom = changes.find((c) => c.service.startsWith('service '));
  const all = custom ? [['Send a service that can change this device?', 'The page does not know what this service does.']] : known;
  const other = changes.length - all.length;
  return { title: all.length === 1 && !other ? all[0][0] : changes.length === 1 ? 'Write this value?' : `Send these ${changes.length} changes?`, warnings: [...new Set(all.map((x) => x[1]))] };
}

const undoable = new Set(['write', 'set-attribute', 'set-assembly']);
/** How to take a change back, said before the person answers. */
function wayBack(operation, changes) {
  if (operation === 'probe-write') {
    return changes.some((c) => c.service === 'reset') ? 'Way back: the task writes the values before back. Nothing takes the restart back.' : 'Way back: the task writes the values before back itself.';
  }
  if (changes.every((c) => c.service === 'io-input-only' || c.service === 'io-listen-only')) {
    return 'Way back: close the connection.';
  }
  return changes.every((c) => undoable.has(c.service) && !/^ST\d/i.test(c.target)) ? 'Way back: Undo, in Changes.' : changes.some((c) => undoable.has(c.service) && !/^ST\d/i.test(c.target)) ? 'Way back: Undo, in Changes, for a part of them only.' : 'No way back.';
}

function ask(operation, changes, name, list, checked = false) {
  return new Promise((done) => {
    Object.assign(pending, { open: true, operation, changes, name: name || null, typed: '', error: null, busy: false, notes: list || [], checked, answer: done });
    // The keyboard starts at the safe button, or at the name to type.
    setTimeout(() => { const f = document.getElementById(pending.name ? 'typed' : 'cancel'); if (f) { f.focus(); } }, 60);
  });
}

function settle(yes) {
  const done = pending.answer;
  pending.open = false;
  pending.answer = null;
  if (done) {
    done(yes);
  }
}

/**
 * Plans a change, shows it, and sends it when the person confirms.
 * The answer has `sent`; `cancelled` when the person said no; else the result or the error of the command.
 */
export async function propose(operation, args, on = {}) {
  const p = await plan(operation, args);
  if (!p.plan) {
    return { ...p, sent: false };
  }
  // The server sends such a change only when the device still holds the value that the dialog shows.
  const yes = await ask(operation, p.changes, p.name, p.notes, p.changes.some((c) => c.before !== null && c.before !== undefined));
  if (!yes) {
    forget(p.plan);
    if (yes === false) {
      say('Not sent.');
    }
    return { sent: false, cancelled: true, notes: p.notes };
  }
  const r = await send(p.plan, pending.typed, on);
  return { ...r, sent: r.code === 0 || r.code === 6, changes: p.changes, planNotes: p.notes };
}

/** A form that proposes changes: its state, and what came out. */
export function useChange() {
  const c = reactive({ busy: false, error: null, done: null });
  c.go = async (operation, args) => {
    Object.assign(c, { busy: true, error: null, done: null });
    const r = await propose(operation, args);
    Object.assign(c, { busy: false, error: !r.cancelled && r.code !== 0 ? r : null, done: r.sent || (r.code === 0 && !r.cancelled) ? r : null });
    return r;
  };
  c.clear = () => Object.assign(c, { error: null, done: null });
  return c;
}

const cell = (v) => (v === null || v === undefined ? h('span', { class: 'muted' }, 'not read') : device(shown(v), 400));
const sent = (c) => (c.service === 'reset' ? resets[c.value === null ? 0 : c.value] : c.value === null ? '' : device(shown(c.value), 400));

/** Whether a question waits for the person. */
export const asks = () => pending.open;

// The device and its site: a wrong site is a wrong device.
const onSite = (spec) => [nameFor(spec) ? [h('strong', device(nameFor(spec))), ', '] : null, device(spec), siteName() ? h('span', { class: 'muted' }, [' · site ', device(siteName(), 64)]) : null];

/** The one dialog of every change. It has no brand: it shows the change only. */
export const Changes = {
  setup() {
    // A job asks for itself, also when the page loaded again after the question.
    watch(() => link.jobs.find((j) => j.question && j.question.id !== lately.value), async (j) => {
      if (!j || pending.open) {
        return;
      }
      const q = j.question;
      lately.value = q.id;
      const yes = await ask(j.operation, q.changes, q.name, []);
      if (yes !== null) {
        await answer(j.id, q.id, yes, pending.typed);
      }
    });
    // Answered in another page, stopped, or too late.
    watch(() => link.jobs.some((j) => j.question && j.question.id === lately.value), (still, before) => {
      if (before && !still && pending.open) {
        settle(null);
      }
    });
    return () => {
      const { title, warnings } = words(pending.changes);
      const one = pending.changes.length === 1 ? pending.changes[0] : null;
      const ready = !pending.name || pending.typed === pending.name;
      const confirm = 'Send';
      return h(C.VDialog, { modelValue: pending.open, 'onUpdate:modelValue': (v) => { if (!v) { settle(false); } }, maxWidth: one ? 540 : 860, scrollable: true, 'aria-label': 'Confirmation of a change' }, () => h(C.VCard, { class: 'pad', role: 'alertdialog', 'aria-labelledby': 'change-title', 'data-confirm': pending.operation }, () => [
        h('h1', { id: 'change-title' }, title),
        ...warnings.map((w) => h('p', { key: w, class: 'gap' }, mark('warning', w))),
        ...pending.notes.filter((n) => !n.startsWith('> ') && !n.startsWith('warning: a reset')).map((n, i) => h('p', { key: i, class: 'muted' }, clean(n, 400))),
        one ? h('table', { class: 'change' }, h('tbody', [['Device', onSite(one.device)], ['What', device(one.target, 400)], ['Service', clean(one.service)],
          ...(titles[one.service] || one.service.startsWith('service ') ? [] : [['Value now', cell(one.before)]]), ...(one.value === null && one.service !== 'reset' ? [] : [[one.service === 'reset' ? 'Reset type' : 'New value', h('span', { class: 'to' }, sent(one))]])]
          .map(([a, b]) => h('tr', { key: a }, [h('th', { scope: 'row' }, a), h('td', { class: 'num' }, [b])]))))
          : h('div', { class: 'stack' }, [siteName() ? h('p', ['Site ', h('strong', device(siteName(), 64))]) : null, h('div', { class: 'changes', tabindex: 0 }, h('table', { class: 'list' }, [h('thead', h('tr', ['Number', 'Device', 'Service', 'What', 'Value now', 'New value'].map((t) => h('th', { scope: 'col' }, t)))),
            h('tbody', pending.changes.map((c, i) => h('tr', { key: i }, [h('td', { class: 'num muted' }, i + 1), h('td', { class: 'num' }, [nameFor(c.device) ? [h('strong', device(nameFor(c.device))), ', '] : null, device(c.device)]), h('td', clean(c.service)), h('td', device(c.target, 200)), h('td', { class: 'num' }, [cell(c.before)]), h('td', { class: 'num strong' }, [sent(c)])])))]))]),
        h('p', { class: 'hint', id: 'condition' }, `${pending.checked ? 'Nothing is sent if the value, or the device, changed after this question. ' : ''}No answer in 5 minutes means no.`),
        h('p', { class: 'hint', id: 'way-back' }, wayBack(pending.operation, pending.changes)),
        pending.name ? h('div', { class: 'stack' }, [h('p', ['To confirm, type the name of the device: ', h('strong', { class: 'num' }, device(pending.name))]),
          h(C.VTextField, { id: 'typed', label: 'Name of the device', modelValue: pending.typed, 'onUpdate:modelValue': (v) => { pending.typed = v; }, maxlength: 1024, autocomplete: 'off' })]) : null,
        h('div', { class: 'actions' }, [button({ id: 'cancel', onClick: () => settle(false) }, 'Cancel'),
          button({ id: 'send', variant: 'flat', color: 'primary', disabled: !ready, onClick: () => settle(true) }, confirm)])]));
    };
  },
};
/** The controls of a change, or why there are none. */
export const locked = () => (state.info && state.info.readOnly ? h('p', { class: 'locked' }, mark('lock', `This session is read-only, because ${clean(state.info.readOnly)}. The page sends no change.`)) : null);

/** What a change gave: an error, or that it was sent. */
export const outcome = (c, operation) => (c.error ? failure(c.error, null, operation) : c.done ? outcomeLine('ok', 'The device accepted the change. Undo in Changes writes the value before back.') : null);

// ---- files

/** Saves a file of the session, or a text of the page, with a name. */
export async function save(source, name) {
  const blob = typeof source === 'string' && source.startsWith('/api/') ? await content(source) : new Blob([source], { type: 'application/octet-stream' });
  if (!blob) {
    return false;
  }
  const a = document.createElement('a');
  const address = URL.createObjectURL(blob);
  a.href = address;
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(address), 10000);
  return true;
}

const size = (n) => (n < 1024 ? `${n} octets` : n < 1 << 20 ? `${(n / 1024).toFixed(1)} KiB` : `${(n / (1 << 20)).toFixed(1)} MiB`);

/** The files that a job wrote, each with its download. */
export function downloads(t, archive = 'files.zip') {
  if (!t.files.length) {
    return null;
  }
  return h('div', { class: 'files' }, [...t.files.slice(0, 12).map((f) => h(C.VBtn, { key: f.id, variant: 'outlined', class: 'download', onClick: () => save(`/api/file?id=${f.id}`, f.name) }, () => [icon('download', 16), h('span', { class: 'num after' }, `${f.name}, ${size(f.size)}`)])),
    t.files.length > 1 ? h(C.VBtn, { variant: 'flat', color: 'primary', onClick: () => save(`/api/archive?job=${t.id}`, archive) }, () => `Save all ${t.files.length} as one archive`) : null]);
}

/** Files of the session that a view can take as an input: { id, name, from }. */
export const shelf = reactive([]);
export function put(file, from) {
  if (!shelf.some((f) => f.id === file.id)) {
    shelf.unshift({ id: file.id, name: file.name, from });
  }
}

/** Chooses a file: one of this computer, or one that this session made. */
export const FileField = {
  props: { label: { type: String, required: true }, accept: { type: String, default: '' }, modelValue: { type: Object, default: null }, kinds: { type: RegExp, default: null }, id: { type: String, required: true } },
  emits: ['update:modelValue'],
  setup(p, { emit }) {
    const error = ref(null);
    const busy = ref(false);
    async function take(e) {
      const file = e.target.files[0];
      e.target.value = '';
      if (!file) {
        return;
      }
      busy.value = true;
      const r = await upload(file);
      busy.value = false;
      error.value = r.error || null;
      if (!r.error) {
        put(r, 'from this computer');
        emit('update:modelValue', { id: r.id, name: r.name, from: 'from this computer' });
      }
    }
    return () => {
      const known = shelf.filter((f) => !p.kinds || p.kinds.test(f.name));
      return h('div', { class: 'file' }, [h('div', { class: 'form' }, [
        h('span', { class: 'file-label' }, p.label), h('label', { class: 'choose', for: p.id }, [icon('upload', 16), busy.value ? 'Reading the file' : 'Upload…']), h('input', { id: p.id, type: 'file', accept: p.accept, class: 'hidden', onChange: take }),
        p.modelValue ? h('span', { class: 'chip' }, [device(p.modelValue.name, 60), h('span', { class: 'muted' }, clean(p.modelValue.from, 60)), round('close', `Remove ${clean(p.modelValue.name, 60)}`, { size: 'x-small', onClick: () => emit('update:modelValue', null) })]) : null]),
      !p.modelValue && known.length ? h(C.VSelect, { class: 'earlier', label: 'Or a file of this session', items: known.map((f) => ({ title: clean(`${f.name}, ${f.from}`), value: f.id })), modelValue: null, 'onUpdate:modelValue': (id) => emit('update:modelValue', { ...shelf.find((f) => f.id === id) }) }) : null,
      error.value ? outcomeLine('error', clean(error.value)) : null]);
    };
  },
};

// ---- values that a task did not put back

/** The values that are not back. The server keeps them until the person says that they read them. */
export const alarm = () => ((state.info && state.info.attention) || []).map((x) => {
  const names = [...new Set(x.values.map((v) => v.device).filter(Boolean))];
  return h('section', { key: x.id, class: 'panel pad alarm stack', role: 'alert', 'data-attention': x.id }, [
    h('h2', mark('error', ['A value is not back on ', names.length ? names.map((n, i) => [i ? ', ' : '', device(n, 80)]) : 'a device', x.site ? [' · site ', device(x.site, 64)] : ''])), h('p', 'Write these values yourself now.'),
    x.values.length ? h('div', { class: 'wide-table', tabindex: 0 }, h('table', { class: 'list' }, [h('thead', h('tr', [...(names.length > 1 ? ['Device'] : []), 'Target', 'Value to write back', 'Why'].map((t) => h('th', { scope: 'col' }, t)))), h('tbody', x.values.map((n, i) => h('tr', { key: i }, [names.length > 1 ? h('td', device(n.device, 80)) : null, h('td', device(n.target, 400)), h('td', { class: 'num pick' }, device(shown(n.before), 20000)), h('td', clean(n.reason, 500))])))])) : h('p', 'The report of the task names them.'),
    h('div', { class: 'form' }, [downloads({ id: x.id, files: x.files }), h('span', { class: 'grow' }), h(C.VBtn, { class: 'read-it', variant: 'outlined', onClick: async () => { const r = await acknowledge(x.id); if (!r.error) { adopt(r); } } }, () => 'I read it')])]);
});

/** One read of a view: whether it runs, its result, its error. An older answer never replaces a newer one. */
export function useRun() {
  const c = reactive({ operation: null, id: null, busy: false, result: null, error: null, code: null, notes: [], files: [] });
  let turn = 0;
  c.go = async (operation, args) => {
    const mine = ++turn;
    Object.assign(c, { operation, busy: true, error: null });
    const r = await run(operation, args);
    if (mine === turn) {
      Object.assign(c, { busy: false, id: r.job, result: r.result || null, code: r.code, notes: r.notes || [], files: r.files || [], error: r.code === 0 || (r.code === 6 && r.result) ? null : r });
    }
    return r;
  };
  return c;
}

// ---- a setting that a view misses is asked in place

/** Asks for the originator identity where a view needs it. It applies to the session. */
export const NeedOriginator = {
  // The setting takes this form off the page, so what comes next is a function and not an event.
  props: { why: { type: String, required: true }, then: { type: Function, default: null } },
  setup(p) {
    const form = reactive({ originator: '', busy: false, error: null });
    async function use(e) {
      e.preventDefault();
      const { then } = p;
      form.busy = true;
      const r = await useSettings({ originator: form.originator.trim() });
      form.busy = false;
      form.error = r.error ? { error: r.error, code: 2 } : null;
      if (!r.error && then) {
        then();
      }
    }
    return () => h('section', { class: 'pane need' }, [h('h2', ['Your originator identity is missing', info('originator')]), h('p', { class: 'lead' }, `${p.why} The command has no default, because the numbers must be yours.`),
      h('form', { class: 'form', onSubmit: use }, [text(form, 'originator', 'Vendor id and serial number', { id: 'need-originator', hint: 'Your ODVA vendor id, a colon, a serial number. Example: 1234:1', maxlength: 64 }),
        h(C.VBtn, { id: 'use-originator', type: 'submit', variant: 'flat', color: 'primary', disabled: form.busy || !/^\d+:\d+$/.test(form.originator.trim()) }, () => 'Use for this session')]),
      form.error ? failure(form.error, null, 'settings')  : h('p', { class: 'hint' }, 'The page then offers to keep it in the site.')]);
  },
};

/** Asks for the broadcast address where the discovery needs it. It applies to the session. */
export const NeedBroadcast = {
  props: { then: { type: Function, default: null } },
  setup(p) {
    const form = reactive({ broadcast: '', busy: false, error: null });
    async function use(e) {
      e.preventDefault();
      const { then } = p;
      form.busy = true;
      const r = await useSettings({ broadcast: form.broadcast.trim() });
      form.busy = false;
      form.error = r.error ? { error: r.error, code: 2 } : null;
      if (!r.error && then) {
        then();
      }
    }
    return () => h('section', { class: 'pane need' }, [h('h2', ['Which subnet?', info('broadcast')]), h('p', { class: 'lead' }, 'The page sends one request to all devices of a subnet. It never guesses a network: give the broadcast address of the subnet of your devices.'),
      h('form', { class: 'form', onSubmit: use }, [text(form, 'broadcast', 'Broadcast address', { id: 'need-broadcast', hint: 'The last address of the subnet. Example: 192.168.1.255 for devices at 192.168.1.x', maxlength: 256 }),
        h(C.VBtn, { id: 'use-broadcast', type: 'submit', variant: 'flat', color: 'primary', disabled: form.busy || !form.broadcast.trim() }, () => 'Find devices')]),
      form.error ? failure(form.error, null, 'settings') : null]);
  },
};
