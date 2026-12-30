// One I/O connection to the device, as a scanner opens it.
import { Command, Octets, blank, button, choice, clean, failure, filled, flag, fold, info, mark, options, outcomeLine, pane, text } from '/parts.js';
import { args, state } from '/state.js';
import { unsavedLine } from '/sites.js';
import { NeedOriginator, locked, notes, progress, running, source, start, track } from '/work.js';
const { h, reactive, computed } = window.Vue;

const flags = { input: '--input', rpi: '--rpi', duration: '--duration', config: '--config', heartbeat: '--heartbeat', listenOnly: '--listen-only', outputs: '--outputs', data: '--data', run: '--run' };
const n = (v) => /^\d+$/.test(String(v).trim());
const kinds = [['input-only', 'Receive the inputs', 'Input only: this computer receives the data of the device and sends heartbeats. No output changes.'],
  ['listen-only', 'Join the connection of another scanner', 'Listen only: receives the same data as the owner. Some devices stop the data of the owner when this connection closes.'],
  ['owner', 'Drive the outputs', 'Owner: this computer sends the output data and receives the inputs. In run mode, equipment can move.']];

export default {
  setup() {
    const spec = state.device;
    const form = reactive({ kind: 'input-only', point: '', size: '', heartbeat: '', out: '', outSize: '', config: '', rpi: '100ms', duration: '1m', data: '', run: false });
    const listen = track('io-listen');
    const owner = track('io-run');
    const owns = () => form.kind === 'owner';
    const job = () => (running(listen) ? listen : running(owner) ? owner : owns() ? owner : listen);
    const outData = computed(() => { const size = n(form.outSize) ? Math.min(Number(form.outSize), 500) : 0; return form.data.slice(0, size * 2).padEnd(size * 2, '0'); });
    const call = () => args(spec, filled({ input: `${form.point}:${form.size}`, rpi: form.rpi, duration: form.duration, config: form.config,
      ...(owns() ? { outputs: `${form.out}:${form.outSize}`, data: outData.value, run: form.run } : { heartbeat: form.heartbeat, listenOnly: form.kind === 'listen-only' }) }, ['config', 'heartbeat']));
    const ready = () => n(form.point) && n(form.size) && (owns() ? n(form.out) && n(form.outSize) : n(form.heartbeat));
    const missing = () => (ready() ? null : `Still needed: ${[!n(form.point) && 'the input point', !n(form.size) && 'the input size', owns() && !n(form.out) && 'the output point', owns() && !n(form.outSize) && 'the output size', !owns() && !n(form.heartbeat) && 'the heartbeat point'].filter(Boolean).join(', ')}.`);
    const connection = () => {
      const t = job();
      const last = t.data[t.data.length - 1];
      const open = running(t) && last;
      return pane('Connection', null, [source(t), running(t) ? progress(t, last ? 'The connection is open' : 'Opening the connection') : null,
        t.state === 'end' ? (t.code === 0 ? outcomeLine('quiet', `The connection is closed. ${t.data.length} changes of the input data came.`) : failure(t.end, null, t.operation)) : null, running(t) || t.code !== 0 ? null : notes(t.notes),
        last ? h('div', { class: 'stack' }, [h('p', [open ? mark(last.value.run ? 'ok' : 'warning', last.value.run ? 'The device is in run mode' : 'The device is idle') : h('span', { class: 'muted' }, 'The last input data'), h('span', { class: 'muted num after' }, `${t.data.length} changes, the last at ${clean(last.time).slice(11, 19)} UTC`)]), h('h3', 'Input data'), h(Octets, { modelValue: last.value.input || '', label: 'Input data' })])
          : t.state === 'none' ? blank('No connection yet', 'The input data of the device shows here: its octets, the bits of one octet and the numbers that start there.') : null]);
    };
    return () => {
      const busy = running(listen) || running(owner);
      const lock = locked();
      if (state.info && !state.info.originator) {
        return h(NeedOriginator, { why: 'An I/O connection carries the vendor id and the serial number of the scanner.' });
      }
      return [unsavedLine(), h('div', { class: 'columns-2' }, [pane('Open a connection', 'Take the connection points and the sizes from the documentation of the device or from its EDS file. The page shows the connection first, then asks.', lock || h('form', { class: 'stack', onSubmit: (e) => { e.preventDefault(); start(owns() ? owner : listen, call()); } }, [
        choice(form, 'kind', kinds, { id: 'io-kind', disabled: busy }),
        h('div', { class: 'form top pair' }, [text(form, 'point', 'Input point', { id: 'io-point', hint: 'The assembly that the device sends. Example: 100', term: 'point' }), text(form, 'size', 'Input size, octets', { id: 'io-size', hint: 'Example: 32' })]),
        owns() ? h('div', { class: 'form top pair' }, [text(form, 'out', 'Output point', { id: 'io-out', hint: 'The assembly that the device receives. Example: 150', term: 'owner' }), text(form, 'outSize', 'Output size, octets', { id: 'io-outsize', hint: 'Example: 32' })])
          : h('div', { class: 'form top pair' }, [text(form, 'heartbeat', 'Heartbeat point', { id: 'io-heartbeat', hint: form.kind === 'listen-only' ? 'The listen-only point of the device. Example: 153' : 'The input-only point of the device. Example: 152', term: 'heartbeat' })]),
        fold([h('div', { class: 'form top pair' }, [text(form, 'rpi', 'Packet interval', { hint: 'Example: 100ms', term: 'interval' }), text(form, 'duration', 'Duration', { hint: 'The connection closes after it. 1h at most.' })]), text(form, 'config', 'Configuration assembly', { id: 'io-config', hint: 'Empty when the documentation names none.', term: 'configuration', class: 'short' })]),
        owns() && outData.value ? h('div', { class: 'stack' }, [h('h3', 'Output data'), h(Octets, { edit: !busy, label: 'Output data', modelValue: outData.value, 'onUpdate:modelValue': (v) => { form.data = v; } }), flag(form, 'run', 'Run mode: the device applies the outputs, and equipment can move', { id: 'io-run' }), form.run ? null : h('p', { class: 'hint' }, 'In idle, the device receives the data and does not apply it.')]) : null,
        h('div', { class: 'form' }, [button({ id: 'io-open', type: 'submit', variant: 'outlined', disabled: busy || !ready() }, 'Open the connection…'), missing() ? h('span', { class: 'hint' }, missing()) : null])])), connection()]),
      h(Command, { words: ['io', owns() ? 'run' : 'listen', ...options(call(), flags).filter((w) => !/=:$/.test(w)), spec] })];
    };
  },
};
