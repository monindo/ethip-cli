// The data files of an SLC 500, a MicroLogix or a PLC-5: the addresses that the person names, and one write.
import { run, stop } from '/api.js';
import { Command, blank, button, clean, device, failure, fold, info, loading, many, pane, pick, shown, text, types } from '/parts.js';
import { about, args, interval, state } from '/state.js';
import { unsavedLine } from '/sites.js';
import { NeedOriginator, locked, outcome, say, useChange, useRun } from '/work.js';
const { h, reactive, ref, watch, onBeforeUnmount } = window.Vue;

const examples = [['N7:0', 'integer'], ['F8:0', 'floating point'], ['B3:0/5', 'one bit'], ['L19:0', 'long integer'], ['ST9:0', 'string']];

export default {
  setup() {
    const spec = state.device;
    const d = about(spec);
    const got = useRun();
    const change = useChange();
    const selected = ref(null);
    const form = reactive({ names: [], namesTyped: '', count: '1', name: '', type: '', values: '' });
    const names = () => (form.names.length ? form.names : form.namesTyped.trim() ? [form.namesTyped.trim()] : []);
    const count = () => (/^\d+$/.test(form.count) ? Number(form.count) : 1);
    const again = () => got.go('pccc-read', args(spec, { names: names(), count: count() }));
    async function read(e) {
      e.preventDefault();
      if (form.namesTyped.trim() && !form.names.includes(form.namesTyped.trim())) {
        form.names.push(form.namesTyped.trim());
        form.namesTyped = '';
      }
      await again();
    }
    // Live follows the addresses of the result, one element of each.
    const following = ref(null);
    let turn = 0;
    async function follow() {
      const mine = ++turn;
      if (following.value) {
        stop(following.value);
        following.value = null;
      }
      if (!d.live) {
        return;
      }
      if (count() > 1) {
        d.live = false;
        say('Live follows one element of each address. Set "Elements of each address" to 1.');
        return;
      }
      if (!got.result) {
        if (names().length) {
          await again();
        }
        if (!got.result) {
          d.live = false;
          return;
        }
      }
      const rows = got.result.values;
      const r = await run('watch', args(spec, { names: rows.map((v) => v.name), poll: interval() }), {
        started: (id) => { if (mine === turn) { following.value = id; } else { stop(id); } },
        data: (v) => { const x = rows.find((y) => y.name === v.name); if (x) { Object.assign(x, { value: v.value, error: v.error }); } },
      });
      if (mine === turn) {
        following.value = null;
        d.live = false;
        got.error = r.code === 0 ? null : r;
      }
    }
    watch(() => [d.live, interval()], follow);
    onBeforeUnmount(() => { turn++; if (following.value) { stop(following.value); } });
    watch(() => d.again, () => { if (names().length) { again(); } });
    function pickRow(v) {
      selected.value = v.name;
      Object.assign(form, { name: v.name, values: '', type: '' });
      change.clear();
    }
    async function write(e) {
      e.preventDefault();
      const r = await change.go('pccc-write', args(spec, { name: form.name.trim(), values: form.values.trim().split(/[\s,;]+/), ...(form.type ? { type: form.type } : {}) }));
      if (r.sent && names().length) {
        again();
      }
    }
    const result = () => (got.busy && !got.result ? loading('Reading.') : got.error ? failure(got.error, again, 'pccc-read') : got.result ? h('div', { class: 'wide-table' }, h('table', { class: 'list', 'data-list': '', 'aria-label': 'Values' }, [h('thead', h('tr', ['Address', 'Type', 'Value'].map((x) => h('th', { scope: 'col' }, x)))),
      h('tbody', got.result.values.map((v) => h('tr', { key: v.name, class: ['pickable', selected.value === v.name && 'on'], onClick: () => pickRow(v) }, [h('td', { class: 'mono' }, h('button', { type: 'button', class: 'link', onClick: () => pickRow(v) }, device(v.name))), h('td', { class: 'muted' }, clean(v.type || '')),
        h('td', { class: 'num right' }, v.error ? h('span', { class: 'mark error', title: clean(v.error) }, 'not read') : shown(v.value))])))])) : blank('No address read yet', 'The controller gives no list of its data files. Name the addresses that you need.'));
    const writer = () => pane(['Write ', h('span', { class: 'mono' }, device(form.name))], 'The page reads the value now, shows the change and asks.', [locked() || h('form', { class: 'stack', onSubmit: write }, [
      text(form, 'values', 'New value', { id: 'pccc-values', hint: 'For several elements, separate the values with spaces.' }), fold([text(form, 'name', 'Address', { id: 'pccc-name', hint: 'The first element to write.', term: 'dataFile' }), pick(form, 'type', 'Type', [{ title: 'As the device has it now', value: '' }, ...types], { hint: 'Only when the file does not tell the type.' })]),
      h('div', button({ id: 'pccc-write', type: 'submit', variant: 'outlined', disabled: change.busy || !form.name.trim() || !form.values.trim() }, 'Write…')), outcome(change, 'pccc-write')])], { class: 'detail', 'data-detail': '' });
    return () => (state.info && !state.info.originator ? h(NeedOriginator, { why: 'Requests for data files carry the vendor id and the serial number of the sender.' }) : [unsavedLine(), h('div', { class: ['list-detail', selected.value && 'open'] }, [
      pane(['Read addresses', info('dataFile')], 'Name the addresses, then run. Select a row of the result to write it.', [h('form', { class: 'stack', onSubmit: read }, [
        many(form, 'names', 'Address', { id: 'pccc-address', hint: 'Type an address and press Enter to add more than one.' }),
        h('p', { class: 'hint examples' }, ['Examples: ', ...examples.map(([a, what]) => h('button', { key: a, type: 'button', class: 'example-chip', title: `Add ${a}, ${what}`, onClick: () => { if (!form.names.includes(a)) { form.names.push(a); } } }, [h('span', { class: 'mono' }, a), ` ${what}`]))]),
        fold([text(form, 'count', 'Elements of each address', { hint: 'From the element of the address. Example: 10', term: 'elements', class: 'short' })]),
        h('div', button({ id: 'pccc-read', type: 'submit', variant: 'flat', color: 'primary', disabled: got.busy || !names().length }, 'Run'))]), result()]),
      selected.value ? writer() : null]),
    h(Command, { words: ['pccc', 'read', ...(count() === 1 ? [] : [`--count=${count()}`]), spec, ...(names().length ? names() : ['ADDRESS'])] })]);
  },
};
