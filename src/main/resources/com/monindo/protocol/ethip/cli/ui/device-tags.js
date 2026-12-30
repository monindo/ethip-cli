// The tags of a Logix controller: a list of any length at the left, the selected tag at the right.
import { run, stop } from '/api.js';
import { C, Command, Rows, age, blank, button, chip, clean, device, failure, fold, icon, info, loading, mark, outcomeLine, pane, pick, round, shown, table, text, trend, types, useNow } from '/parts.js';
import { about, args, go, hold, interval, loadTags, place, reading, state } from '/state.js';
import { add } from '/view-watch.js';
import { locked, propose, useRun } from '/work.js';
const { h, ref, reactive, computed, watch, onMounted, onBeforeUnmount } = window.Vue;

const OLD = 30000;
const scope = (name) => (name.startsWith('Program:') && name.includes('.') ? name.slice(0, name.indexOf('.')) : '');
const single = (t) => t.count === 1 && t.type !== 'STRUCT';
const STEP = 10;
// A device can give any text as a name. One name that the command refuses would stop the reading of all others.
const usable = (name) => name.length <= 400 && /^[A-Za-z_][\w:.[\],]*$/.test(name);
// The type numbers of the members of a structure.
const numbers = { 0xC1: 'BOOL', 0xC2: 'SINT', 0xC3: 'INT', 0xC4: 'DINT', 0xC5: 'LINT', 0xC6: 'USINT', 0xC7: 'UINT', 0xC8: 'UDINT', 0xC9: 'ULINT', 0xCA: 'REAL', 0xCB: 'LREAL', 0xD1: 'BYTE', 0xD2: 'WORD', 0xD3: 'DWORD', 0xD4: 'LWORD' };
const typeOf = (m) => { const hex = `0x${m.type.toString(16).toUpperCase().padStart(4, '0')}`; return m.type & 0x8000 ? `structure ${hex}` : `${numbers[m.type & 0xFF] || hex}${m.type & 0x6000 ? `[${m.info}]` : ''}`; };
// What a value of each type looks like.
const forms = { BOOL: 'on or off', SINT: 'A whole number, -128 to 127', INT: 'A whole number, -32768 to 32767', DINT: 'A whole number, -2147483648 to 2147483647', LINT: 'A whole number of 64 bits', USINT: 'A whole number, 0 to 255', UINT: 'A whole number, 0 to 65535', UDINT: 'A whole number, 0 to 4294967295', ULINT: 'A whole number of 64 bits, 0 or more',
  REAL: 'A number. Example: 21.5', LREAL: 'A number. Example: 21.5', STRING: 'A text' };

