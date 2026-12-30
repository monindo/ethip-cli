// The small parts that the views repeat. Text of a device goes into text children only.
import { advice, help, keysOf, pages, showHelp, terms } from '/help.js';
import { icons } from '/icons.js';
const { h, ref, computed, onMounted, onBeforeUnmount, watch } = window.Vue;

export const C = window.Vuetify.components;
export const icon = (name, size = 18) => h(C.VIcon, { icon: icons[name], size });

/** Device text for the screen: control characters and direction marks become visible, and a long text is cut. */
export function clean(text, max = 200) {
  const s = String(text).replace(/[\u0000-\u001f\u007f-\u009f\u200b-\u200f\u202a-\u202e\u2060-\u2069\ufeff]/g, '\ufffd');
  return s.length > max ? `${s.slice(0, max)}…` : s;
}

export const device = (text, max) => h('bdi', clean(text, max));
export const mark = (kind, text) => h('span', { class: ['mark', kind] }, [icon(kind, 16), h('span', text)]);
export const button = (props, text) => h(C.VBtn, props, () => text);
export const round = (name, label, props = {}) => h(C.VBtn, { icon: true, title: label, 'aria-label': label, ...props }, () => icon(name));

const chipIcons = { ok: 'ok', warning: 'warning', error: 'error', quiet: 'unknown', busy: 'jobs', lock: 'lock' };
/** A state: always an icon and a word. The kinds: ok, warning, error, quiet, busy, lock. */
export const chip = (kind, word, props = {}) => h('span', { class: ['chip-state', kind], ...props }, [icon(chipIcons[kind] || 'unknown', 14), h('span', word)]);

/** A result in place: one sentence that carries the result, with its state. */
export const outcomeLine = (kind, sentence) => h('p', { class: ['result', kind], role: 'status' }, [icon(chipIcons[kind] || 'info', 16), h('span', sentence)]);

/** The small button of a term: a short note opens on a click and on focus. */
export const Info = {
  props: { term: { type: String, required: true }, more: { type: String, default: null } },
  setup(p, { slots }) {
    const open = ref(false);
    let opened = 0;
    let closed = 0;
    // The focus comes back to the button when the note closes: that focus must not open it again.
    const show = () => { if (!open.value && Date.now() - closed > 300) { open.value = true; opened = Date.now(); } };
    const set = (v) => { if (open.value && !v) { closed = Date.now(); } open.value = v; };
    // A click gives the focus first: the note that the focus opened stays open.
    const press = () => { if (open.value && Date.now() - opened > 300) { set(false); } else { show(); } };
    return () => {
      const t = terms[p.term];
      return h(C.VMenu, { modelValue: open.value, 'onUpdate:modelValue': set, openOnClick: false, closeOnContentClick: false, location: 'bottom', maxWidth: 340, offset: 4 }, {
        activator: ({ props }) => (slots.default ? h('button', { ...props, type: 'button', class: 'term-button', 'aria-expanded': open.value, onFocus: show, onClick: press }, slots.default())
          : h('button', { ...props, type: 'button', class: 'info', 'aria-label': `What is: ${t.title}`, 'aria-expanded': open.value, onFocus: show, onClick: press }, icon('info', 15))),
        default: () => h('div', { class: 'term-note', role: 'note' }, [h('h3', t.title), p.more ? h('p', { class: 'strong' }, p.more) : null, ...t.text.map((x, i) => h('p', { key: i }, x)), t.example ? h('p', { class: 'example' }, ['Example: ', h('span', { class: 'mono' }, t.example)]) : null]),
      });
    };
  },
};
export const info = (term) => h(Info, { term });

export function shown(value) {
  if (value === null || value === undefined) {
    return '';
  }
  if (typeof value === 'boolean') {
    return value ? 'on' : 'off';
  }
  return clean(typeof value === 'object' ? JSON.stringify(value) : value);
}

export function age(at, now) {
  const s = Math.max(0, Math.round((now - at) / 1000));
  return s < 2 ? 'now' : s < 120 ? `${s} s ago` : s < 7200 ? `${Math.round(s / 60)} min ago` : `${Math.round(s / 3600)} h ago`;
}

