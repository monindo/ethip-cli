// The record of the changes that this computer sent, in groups of one session, and their undo.
import { Command, blank, button, chip, clean, combo, device, failure, fold, head, heads, info, loading, outcomeLine, pane, pick, shown } from '/parts.js';
import { addressOf, nameFor, state } from '/state.js';
import { locked, useChange, useRun } from '/work.js';
const { h, reactive, onMounted } = window.Vue;

// The changes that the command can write back.
const undoable = new Set(['write', 'set-attribute', 'set-assembly']);
const when = (t) => clean(String(t || '')).replace('T', ' ').replace(/\.\d+Z$|Z$/, '');
const by = { ui: 'this page', cli: 'a terminal', mcp: 'an AI agent', serve: 'a client of a served device' };
// The result of one change, as the record keeps it: "ok", "accepted" for a write that a served device took, or the status of the refusal.
const result = (r) => { const s = String(r); const cip = /^cip:(\d+)$/.exec(s); return s === 'ok' || s === 'accepted' ? chip('ok', 'accepted') : cip ? chip('error', `refused, status 0x${Number(cip[1]).toString(16).toUpperCase().padStart(2, '0')}`) : chip('error', clean(s, 60)); };

export default {
  setup() {
    // The record has the address of a device, not the name that the site gives it.
    const form = reactive({ session: '', last: 100, device: state.only ? addressOf(state.only) : null });
    state.only = null;
    const log = useRun();
    const undo = useChange();
    const read = () => log.go('audit-log', { ...(String(form.session || '').trim() ? { session: String(form.session).trim() } : {}), last: form.last });
    onMounted(read);
    async function back(session) {
      const r = await undo.go('undo', session ? { session } : {});
      if (r.sent) {
        read();
      }
    }
    const value = (v) => h('span', { class: ['num', shown(v).length < 20 && 'nowrap'] }, shown(v));
    // The newest session first; in a session, the newest change first.
    const sessions = () => {
      const groups = new Map();
      for (const l of log.result.lines.filter((x) => !form.device || x.device === form.device).reverse()) {
        if (!groups.has(l.session)) {
          groups.set(l.session, []);
        }
        groups.get(l.session).push(l);
      }
      return [...groups];
    };
    // One group of rows for each session: who sent it and its undo are in the first row.
    const group = ([id, lines]) => {
      const can = lines.some((l) => undoable.has(l.service) && l.via !== 'serve') && !(state.info && state.info.readOnly);
      return h('tbody', { key: id, class: 'session' }, lines.map((l, i) => h('tr', { key: i }, [
        i ? null : h('td', { class: 'who', rowspan: lines.length }, [h('div', by[l.via] || clean(l.via)), h('div', { class: 'muted mono', title: 'The identifier of the session' }, clean(id, 8).replace('…', '')), lines[0].site ? h('div', { class: 'muted' }, ['site ', device(lines[0].site, 64)]) : null]),
        h('td', { class: 'time nowrap' }, when(l.time)), h('td', [nameFor(l.device) && l.site === state.info.site ? h('div', device(nameFor(l.device))) : null, h('span', { class: 'mono' }, device(l.device))]), h('td', clean(l.service)), h('td', device(l.target, 300)), h('td', l.before === null ? h('span', { class: 'muted' }, 'not read') : value(l.before)), h('td', value(l.sent)), h('td', result(l.result)),
        i ? null : h('td', { class: 'row-actions', rowspan: lines.length }, can ? button({ class: 'undo', variant: 'outlined', disabled: undo.busy, title: 'Writes the values before of this session back', onClick: () => back(id) }, 'Undo…') : null)])));
    };
    const record = () => pane(null, null, h('div', { class: 'wide-table' }, h('table', { class: 'list record', 'aria-label': 'Changes' }, [h('thead', h('tr', heads(['Sent by', 'Time, UTC', 'Device', 'What', 'Target', 'Before', 'Sent', 'Result', '']))), ...sessions().map(group)])), { class: 'flush' });
    const skipped = () => {
      const r = undo.done && undo.done.result;
      return r && r.skipped && r.skipped.length ? h('div', { class: 'state-note' }, [outcomeLine('warning', `${r.skipped.length} change${r.skipped.length > 1 ? 's were' : ' was'} left as ${r.skipped.length > 1 ? 'they are' : 'it is'}:`), ...r.skipped.map((s, i) => h('p', { key: i }, [device(`${s.device} ${s.name}: ${s.reason}`)]))]) : null;
    };
    return () => h('div', { class: 'view' }, [
      head('Changes', ['Every change that this computer sent to a device, with the value before. Undo writes the values before one session back: it changes the device.', info('undo')], [button({ id: 'audit-read', variant: 'outlined', disabled: log.busy, onClick: read }, 'Read again')]),
      log.result && (log.result.lines.length || form.device) ? h('div', { class: 'form' }, pick(form, 'device', 'Device', [{ title: 'All devices', value: null }, ...[...new Set([...(form.device ? [form.device] : []), ...log.result.lines.map((l) => l.device)])].map((d) => ({ title: clean(d, 80), value: d }))], { id: 'changes-device' })) : null,
      locked(), undo.busy ? outcomeLine('busy', 'Reading the values now.') : null, undo.error ? failure(undo.error, null, 'undo') : null, undo.done && undo.done.sent ? outcomeLine('ok', 'The values before are back in the device.') : null, skipped(),
      log.error ? pane(null, null, failure(log.error, read, 'audit-log')) : !log.result ? pane(null, null, loading('Reading the record of changes.')) : sessions().length ? record()
        : log.result.lines.length ? pane(null, null, blank('No change of this device', 'The lines that the page read have no change of it. Read more lines, or choose all devices.'))
        : pane(null, null, blank('No change yet', 'This computer sent no change to a device. A write in the Tags tab of a device comes here, with the value before.')),
      fold([h('form', { class: 'form top', onSubmit: (e) => { e.preventDefault(); read(); } }, [pick(form, 'last', 'Lines to read', [20, 100, 500, 2000], { class: 'short', hint: 'The newest ones', 'onUpdate:modelValue': (v) => { form.last = v; read(); } }),
        combo(form, 'session', 'Only one session', log.result ? [...new Set(log.result.lines.map((l) => l.session))].map((s) => ({ title: clean(s, 8).replace('…', ''), value: s })) : [], { id: 'audit-session', hint: 'The first characters of its identifier are sufficient. Empty for all', term: 'session', clearable: true }), button({ type: 'submit', variant: 'outlined' }, 'Run')])], 'More options'),
      h(Command, { words: ['audit', 'log', ...(String(form.session || '').trim() ? [`--session=${String(form.session).trim()}`] : []), `--last=${form.last}`] })]);
  },
};
