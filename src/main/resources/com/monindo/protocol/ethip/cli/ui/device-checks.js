// Two checks of how the command works with this device: one that only reads, one that writes and puts back.
import { Command, button, chip, clean, failure, filled, flag, fold, info, many, mark, options, outcomeLine, pane, pick, round, table, tabs, text } from '/parts.js';
import { args, slotWords, state } from '/state.js';
import { downloads, locked, notes, progress, running, source, start, track, useRun } from '/work.js';
const { h, reactive } = window.Vue;

const verdicts = { pass: ['ok', 'pass'], variant: ['quiet', 'variant'], fail: ['error', 'fail'], 'not-applicable': ['quiet', 'not applicable'], 'no-answer': ['error', 'no answer'] };
const verdict = (o) => chip(...(verdicts[o] || ['quiet', clean(o)]));
const readFlags = { tags: '--tag', pccc: '--pccc', io: '--io', rpi: '--rpi', noConnections: '--no-connections' };
const writeFlags = { tags: '--tag', pccc: '--pccc', plc5: '--plc5', attributes: '--attribute', outputs: '--outputs', input: '--input', config: '--config', data: '--data', reset: '--reset' };
const n = (v) => /^\d+$/.test(String(v).trim());

export default {
  setup() {
    const spec = state.device;
    const form = reactive({ part: 'read' });
    const read = reactive({ tags: [], pccc: [], io: [], rpi: '100ms', noConnections: false });
    const row = reactive({ type: 'input-only', heartbeat: '', point: '', size: '', config: '' });
    const write = reactive({ tags: [], pccc: [], plc5: [], attributes: [], own: false, out: '', outSize: '', inPoint: '', inSize: '', config: '', data: '', reset: false });
    const probe = track('probe');
    const probeWrite = track('probe-write');
    const listed = useRun();
    const addIo = () => { read.io.push([row.type, row.heartbeat, row.point, row.size, row.config].filter((x) => x !== '').join(':')); Object.assign(row, { heartbeat: '', point: '', size: '', config: '' }); };
    const readCall = () => args(spec, filled({ ...read, rpi: read.io.length ? read.rpi : '' }));
    const writeCall = () => args(spec, filled({ tags: write.tags, pccc: write.pccc, plc5: write.plc5, attributes: write.attributes, reset: write.reset,
      ...(write.own ? { outputs: `${write.out}:${write.outSize}`, input: `${write.inPoint}:${write.inSize}`, config: write.config, data: write.data } : {}) }, ['config']));
    const something = () => write.tags.length || write.pccc.length || write.plc5.length || write.attributes.length || write.reset || (write.own && [write.out, write.outSize, write.inPoint, write.inSize].every(n));
    const originator = () => (state.info && state.info.originator ? null : h('p', { class: 'hint' }, ['Without your originator identity, the checks of connections and of data files are not run. The Data files tab asks for it.', info('originator')]));

    const report = (t, name) => {
      if (t.state === 'none') {
        return null;
      }
      if (running(t)) {
        return pane('Progress', null, [source(t), progress(t, 'Starting the checks'), t.steps.length ? table(['Check', 'Verdict'], t.steps.slice().reverse().map((s) => [s.step, verdict(s.outcome)]), 'Checks that ended') : null]);
      }
      const r = t.result && t.result.report;
      if (!r) {
        return t.code === 0 ? null : pane('Result', null, failure(t.end, null, t.operation));
      }
      const bad = r.checks.filter((c) => c.outcome === 'fail' || c.outcome === 'no-answer').length;
      return pane('Result', null, [outcomeLine(bad ? 'error' : 'ok', bad ? `${bad} of ${r.checks.length} checks need a look.` : `${r.checks.length} checks ran, none failed.`),
        table(['Check', 'Verdict', 'Requests', 'Detail'], [...r.checks.map((c) => [c.name, verdict(c.outcome), c.requests, c.detail]), ...r.notRun.map((x) => [x.name, chip('quiet', 'not run'), 0, x.reason])], 'Checks'),
        notes(t.notes.filter((x) => !x.startsWith('> ') && x !== 'It holds the address, the names and the values of the device.')), downloads(t, `${name}.zip`),
        h('p', { class: 'hint' }, 'The report holds the address, the names and the values of the device. The page sends it to nobody.')], { class: 'flush-table' });
    };
    const reading = () => [pane(['Device check', info('deviceCheck')], 'Reads the device in many ways and gives a verdict for each one. It changes no value. It opens connections for a short time, also in a read-only session. Use a device on a test bench.', [originator(),
      h('div', { class: 'form top pair' }, [many(read, 'tags', 'Tag to read', { id: 'probe-tag', hint: 'Only when the device gives no tag list. Example: Counter' }), many(read, 'pccc', 'Data file address', { hint: 'For an SLC 500, a MicroLogix or a PLC-5. Example: N7:0', term: 'dataFile' })]),
      fold([flag(read, 'noConnections', 'Open no connection', { disabled: read.io.length > 0 }),
        read.noConnections ? null : h('div', { class: 'stack' }, [h('h3', ['Receive I/O data for 3 seconds', info('point')]), h('div', { class: 'form top wraps' }, [pick(row, 'type', 'Type', ['input-only', 'listen-only'], { class: 'short' }), text(row, 'heartbeat', 'Heartbeat point', { class: 'short', hint: 'Example: 152' }), text(row, 'point', 'Input point', { class: 'short', hint: 'Example: 100' }), text(row, 'size', 'Octets', { class: 'short', hint: 'Example: 32' }), text(row, 'config', 'Configuration', { class: 'short', hint: 'Or empty' }),
          button({ variant: 'outlined', disabled: ![row.heartbeat, row.point, row.size].every(n) || (row.config !== '' && !n(row.config)), onClick: addIo }, 'Add')]),
        read.io.length ? h('div', { class: 'chips' }, [...read.io.map((t, i) => h('span', { class: 'chip num', key: t }, [clean(t), round('close', `Remove ${clean(t)}`, { size: 'x-small', onClick: () => read.io.splice(i, 1) })])), text(read, 'rpi', 'Packet interval', { class: 'short', term: 'interval' })]) : null,
        read.io.some((t) => t.startsWith('listen-only')) ? h('p', mark('warning', 'A listen-only connection can stop the data of its owner when it closes. The page asks before it starts.')) : null])], 'More options: I/O connections'),
      h('div', button({ id: 'probe', variant: 'flat', color: 'primary', disabled: running(probe), onClick: () => start(probe, readCall()) }, 'Run'))]), report(probe, 'check')];
    const candidates = () => (listed.busy ? outcomeLine('busy', 'Reading the tags.') : listed.error ? failure(listed.error, null, 'tags') : listed.result && listed.result.candidates ? h('div', { class: 'scroll', tabindex: 0 }, table(['Tag', 'Type', 'Value', ''], listed.result.candidates.map((c) => [c.name, c.type, c.value === null ? '' : String(c.value), write.tags.includes(c.name) ? chip('ok', 'chosen') : button({ variant: 'outlined', onClick: () => write.tags.push(c.name) }, 'Choose')]), 'Tags')) : null);
    const writing = () => [pane(['Write check', info('writeCheck')], 'Each value that you name changes for a moment; then the command puts the value before back. For a test bench only: choose data that moves no equipment.', locked() ? [locked()] : [originator(),
      h('div', { class: 'form top pair' }, [many(write, 'tags', 'Tag to write', { id: 'pw-tag', hint: 'Example: Setpoint' }), many(write, 'attributes', 'Attribute to write', { hint: 'class/instance/attribute. Example: 0x64/1/3', term: 'path' })]),
      h('div', { class: 'form' }, [button({ variant: 'outlined', disabled: listed.busy, onClick: () => listed.go('probe-write', args(spec)) }, 'Choose from the tags of the device')]), candidates(),
      fold([h('div', { class: 'form top pair' }, [many(write, 'pccc', 'SLC 500 or MicroLogix address', { hint: 'Example: N7:0', term: 'dataFile' }), many(write, 'plc5', 'PLC-5 address', { hint: 'Example: N7:0' })]),
        flag(write, 'own', 'Take the outputs for some seconds'), write.own ? h('div', { class: 'stack inset' }, [h('div', { class: 'form top wraps' }, [text(write, 'out', 'Output point', { class: 'short', term: 'point' }), text(write, 'outSize', 'Output octets', { class: 'short' }), text(write, 'inPoint', 'Input point', { class: 'short' }), text(write, 'inSize', 'Input octets', { class: 'short' }), text(write, 'config', 'Configuration', { class: 'short', hint: 'Or empty' })]),
          text(write, 'data', 'Octets to send in run mode, hexadecimal', { hint: 'Empty: zeros in idle, and the device applies nothing.', class: 'wide-field' }), write.data ? h('p', mark('warning', 'The device applies these outputs: equipment can move.')) : null]) : null,
        flag(write, 'reset', 'Restart the device at the end', { id: 'pw-reset' }), write.reset ? h('p', mark('warning', 'The device and the process that it controls stop for some time.')) : null], 'More options: data files, outputs, restart'),
      h('div', { class: 'form' }, [button({ id: 'probe-write', variant: 'outlined', disabled: running(probeWrite) || !something(), onClick: () => start(probeWrite, writeCall()) }, 'Run the write check…'), something() ? null : h('span', { class: 'hint' }, 'Name at least one value to write.')])]), report(probeWrite, 'write-check')];
    return () => [tabs(form, 'part', [['read', 'Device check, reads only'], ['write', 'Write check, changes values']]), ...(form.part === 'read' ? reading() : writing()),
      h(Command, { words: form.part === 'read' ? ['probe', ...options(readCall(), readFlags), ...slotWords(spec), spec] : ['probe-write', ...options(writeCall(), writeFlags), ...slotWords(spec), spec] })];
  },
};