/** An error in place: what happened, then what to do. `operation` is the request that failed. */
export function failure(result, again, operation) {
  if (/not confirmed\. Nothing was sent\./.test(result.error || '')) {
    return h('div', { class: 'state-note', role: 'status' }, outcomeLine('quiet', 'Not sent.'));
  }
  // The help of the command line does not help here.
  const lines = (result.error || 'The task failed.').split('\n').filter((x) => !x.startsWith("Run 'ethip "));
  const words = lines.join(' ').replace(/^ethip: /, '');
  const a = advice(result, operation);
  return h('div', { class: 'state-note bad', role: 'alert' }, [h('p', { class: 'what' }, [icon('error', 16), h('span', clean(words, 1000))]),
    h('p', { class: 'todo' }, [h('strong', 'What to do: '), a.todo, a.meaning ? ` ${a.meaning}` : '']),
    again || a.kind === 'silent' ? h('div', { class: 'form' }, [again ? button({ variant: 'outlined', onClick: again }, 'Try again') : null,
      a.kind === 'silent' && operation !== 'doctor' ? h('a', { class: 'link', href: '#/checks/setup' }, 'Check the setup') : null]) : null]);
}

export const blank = (title, text, action) => h('div', { class: 'blank' }, [h('h2', title), h('p', { class: 'muted' }, text), action]);
export const loading = (text) => h('div', { class: 'blank', role: 'status' }, [h(C.VProgressCircular, { 'aria-hidden': true, role: undefined, indeterminate: true, size: 28, width: 3, color: 'primary' }), h('p', { class: 'muted' }, text)]);

const plain = /^[A-Za-z0-9_@%+=:,./[\]-]+$/;
/** The words of a command line, for a POSIX shell. */
export function line(words) {
  const quoted = words.map((w) => (plain.test(w) ? w : `'${String(w).replace(/'/g, "'\\''")}'`));
  return ['ethip', ...quoted].join(' ');
}

/** The same action for a terminal: one folded line, ready to copy. */
export const Command = {
  props: { words: { type: Array, required: true } },
  setup(p) {
    const copied = ref(false);
    const text = computed(() => line(p.words));
    async function copy() {
      try {
        await window.navigator.clipboard.writeText(text.value);
        copied.value = true;
        setTimeout(() => { copied.value = false; }, 1500);
      } catch (e) {
        copied.value = false;
      }
    }
    return () => h('details', { class: 'command' }, [h('summary', 'Command line'), h('div', { class: 'line' }, [h('code', clean(text.value, 400)),
      h('span', { class: 'muted', role: 'status' }, copied.value ? 'Copied' : ''), round('copy', 'Copy the command', { size: 'x-small', onClick: copy })])]);
  },
};

/** The trend of the recent readings: time to the right, value up. A value holds until the next reading. */
export function trend(points, width = 280, height = 64) {
  if (points.length < 2) {
    return h('p', { class: 'muted small' }, 'A trend needs two readings of a number.');
  }
  const t0 = points[0][0];
  const span = points[points.length - 1][0] - t0 || 1;
  const values = points.map((p) => p[1]);
  const low = Math.min(...values);
  const high = Math.max(...values);
  const x = (t) => ((t - t0) / span * width).toFixed(1);
  const y = (v) => (high === low ? height / 2 : height - 3 - (v - low) / (high - low) * (height - 6)).toFixed(1);
  return h('figure', { class: 'trend' }, [
    h('svg', { viewBox: `0 0 ${width} ${height}`, height, width: '100%', preserveAspectRatio: 'none', role: 'img', 'aria-label': `Trend of ${points.length} readings, from ${low} to ${high}` },
      [h('path', { d: points.map((p, i) => (i ? `H${x(p[0])}V${y(p[1])}` : `M${x(p[0])} ${y(p[1])}`)).join('') })]),
    h('figcaption', { class: 'muted num' }, `${low} to ${high} in ${Math.max(1, Math.round(span / 1000))} s`)]);
}

/** The time now, for the age of a reading. */
export function useNow() {
  const now = ref(Date.now());
  let timer;
  onMounted(() => { timer = setInterval(() => { now.value = Date.now(); }, 1000); });
  onBeforeUnmount(() => clearInterval(timer));
  return now;
}

