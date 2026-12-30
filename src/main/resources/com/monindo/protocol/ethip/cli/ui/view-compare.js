// Files that describe a device at one moment, and the differences between two of them or with the device now.
import { C, Command, button, chip, choice, clean, device, failure, head, info, loading, outcomeLine, pane, pick, places, shown, table } from '/parts.js';
import { args, deviceLabel, go, state } from '/state.js';
import { FileField, useChange, downloads, marks, notes, put, save, useRun } from '/work.js';
const { h, reactive, watch } = window.Vue;

const words = { added: ['ok', 'added'], removed: ['warning', 'removed'], changed: ['quiet', 'changed'], value: ['quiet', 'value'], type: ['warning', 'type'], identity: ['warning', 'identity'] };
const JSON_FILE = /\.json$/i;
const LIST_FILE = /\.(json|csv)$/i;

export default {
  setup() {
    const form = reactive({ device: state.device || (state.devices[0] && state.devices[0].spec) || null, first: null, second: null, with: state.device ? 'device' : 'file', format: 'tags.csv', check: null });
    const snapshot = useRun();
    const diff = useRun();
    const exported = useRun();
    const checked = useRun();
    const listDiff = useRun();
    const back = useChange();
    // What the differences on the screen came from: the form can change after it.
    const compared = reactive({ device: null, first: null, names: [] });
    const isTags = () => state.tab === 'lists';
    watch(() => state.tab, () => { form.first = null; form.second = null; compared.device = null; });
    const devices = () => state.devices.map((d) => ({ title: clean(deviceLabel(d.spec)), value: d.spec }));
    const from = () => `${deviceLabel(form.device)} at ${new Date().toLocaleTimeString('en-GB')}`;
    async function takeFile(r, operation, more) {
      const end = await r.go(operation, args(form.device, more));
      (end.files || []).forEach((f) => put(f, from()));
      if (operation === 'snapshot' && end.files && end.files[0] && !form.first) {
        form.first = { id: end.files[0].id, name: end.files[0].name, from: from() };
      }
    }
    async function writeBack() {
      const r = await back.go('restore', args(compared.device, { first: compared.first.id, names: compared.names }));
      if (r.sent) {
        await again();
      }
    }
    // The same two sides again, to show what is left.
    const again = () => { compared.names = []; return diff.go('diff-live', args(compared.device, { first: compared.first.id })); };
    const compare = () => { Object.assign(compared, { device: !isTags() && form.with === 'device' ? form.device : null, first: form.first, names: [] }); back.clear(); return start(); };
    const start = () => (isTags() ? listDiff : diff).go(isTags() ? (form.with === 'device' ? 'tags-diff-live' : 'tags-diff') : form.with === 'device' ? 'diff-live' : 'diff', form.with === 'device' ? args(form.device, { first: form.first.id }) : { first: form.first.id, second: form.second.id });
    const file = (name, id, label, kinds) => h(FileField, { id, label, kinds, accept: isTags() ? '.csv,.json' : '.json', modelValue: form[name], 'onUpdate:modelValue': (v) => { form[name] = v; } });
    const picker = (id) => (state.devices.length ? pick(form, 'device', 'Device', devices(), { id, class: 'field' }) : h('div', { class: 'form' }, [h('span', { class: 'muted' }, 'This needs a device, and none is open.'), button({ class: 'to-site', variant: 'outlined', onClick: () => go('site', 'devices') }, 'Go to Site')]));
    const differences = (r) => {
      if (r.busy) {
        return loading('Comparing.');
      }
      if (r.error) {
        return failure(r.error, compare, isTags() ? 'tags' : 'identify');
      }
      if (!r.result) {
        return null;
      }
      const c = r.result.changes;
      const can = (x) => x.change === 'value' && x.before !== null && typeof x.before !== 'object';
      const writes = !isTags() && compared.device && !state.info.readOnly && c.some(can);
      const tick = (x) => (can(x) ? h(C.VCheckbox, { modelValue: compared.names.includes(x.name), 'aria-label': `Write ${clean(x.name)} back`, hideDetails: true, density: 'compact', color: 'primary', disabled: back.busy || (compared.names.length >= 200 && !compared.names.includes(x.name)), 'onUpdate:modelValue': (v) => { compared.names = v ? [...compared.names, x.name] : compared.names.filter((n) => n !== x.name); } }) : '');
      return [outcomeLine(c.length ? 'warning' : 'ok', c.length ? `${c.length.toLocaleString('en')} difference${c.length > 1 ? 's' : ''}.` : r.result.tagsCompared === false ? 'The identities are equal. The tags were not compared: one side has no tag list.' : 'No difference.'), r.notes.length ? notes(r.notes) : null,
        c.length ? table([...(writes ? ['Write back'] : []), 'Change', 'Name', 'Before', 'After'], c.slice(0, 2000).map((x) => [...(writes ? [tick(x)] : []), chip(...(words[x.change] || ['quiet', clean(x.change)])), x.name, h('span', { class: 'num' }, shown(x.before)), h('span', { class: 'num' }, shown(x.after))]), 'Differences') : null,
        writes ? h('div', { class: 'form' }, [button({ id: 'restore', variant: 'outlined', disabled: !compared.names.length || back.busy, onClick: writeBack }, 'Write back…'), h('span', { class: 'hint' }, compared.names.length ? `${compared.names.length} selected. Shows each change first, then asks.` : 'Select the values to write back to the device.'), info('restore')]) : null,
        c.length > 2000 ? h('p', { class: 'hint' }, `The first 2,000 of ${c.length} differences. Save them to see all.`) : null, c.length ? h('div', button({ variant: 'outlined', onClick: () => save(JSON.stringify(r.result, null, 2), 'differences.json') }, 'Save JSON')) : null];
    };
    const comparison = (kinds, what) => pane('Compare', `Choose the first ${what}, then what to compare it with. "Before" is the first file.`, [file('first', 'first-file', `First ${what}`, kinds),
      choice(form, 'with', [['device', 'With the device now', 'Reads the device and compares.'], ['file', `With a second ${what}`, 'Compares two files. Nothing is sent to a device.']], { id: 'compare-with' }),
      form.with === 'file' ? file('second', 'second-file', `Second ${what}`, kinds) : picker('compare-device'),
      h('div', button({ id: 'compare', variant: 'flat', color: 'primary', disabled: !form.first || (form.with === 'file' ? !form.second : !form.device), onClick: compare }, 'Run')), !isTags() && back.error ? failure(back.error, null, 'restore') : !isTags() && back.done && back.done.sent ? outcomeLine('ok', 'The values of the snapshot are back. Undo in Changes takes this back.') : null, differences(isTags() ? listDiff : diff)], { class: 'flush-table', ...marks(isTags() ? listDiff : diff) });
    const made = (r, sentence) => (r.busy ? outcomeLine('busy', 'Reading the device.') : r.error ? failure(r.error, null, 'identify') : r.result ? [outcomeLine(r.result.tagError ? 'warning' : 'ok', r.result.tagError ? `The identity only: this device gives no tag list (${clean(r.result.tagError, 120)}).` : sentence(r.result)), downloads(r)] : null);
    const snapshots = () => [h('div', { class: 'columns-2' }, [pane(['Take a snapshot', info('snapshot')], 'Reads the identity and the values of the tags of a device into a file. Take one before you change values.', [picker('snapshot-device'),
      h('div', button({ id: 'snapshot', variant: 'flat', color: 'primary', disabled: !form.device || snapshot.busy, onClick: () => takeFile(snapshot, 'snapshot') }, 'Run')), made(snapshot, (x) => `Snapshot of ${x.tags} tags taken. It is the first file of the comparison.`)], marks(snapshot)), comparison(JSON_FILE, 'snapshot')])];
    const lists = () => [h('div', { class: 'columns-2' }, [h('div', { class: 'stack' }, [pane(['Export the tag list of a device', info('tagList')], 'The names and the types of its tags, without values.', [picker('export-device'), pick(form, 'format', 'Format', [{ title: 'CSV, for a spreadsheet', value: 'tags.csv' }, { title: 'JSON, for a program', value: 'tags.json' }], { class: 'field' }),
      h('div', button({ id: 'export', variant: 'flat', color: 'primary', disabled: !form.device || exported.busy, onClick: () => takeFile(exported, 'tags-export', { file: form.format }) }, 'Run')), made(exported, (x) => `Tag list of ${x.tags} tags exported.`)]),
    pane('Check a tag list', 'Finds the lines of a file that are not valid, before you use it. Nothing is sent to a device.', [file('check', 'check-file', 'The list', LIST_FILE), h('div', button({ id: 'check', variant: 'flat', color: 'primary', disabled: !form.check || checked.busy, onClick: () => checked.go('tags-check', { first: form.check.id }) }, 'Run')),
      checked.error ? failure(checked.error, null, 'tags-check') : checked.result ? (checked.result.problems.length ? [outcomeLine('warning', `${checked.result.problems.length} problems in the file.`), h('ul', { class: 'plain log', tabindex: 0 }, checked.result.problems.slice(0, 200).map((p, i) => h('li', { key: i }, device(p, 400))))] : outcomeLine('ok', `${checked.result.tags} tags, no problem.`)) : null])]), comparison(LIST_FILE, 'tag list')])];
    const line = () => [...(isTags() ? ['tags'] : []), 'diff', ...(form.with === 'device' ? ['--live'] : []), form.first ? form.first.name : 'FILE', form.with === 'device' ? form.device || 'DEVICE' : form.second ? form.second.name : 'OTHER'];
    return () => h('div', { class: 'view' }, [head('Compare', 'What changed on a device since a file was made, or between two files. Comparing reads only; "Write back…" changes the device.'), places('compare', state.tab, [['snapshots', 'Snapshots'], ['lists', 'Tag lists']]),
      ...(isTags() ? lists() : snapshots()), h(Command, { words: line() })]);
  },
};