export default {
  setup() {
    const spec = state.device;
    const d = about(spec);
    const now = useNow();
    const filter = ref('');
    const closed = reactive({});
    const selected = ref(null);
    const liveJob = ref(null);
    const readError = ref(null);
    let range = [0, 0];
    let timer = null;
    let turn = 0;
    const opened = reactive({});
    const byHand = reactive({});
    const programs = ref([]);
    if (!d.tags && !d.tagLoading) {
      loadTags(spec);
    }
    onMounted(async () => { const r = await run('programs', args(spec)); programs.value = (r.result && r.result.programs) || []; });

    // ---- a structure and an array open in place

    const child = (o, name, label, value, type) => { o.rows.push({ name, label, type: type || '', count: 1, part: true }); reading(spec, name, value, null); };
    function fill(o, name, v) {
      const x = v.value;
      if (x && typeof x === 'object' && Array.isArray(x.members)) {
        x.members.forEach((m) => child(o, `${name}.${m.name}`, m.name, m.value));
      } else if (x && typeof x === 'object' && x.text !== undefined) {
        child(o, name, 'Text', x.text, 'STRING');
      } else {
        child(o, name, v.type === 'STRUCT' ? 'Octets' : 'Value', x && x.hex !== undefined ? x.hex : x, v.type);
      }
      o.end = true;
    }
    async function more(t) {
      const o = opened[t.name];
      if (o.busy) {
        return;
      }
      o.busy = true;
      o.error = null;
      if (t.type === 'STRUCT') {
        const r = await run('read', args(spec, { names: [t.name] }));
        const v = r.result && r.result.values[0];
        if (v && !v.error) {
          fill(o, t.name, v);
        } else {
          o.error = (v && v.error) || r.error;
        }
        o.busy = false;
        return;
      }
      // The list gives no length: a request past the end fails, so the request gets smaller until it fits.
      for (let n = STEP; n > 0;) {
        const at = o.rows.length;
        const r = await run('read', args(spec, { names: [`${t.name}[${at}]`], ...(n > 1 ? { count: n } : {}) }));
        const v = r.result && r.result.values[0];
        if (v && !v.error) {
          [].concat(v.value).forEach((x, i) => child(o, `${t.name}[${at + i}]`, `[${at + i}]`, x, v.type));
          if (n === STEP) {
            break;
          }
        } else {
          n = Math.floor(n / 2);
          o.end = n === 0;
          o.error = n === 0 && !at ? (v && v.error) || r.error : null;
        }
      }
      o.busy = false;
    }
    function openTag(t) {
      if (opened[t.name]) {
        delete opened[t.name];
      } else {
        opened[t.name] = { rows: [], busy: false, end: false, error: null };
        more(t);
      }
    }

    // The controller scope first, then one group for each program.
    const rows = computed(() => {
      const wanted = filter.value.trim().toLowerCase();
      const groups = new Map();
      for (const t of d.tags || []) {
        if (!wanted || t.name.toLowerCase().includes(wanted)) {
          const s = scope(t.name);
          if (!groups.has(s)) {
            groups.set(s, []);
          }
          groups.get(s).push(t);
        }
      }
      const out = [];
      for (const [s, tags] of groups) {
        if (s) {
          out.push({ group: s, count: tags.length });
        }
        if (!s || wanted || !closed[s]) {
          for (const t of tags) {
            out.push({ tag: t, depth: s ? 1 : 0, label: s ? t.name.slice(s.length + 1) : t.name });
            const o = opened[t.name];
            if (o) {
              o.rows.forEach((x) => out.push({ tag: x, depth: s ? 2 : 1, label: x.label }));
              if (o.busy || o.error || !o.end) {
                out.push({ more: t, depth: s ? 2 : 1, label: o.busy ? 'Reading' : o.error ? `Not read: ${o.error}` : 'Read more elements' });
              }
            }
          }
        }
      }
      if (!wanted) {
        programs.value.filter((p) => !groups.has(p)).forEach((p) => out.push({ group: p, count: 0 }));
      }
      return out;
    });
    const total = computed(() => rows.value.filter((r) => r.tag && !r.tag.part).length);
    const idOf = (r) => (r.more ? `more ${r.more.name}` : r.tag ? (r.tag.part ? `part ${r.tag.name}` : r.tag.name) : r.group);
    const index = computed(() => rows.value.findIndex((r) => idOf(r) === selected.value));
    const tag = computed(() => (index.value >= 0 ? rows.value[index.value].tag : byHand[selected.value] || null));

    const visible = () => {
      const names = rows.value.slice(range[0], range[1]).filter((r) => r.tag && single(r.tag) && usable(r.tag.name)).map((r) => r.tag.name);
      if (tag.value && single(tag.value) && usable(tag.value.name) && !names.includes(tag.value.name)) {
        names.push(tag.value.name);
      }
      return names.slice(0, 200);
    };

    // The address holds the open tag, and a load of the page opens it again.
    watch(selected, (name) => { if (state.tab === 'tags' && state.device === spec) { hold(name); } });
    const begin = () => { if (!state.wanted && state.item && d.tags && state.item !== selected.value) { const t = d.tags.find((x) => x.name === state.item); if (t) { filter.value = t.name; selected.value = t.name; } } };
    onMounted(begin);
    watch(() => d.tags, begin);
    // A tag that the person chose in the search.
    watch(() => [state.wanted, d.tags], () => {
      if (state.wanted && d.tags) {
        filter.value = state.wanted;
        selected.value = state.wanted;
        state.wanted = null;
        later();
      }
    });
    onMounted(() => { if (state.wanted && d.tags) { filter.value = state.wanted; selected.value = state.wanted; state.wanted = null; } });

    // Reads what is on the screen: once, or for as long as Live is on.
    async function follow(all) {
      const mine = ++turn;
      if (liveJob.value) {
        stop(liveJob.value);
        liveJob.value = null;
      }
      const names = visible();
      if (!names.length) {
        return;
      }
      if (d.live) {
        const r = await run('watch', args(spec, { names, poll: interval() }), {
          started: (id) => { if (mine === turn) { liveJob.value = id; } else { stop(id); } },
          data: (v, time) => reading(spec, v.name, v.value, v.error, time),
        });
        if (mine === turn) {
          liveJob.value = null;
          d.live = false;
          readError.value = r.code === 0 ? null : r;
        }
        return;
      }
      const missing = all ? names : names.filter((n) => !d.values[n]);
      if (!missing.length) {
        return;
      }
      const r = await run('read', args(spec, { names: missing }));
      readError.value = r.result ? null : r;
      ((r.result && r.result.values) || []).forEach((v) => reading(spec, v.name, v.value, v.error));
    }
    const later = (all = false, ms = 250) => { clearTimeout(timer); timer = setTimeout(() => follow(all), ms); };
    watch(() => d.live, () => later(true, 0));
    watch(interval, () => { if (d.live) { later(true, 0); } });
    watch(() => d.again, () => { if (d.tagError) { loadTags(spec); } else { later(true, 0); } });
    watch(selected, () => { if (tag.value && !d.values[tag.value.name]) { later(); } });
    onBeforeUnmount(() => { clearTimeout(timer); turn++; if (liveJob.value) { stop(liveJob.value); } });

    // ---- one change

    const change = reactive({ value: '', type: '', count: '1', name: '', busy: false, error: null, done: null, list: null });
    const template = useRun();
    const count = () => (/^\d+$/.test(change.count) && Number(change.count) > 1 ? Number(change.count) : 1);
    watch(selected, () => { Object.assign(change, { value: '', type: '', count: '1', error: null, done: null, list: null }); template.result = null; template.error = null; });
    async function write(e) {
      e.preventDefault();
      const name = tag.value.name;
      const values = count() > 1 ? change.value.trim().split(/[\s,;]+/) : [change.value.trim()];
      Object.assign(change, { busy: true, error: null, done: null });
      const r = await propose('write', args(spec, { name, values, ...(change.type ? { type: change.type } : {}) }));
      Object.assign(change, { busy: false, error: r.cancelled || r.code === 0 ? null : r, done: r.sent ? values.join(', ') : null });
      if (r.sent) {
        change.value = '';
      }
      if (count() > 1) {
        several();
      } else if (!d.live) {
        const again = await run('read', args(spec, { names: [name] }));
        ((again.result && again.result.values) || []).forEach((v) => take(v));
      }
    }
    const take = (v) => reading(spec, v.name, v.value && typeof v.value === 'object' && v.value.text !== undefined ? v.value.text : v.value, v.error);
    async function several() {
      const r = await run('read', args(spec, { names: [tag.value.name], count: count() }));
      const v = r.result && r.result.values[0];
      Object.assign(change, { list: v && !v.error ? [].concat(v.value) : null, error: v && !v.error ? null : { code: 4, error: (v && v.error) || r.error } });
    }
    async function named(e) {
      e.preventDefault();
      const name = change.name.trim();
      const known = (d.tags || []).find((t) => t.name === name);
      if (!known) {
        byHand[name] = { name, type: '', count: 1 };
      }
      selected.value = name;
      const r = await run('read', args(spec, { names: [name] }));
      const v = r.result && r.result.values[0];
      if (v) {
        if (byHand[name]) {
          byHand[name].type = v.type || '';
        }
        take(v);
      } else {
        reading(spec, name, null, r.error || 'not read');
      }
    }

    // ---- the screen

    const cell = (t) => {
      const v = d.values[t.name];
      if (!single(t)) {
        return h('span', { class: 'muted' }, t.type === 'STRUCT' ? 'structure' : 'array');
      }
      if (!v) {
        return h('span', { class: 'muted' }, usable(t.name) ? '…' : 'name not usable');
      }
      if (v.error) {
        return h('span', { class: 'mark error', title: clean(v.error) }, [icon('error', 15), 'not read']);
      }
      const old = !d.live && now.value - v.at > OLD;
      return h('span', { key: v.hits, class: ['value num', v.hits && 'hit', old && 'old'], title: old ? `Read ${age(v.at, now.value)}` : undefined }, [old ? chip('quiet', 'old') : null, typeof v.value === 'boolean' ? h('span', { class: ['lamp', v.value && 'on'] }) : null, shown(v.value)]);
    };
    const row = ({ index: n }) => {
      const r = rows.value[n];
      if (r.more) {
        return [h('span', { role: 'gridcell', class: ['name', 'link', `deep${r.depth}`] }, clean(r.label, 300))];
      }
      if (r.group) {
        return [h('span', { role: 'gridcell', class: 'name group-name' }, [icon(closed[r.group] && !filter.value ? 'right' : 'down'), device(r.group), h('span', { class: 'muted num' }, r.count)])];
      }
      return [h('span', { role: 'gridcell', class: ['name', r.depth && `deep${r.depth}`], title: clean(r.tag.name, 400) }, [single(r.tag) ? null : h('span', { class: 'opens', onClick: () => openTag(r.tag) }, icon(opened[r.tag.name] ? 'down' : 'right')), device(r.label, 300)]), h('span', { role: 'gridcell', class: 'type muted' }, clean(r.tag.type, 40)), h('span', { role: 'gridcell', class: 'cell' }, [cell(r.tag)])];
    };
    const select = (n) => { const r = rows.value[n]; selected.value = r.more ? r.more.name : idOf(r); if (r.more) { more(r.more); } };
    const toggle = (n) => { const r = rows.value[n]; if (r.group) { closed[r.group] = !closed[r.group]; } else if (r.more) { more(r.more); } else if (!single(r.tag)) { openTag(r.tag); } else { const f = document.getElementById('value'); if (f) { f.focus(); } } };
    const shut = (e) => { if (e.key === 'Escape' && selected.value !== null) { selected.value = null; } };

    const another = () => fold([h('form', { class: 'form', onSubmit: named }, [text(change, 'name', 'Name of a tag', { id: 'by-name', hint: 'For a name that is not in the list. Example: Recipe[3] or Pump.Speed', term: 'tag' }), button({ id: 'read-name', type: 'submit', variant: 'outlined', disabled: !change.name.trim() }, 'Run')])], 'Read another name', { class: 'fold under' });
    const structure = (t) => h('div', { class: 'stack' }, [h('p', { class: 'lead' }, t.type === 'STRUCT' ? ['A structure: open it to read each member.', info('structure')] : 'An array: open it to read its elements, 10 at a time.'),
      h('div', { class: 'form' }, [button({ id: 'open-tag', variant: 'outlined', onClick: () => openTag(t) }, opened[t.name] ? 'Close its values' : 'Open its values'), t.type === 'STRUCT' ? button({ id: 'template', variant: 'outlined', disabled: template.busy, onClick: () => template.go('template', args(spec, { name: t.name })) }, 'Show its members') : null]),
      template.error ? failure(template.error, null, 'template') : template.result ? [h('p', { class: 'num' }, [h('strong', device(template.result.name)), `, ${template.result.size} octets`]), table(['Member', 'Type', 'Offset'], template.result.members.map((m) => [m.name, typeOf(m), m.offset]), 'Members')] : null]);
    const writer = (t) => locked() || h('form', { class: 'stack writer', onSubmit: write }, [h('h3', ['Write a new value', info('type')]),
      text(change, 'value', count() > 1 ? `New values, ${count()} of them` : 'New value', { id: 'value', maxlength: 4096, hint: count() > 1 ? 'Separate the values with spaces.' : forms[change.type || t.type] || 'As the type of the tag needs it.' }),
      fold([pick(change, 'type', 'Type', [{ title: 'As in the device', value: '' }, ...types], { hint: 'Only when the device does not tell the type.' }), text(change, 'count', 'Elements', { id: 'elements', hint: 'For an array: how many elements, from the one of the name.', term: 'elements', class: 'short' }),
        count() > 1 ? h('div', button({ id: 'read-elements', variant: 'outlined', onClick: several }, 'Read the elements')) : null]),
      h('div', { class: 'form' }, [button({ id: 'write', type: 'submit', variant: 'outlined', disabled: change.busy || !change.value.trim() }, 'Write…'), h('span', { class: 'hint' }, 'Shows the change first, then asks.')])]);
    const detail = () => {
      const t = tag.value;
      if (!t) {
        return null;
      }
      const v = d.values[t.name];
      const old = v && !d.live && now.value - v.at > OLD;
      return h('aside', { class: 'pane detail', 'data-detail': '', 'aria-label': 'Selected tag' }, [h('div', { class: 'detail-top' }, [h('h2', { class: 'wrap' }, device(t.name, 400)), round('close', 'Close', { size: 'x-small', id: 'detail-close', onClick: () => { selected.value = null; } })]), h('div', { class: 'muted' }, clean(t.type || '', 40)),
        !single(t) ? structure(t) : [
          v && v.error ? failure({ error: v.error, code: 4 }, null, 'read') : h('div', { class: ['big num wrap', old && 'old'] }, [v && typeof v.value === 'boolean' ? h('span', { class: ['lamp large', v.value && 'on'] }) : null, v ? shown(v.value) : usable(t.name) ? '…' : '']), usable(t.name) ? null : h('p', { class: 'muted' }, 'The command cannot use this name, so the value cannot be read.'),
          v ? h('div', { class: 'form' }, [h('span', { class: 'muted grow' }, d.live ? `Live, read every ${interval()}` : `Read ${age(v.at, now.value)}`), button({ id: 'to-watch', variant: 'outlined', title: 'Adds this tag to the Watch view', onClick: () => { add(spec, t.name); go('watch'); } }, 'Watch')]) : null,
          v ? trend(v.trend) : null, writer(t)],
        change.list ? h('p', { class: 'num wrap', id: 'element-values' }, clean(change.list.map((x) => shown(x)).join(', '), 4000)) : null, change.error ? failure(change.error, null, 'write') : null,
        change.done ? outcomeLine('ok', `Written: ${clean(change.done)}. Undo in Changes writes the value before back.`) : null]);
    };
    const words = () => ['read', ...(count() > 1 ? [`--count=${count()}`] : []), spec, ...(tag.value ? [tag.value.name] : ['NAME'])];
    const none = () => pane(null, null, [failure(d.tagError, () => loadTags(spec), 'tags'), h('p', { class: 'lead' }, ['Other ways to the data of this device: ', h('a', { href: place('device', 'files') }, 'Data files'), ' for an SLC 500, a MicroLogix or a PLC-5, and ', h('a', { href: place('device', 'objects') }, 'Objects'), ' for any device.']), another()]);

    return () => (d.tagError ? none() : !d.tags ? pane(null, null, loading('Reading the tag list.'))
      : [h('div', { class: ['list-detail', tag.value && 'open'], onKeydown: shut }, [h('section', { class: 'pane flush table', 'data-list': '' }, [
        h('div', { class: 'tools' }, [h(C.VTextField, { id: 'filter', placeholder: 'Filter the tags by a part of the name', 'aria-label': 'Filter the tags', modelValue: filter.value, 'onUpdate:modelValue': (x) => { filter.value = x || ''; later(); }, clearable: true, maxlength: 200, prependInnerIcon: undefined }),
          h('span', { class: 'muted num nowrap', id: 'count' }, `${total.value.toLocaleString('en')} of ${d.tags.length.toLocaleString('en')}`)]),
        readError.value ? failure(readError.value, null, d.live ? 'watch' : 'read') : null,
        h('div', { class: 'columns muted', 'aria-hidden': true }, [h('span', { class: 'name' }, 'Name'), h('span', { class: 'type' }, 'Type'), h('span', { class: 'cell' }, 'Value')]),
        rows.value.length ? h(Rows, { count: rows.value.length, selected: index.value, label: 'Tags', onSelect: select, onOpen: toggle, onRange: (a, b) => { range = [a, b]; later(d.live, d.live ? 600 : 250); } }, { default: row })
          : blank(d.tags.length ? 'No tag has this text' : 'This device gives no tag', d.tags.length ? 'Change the filter.' : 'Its tag list is empty.'),
        another()]), detail()]),
      h(Command, { words: words() })]);
  },
};