/** A list of any length: only the rows on the screen exist. The arrow keys move, Enter opens. */
export const Rows = {
  props: { count: { type: Number, required: true }, selected: { type: Number, default: -1 }, label: { type: String, required: true }, size: { type: Number, default: 34 } },
  emits: ['select', 'open', 'range'],
  setup(p, { emit, slots }) {
    const box = ref(null);
    const top = ref(0);
    const height = ref(400);
    const first = computed(() => Math.max(0, Math.min(Math.floor(top.value / p.size), p.count - 1)));
    const last = computed(() => Math.min(p.count, Math.ceil((top.value + height.value) / p.size)));
    const observer = new ResizeObserver(() => { height.value = box.value ? box.value.clientHeight : 0; });
    onMounted(() => observer.observe(box.value));
    onBeforeUnmount(() => observer.disconnect());
    watch([first, last, () => p.count], () => emit('range', first.value, last.value), { immediate: true });
    function key(e) {
      const step = { ArrowDown: 1, ArrowUp: -1, PageDown: 12, PageUp: -12, Home: -p.count, End: p.count }[e.key];
      if (step) {
        e.preventDefault();
        const n = Math.max(0, Math.min(p.count - 1, p.selected + step));
        emit('select', n);
        const y = n * p.size;
        if (y < box.value.scrollTop) {
          box.value.scrollTop = y;
        } else if (y + p.size > box.value.scrollTop + height.value) {
          box.value.scrollTop = y + p.size - height.value;
        }
      } else if (e.key === 'Enter' && p.selected >= 0) {
        emit('open', p.selected);
      }
    }
    return () => {
      const from = Math.max(0, first.value - 4);
      const to = Math.min(p.count, last.value + 4);
      const rows = [];
      for (let i = from; i < to; i++) {
        rows.push(h('div', { key: i, id: `row-${i}`, role: 'row', 'aria-rowindex': i + 1, 'aria-selected': i === p.selected, class: ['row', i === p.selected && 'on'], style: { height: `${p.size}px`, transform: `translateY(${i * p.size}px)` }, onClick: () => emit('select', i), onDblclick: () => emit('open', i) }, slots.default({ index: i })));
      }
      return h('div', { ref: box, class: 'rows', role: 'grid', tabindex: 0, 'aria-label': p.label, 'aria-rowcount': p.count, 'aria-activedescendant': p.selected >= from && p.selected < to ? `row-${p.selected}` : undefined, onScroll: (e) => { top.value = e.target.scrollTop; }, onKeydown: key }, [
        h('div', { role: 'presentation', style: { height: `${p.count * p.size}px`, position: 'relative' } }, rows)]);
    };
  },
};

// ---- the fields of a form: each one changes one value of a reactive object

/** A text field of a form. `hint` is one line with an example; `term` adds the note of a term. */
export function text(form, name, label, props = {}) {
  const { hint, term, ...rest } = props;
  const field = h(C.VTextField, { label, modelValue: form[name] ?? '', 'onUpdate:modelValue': (v) => { form[name] = v ?? ''; }, maxlength: 1024, autocomplete: 'off', spellcheck: false, ...(hint ? { hint, persistentHint: true } : {}), ...rest });
  return term ? h('div', { class: 'with-info' }, [field, info(term)]) : field;
}
export function pick(form, name, label, items, props = {}) {
  const { hint, term, ...rest } = props;
  const field = h(C.VSelect, { label, items, modelValue: form[name], 'onUpdate:modelValue': (v) => { form[name] = v; }, ...(hint ? { hint, persistentHint: true } : {}), ...rest });
  return term ? h('div', { class: 'with-info' }, [field, info(term)]) : field;
}

/** A text to type or to take from a list: devices, names and earlier results. */
export function combo(form, name, label, items, props = {}) {
  const { hint, term, ...rest } = props;
  const field = h(C.VCombobox, { label, items, modelValue: form[name] ?? '', 'onUpdate:modelValue': (v) => { form[name] = v && typeof v === 'object' ? v.value : v ?? ''; }, itemTitle: 'title', itemValue: 'value', returnObject: false, density: 'compact', variant: 'outlined', hideDetails: 'auto', color: 'primary', autocomplete: 'off', spellcheck: false, maxlength: 1024, ...(hint ? { hint, persistentHint: true } : {}), ...rest });
  return term ? h('div', { class: 'with-info' }, [field, info(term)]) : field;
}
export const flag = (form, name, label, props = {}) => h(C.VCheckbox, { label, modelValue: !!form[name], 'onUpdate:modelValue': (v) => { form[name] = v; }, density: 'compact', hideDetails: true, color: 'primary', ...props });

/** A list of texts: one field, and the texts under it. */
export function many(form, name, label, props = {}) {
  const typed = `${name}Typed`;
  const add = () => { const t = (form[typed] || '').trim(); if (t && !form[name].includes(t)) { form[name].push(t); } form[typed] = ''; };
  return h('div', { class: 'many' }, [h('div', { class: 'form' }, [text(form, typed, label, { ...props, onKeydown: (e) => { if (e.key === 'Enter') { e.preventDefault(); add(); } } }), button({ variant: 'outlined', onClick: add, disabled: !(form[typed] || '').trim() }, 'Add')]),
    form[name].length ? h('div', { class: 'chips' }, form[name].map((t, i) => h('span', { key: t, class: 'chip' }, [device(t, 80), round('close', `Remove ${clean(t, 80)}`, { size: 'x-small', onClick: () => form[name].splice(i, 1) })]))) : null]);
}

/** The arguments that have a value: an empty field is not sent, and a number is sent as a number. */
export function filled(form, numbers = []) {
  const out = {};
  for (const [k, v] of Object.entries(form)) {
    if (k.endsWith('Typed') || v === null || v === undefined || v === '' || v === false || (Array.isArray(v) && !v.length)) {
      continue;
    }
    out[k] = numbers.includes(k) && /^\d+$/.test(String(v).trim()) ? Number(v) : typeof v === 'string' ? v.trim() : v;
  }
  return out;
}

/** The arguments as options of a command line. */
export const options = (args, names) => Object.entries(names).flatMap(([k, o]) => (args[k] === undefined ? [] : args[k] === true ? [o] : [].concat(args[k]).map((v) => `${o}=${v}`)));

export const types = ['BOOL', 'SINT', 'INT', 'DINT', 'LINT', 'USINT', 'UINT', 'UDINT', 'ULINT', 'REAL', 'LREAL', 'BYTE', 'WORD', 'DWORD', 'LWORD'];

/** A table of device texts: `columns` are titles, `rows` are lists of cells. */
/** The header cells of a table. A column of buttons has no visible name: it gets one for a screen reader. */
export const heads = (names) => names.map((c) => h('th', { scope: 'col' }, c || h('span', { class: 'hidden' }, 'Action')));
export const table = (columns, rows, label) => h('div', { class: 'wide-table', tabindex: -1 }, h('table', { class: 'list', 'aria-label': label }, [h('thead', h('tr', heads(columns))),
  h('tbody', rows.map((r, i) => h('tr', { key: i }, r.map((c, n) => h('td', { key: n, class: typeof c === 'number' ? 'num' : undefined }, c !== null && typeof c === 'object' ? [c] : c === null || c === undefined ? '' : String(c).length < 26 ? h('span', { class: 'nowrap' }, device(c)) : device(c, 1000))))))]));

/** The head of a view: the thing or the task, one sentence, and its main action at the right. */
export const head = (title, lead, actions = []) => h('header', { class: 'head' }, [h('div', { class: 'titles' }, [h('h1', title), lead ? h('p', { class: 'lead' }, lead) : null]), h('div', { class: 'head-actions' }, actions)]);

/** The tabs of a view, under its title. Each one is a place of the page. */
export const places = (view, now, items, spec) => h('nav', { class: 'tabs', 'aria-label': 'Parts of this view' }, items.map(([k, label, count]) => h('a', { key: k, href: `#/${[...(view === 'device' ? [view, spec] : [view]), k].map(encodeURIComponent).join('/')}`, id: `tab-${k}`, class: now === k && 'on', 'aria-current': now === k ? 'page' : undefined }, [label, count === undefined || count === null ? null : h('span', { class: 'count num' }, count)])));

/** A pane: one task, with its title, one sentence, its controls and its result. */
export const pane = (title, lead, children, props = {}) => h('section', { ...props, class: ['pane', props.class] }, [title ? h('h2', title) : null, lead ? h('p', { class: 'lead' }, lead) : null, ...[].concat(children)]);

/** The options that few people need, folded. */
export const fold = (children, label = 'More options', props = {}) => h('details', { class: 'fold', ...props }, [h('summary', label), h('div', { class: 'folded' }, children)]);

/** Facts of a thing: names at the left, values at the right. */
export const facts = (pairs) => h('dl', { class: 'facts' }, pairs.filter(Boolean).flatMap(([a, b, term]) => [h('dt', [a, term ? info(term) : null]), h('dd', { class: 'num' }, b !== null && typeof b === 'object' ? [b] : device(b === null || b === undefined ? '' : b))]));

/** One choice among a few, each with a sentence that says what it does. */
export const choice = (form, name, items, props = {}) => h('div', { class: 'choices', role: 'radiogroup', ...props }, items.map(([k, label, sentence]) => h('label', { key: k, class: ['choice', form[name] === k && 'on', props.disabled && 'off'] }, [
  h('input', { type: 'radio', name: props.id || name, value: k, checked: form[name] === k, disabled: !!props.disabled, onChange: () => { form[name] = k; } }), h('span', [h('strong', label), h('span', { class: 'muted' }, sentence)])])));

/** A choice between the parts of one tab. */
export const tabs = (form, name, items) => h('div', { class: 'seg', role: 'tablist' }, items.map(([k, label]) => h('button', { key: k, type: 'button', role: 'tab', id: `tab-${k}`, 'aria-selected': form[name] === k, class: form[name] === k && 'on', onClick: () => { form[name] = k; } }, label)));

// ---- octets

const octets = (hex) => (hex || '').match(/../g) || [];
const reads = [['USINT', 1, (d) => d.getUint8(0)], ['SINT', 1, (d) => d.getInt8(0)], ['UINT', 2, (d) => d.getUint16(0, true)], ['INT', 2, (d) => d.getInt16(0, true)], ['UDINT', 4, (d) => d.getUint32(0, true)], ['DINT', 4, (d) => d.getInt32(0, true)], ['REAL', 4, (d) => Number(d.getFloat32(0, true).toPrecision(7))]];

/** The data of an assembly or an attribute: octets, the bits of one octet, and the numbers that start there. */
export const Octets = {
  props: { modelValue: { type: String, required: true }, edit: { type: Boolean, default: false }, label: { type: String, required: true } },
  emits: ['update:modelValue'],
  setup(p, { emit }) {
    const at = ref(0);
    const set = (i, value) => { const all = octets(p.modelValue); all[i] = value.toString(16).padStart(2, '0'); emit('update:modelValue', all.join('')); };
    function key(e) {
      const n = octets(p.modelValue).length;
      const step = { ArrowRight: 1, ArrowLeft: -1, ArrowDown: 8, ArrowUp: -8 }[e.key];
      if (step) {
        e.preventDefault();
        at.value = Math.max(0, Math.min(n - 1, at.value + step));
      } else if (p.edit && /^[0-9a-fA-F]$/.test(e.key)) {
        set(at.value, ((parseInt(octets(p.modelValue)[at.value], 16) << 4) | parseInt(e.key, 16)) & 255);
      }
    }
    return () => {
      const all = octets(p.modelValue);
      if (!all.length) {
        return h('p', { class: 'muted' }, 'No data.');
      }
      const i = Math.min(at.value, all.length - 1);
      const value = parseInt(all[i], 16);
      const rest = new Uint8Array(all.slice(i, i + 4).map((x) => parseInt(x, 16)));
      const view = new DataView(rest.buffer);
      return h('div', { class: 'octets' }, [
        h('div', { class: 'grid', role: 'listbox', tabindex: 0, 'aria-label': `${p.label}, ${all.length} octets`, 'aria-activedescendant': `${p.label}-${i}`.replace(/ /g, '-'), onKeydown: key },
          all.map((x, n) => h('span', { key: n, id: `${p.label}-${n}`.replace(/ /g, '-'), role: 'option', 'aria-selected': n === i, class: ['octet num', n === i && 'on', x === '00' && 'zero'], title: `Octet ${n}`, onClick: () => { at.value = n; } }, x.toUpperCase()))),
        h('div', { class: 'bits' }, [h('span', { class: 'muted num' }, `Octet ${i}`), ...[7, 6, 5, 4, 3, 2, 1, 0].map((b) => {
          const on = (value >> b & 1) === 1;
          const inner = [h('span', { class: ['lamp', on && 'on'] }), h('span', { class: 'num' }, b)];
          return p.edit ? h('button', { key: b, type: 'button', 'aria-pressed': on, 'aria-label': `Bit ${b}`, onClick: () => set(i, value ^ (1 << b)) }, inner) : h('span', { key: b, 'aria-label': `Bit ${b} is ${on ? 'on' : 'off'}`, role: 'img' }, inner);
        })]),
        h('dl', { class: 'reads' }, reads.filter(([, n]) => n <= rest.length).flatMap(([t, , f]) => [h('dt', t), h('dd', { class: 'num' }, f(view))]))]);
    };
  },
};

/** One line of comma-separated values. A text that a spreadsheet can run as a formula gets a quote in front. */
export function csv(fields) {
  return `${fields.map((f) => {
    let s = f === null || f === undefined ? '' : typeof f === 'object' ? JSON.stringify(f) : String(f);
    if (/^[=+\-@\t\r]/.test(s) && !Number.isFinite(Number(s)) && !/^[+-]Infinity$/.test(s)) {
      s = `'${s}`;
    }
    return /[",\n\r]|^ | $/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  }).join(',')}\r\n`;
}

const effects = { reads: 'reads only', changes: 'changes the device', asks: 'asks first', 'this computer': 'this computer' };

/** The help of the view and the tab that are open. Fixed parts, in a fixed order. */
export const HelpPanel = {
  props: { where: { type: String, required: true }, title: { type: String, default: '' }, lock: { type: String, default: null } },
  setup(p) {
    return () => {
      const page = pages[p.where] || pages[p.where.split('/')[0]] || { see: '', can: [], know: [], fails: [], terms: [] };
      const asked = help.term && terms[help.term];
      const fails = page.fails.map(([symptom, what, code, error]) => [symptom, advice(code === undefined ? { situation: what } : { code, error }, what).todo]);
      return h('div', { class: 'help', 'data-help': p.where }, [h('div', { class: 'help-top' }, [h('div', [h('div', { class: 'over' }, 'Help'), h('h2', p.title)]), round('close', 'Close the help', { size: 'small', onClick: () => showHelp(false) })]),
        asked ? h('section', { class: 'asked' }, [h('h3', asked.title), ...asked.text.map((x, i) => h('p', { key: i }, x)), asked.example ? h('p', { class: 'example' }, ['Example: ', h('span', { class: 'mono' }, asked.example)]) : null]) : null,
        h('section', [h('h3', 'What you see'), ...[].concat(page.see).map((x, i) => h('p', { key: i }, x))]),
        page.can.length ? h('section', [h('h3', 'What you can do'), p.lock ? h('p', { class: 'locked' }, mark('lock', `No change from this page: ${clean(p.lock, 300)}.`)) : null, h('dl', page.can.flatMap(([action, effect, how]) => [h('dt', [action, h('span', { class: ['effect', effect === 'changes' && 'device'] }, effects[effect])]), h('dd', how)]))]) : null,
        page.know.length ? h('section', [h('h3', 'Good to know'), h('ul', page.know.map((x, i) => h('li', { key: i }, x)))]) : null,
        fails.length ? h('section', [h('h3', 'When it fails'), h('dl', fails.flatMap(([symptom, todo]) => [h('dt', symptom), h('dd', todo)]))]) : null,
        h('section', [h('h3', 'Keys'), h('dl', { class: 'keys' }, keysOf(p.where).flatMap(([key, what]) => [h('dt', key), h('dd', what)]))]),
        h('p', { class: 'muted' }, 'An (i) beside a word explains it.')]);
    };
  },
};
