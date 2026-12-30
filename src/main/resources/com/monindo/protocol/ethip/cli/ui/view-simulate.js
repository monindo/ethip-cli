// Devices that this computer runs: a simulated one, or one from a configuration file.
import { link, stop } from '/api.js';
import { Command, blank, button, clean, device, failure, filled, flag, fold, head, info, many, mark, options, outcomeLine, pane, pick, places, text } from '/parts.js';
import { open, state } from '/state.js';
import { unsavedLine } from '/sites.js';
import { FileField, NeedOriginator, marks, notes, progress, running, start, track, useRun } from '/work.js';
const { h, reactive } = window.Vue;

const simFlags = { tags: '--tags', from: '--from', bind: '--bind', allowWrite: '--allow-write', name: '--name', acceptExtraData: '--accept-extra-data', duration: '--duration' };
const serveFlags = { watchConfig: '--watch-config', metrics: '--metrics', metricsAllowFrom: '--metrics-allow-from', duration: '--duration' };
const local = (a) => /^(127\.|localhost|\[::1\])/.test(a.trim());

export default {
  setup() {
    const sim = reactive({ file: null, bind: '127.0.0.1:44818', allowWrite: [], name: 'ethip-sim', acceptExtraData: false, duration: '' });
    const serve = reactive({ file: 0, watchConfig: false, metrics: '', metricsAllowFrom: [], duration: '' });
    const simJob = track('sim');
    const serveJob = track('serve');
    const check = useRun();
    const isSnapshot = () => sim.file && !/tags|\.csv$/i.test(sim.file.name) && /\.json$/i.test(sim.file.name);
    const simCall = () => filled({ [isSnapshot() ? 'from' : 'tags']: sim.file ? sim.file.id : '', bind: sim.bind, allowWrite: sim.allowWrite, name: sim.name, acceptExtraData: sim.acceptExtraData, duration: sim.duration });
    const simShown = () => ({ ...simCall(), ...(sim.file ? { [isSnapshot() ? 'from' : 'tags']: sim.file.name } : {}) });
    const serveCall = () => ({ file: serve.file, ...filled({ watchConfig: serve.watchConfig, metrics: serve.metrics, metricsAllowFrom: serve.metrics ? serve.metricsAllowFrom : [], duration: serve.duration }) });
    const network = (address) => (address.trim() && !local(address) ? h('p', mark('warning', 'Other computers can connect to this address.')) : null);
    const listens = (t) => { const line = t.data.map((d) => String(d.value)).filter((s) => s.startsWith('listening on ')).pop(); return line ? line.replace(/^listening on (\S+) .*$/, '$1') : null; };
    const others = (operation, mine) => link.jobs.filter((j) => j.operation === operation && j.state !== 'ended' && j.id !== mine.id);

    const job = (t) => {
      const address = listens(t);
      if (t.state === 'none' && !others(t.operation, t).length) {
        return null;
      }
      return pane('State', null, [running(t) ? [progress(t, address ? `Listens on ${address}` : 'Starting'), address ? h('div', { class: 'form' }, [button({ class: 'open-device', variant: 'outlined', onClick: () => open(address) }, 'Open this device')]) : null] : null,
        t.state === 'end' ? (t.code === 0 ? outcomeLine('quiet', 'The device is stopped. Its clients have no answer any more.') : failure(t.end, null, t.operation)) : null, t.data.length ? h('ul', { class: 'plain log', tabindex: 0 }, t.data.slice(-100).map((d, i) => h('li', { key: i }, device(String(d.value).replace(/ Ctrl\+C stops\.$/, ''), 1000)))) : null, t.state === 'end' && t.code !== 0 ? null : notes(t.notes),
        ...others(t.operation, t).map((j) => h('div', { key: j.id, class: 'form' }, [h('code', { class: 'grow' }, clean(j.command, 200)), button({ variant: 'outlined', onClick: () => stop(j.id) }, 'Stop')]))], marks(t));
    };
    const simulate = () => [unsavedLine(), state.info.originator ? null : h(NeedOriginator, { why: 'The simulated device answers with your originator identity.' }), pane('Simulate a device', 'A device with the tags of a tag list, each with the value 0, or with the tags and the values of a snapshot. For tests only: never on the network of a real site.', [
      h(FileField, { id: 'sim-file', label: 'Tag list or snapshot', accept: '.csv,.json', kinds: /\.(csv|json)$/i, modelValue: sim.file, 'onUpdate:modelValue': (v) => { sim.file = v; } }), sim.file ? h('p', { class: 'hint' }, isSnapshot() ? 'Used as a snapshot: tags and values.' : 'Used as a tag list: each value starts at 0.') : h('p', { class: 'hint' }, 'Compare makes both files from a real device.'),
      text(sim, 'bind', 'Address to listen on', { id: 'sim-bind', hint: 'An address of this computer and a port. Example: 127.0.0.1:44818', term: 'listenAddress', class: 'field' }), network(sim.bind),
      fold([text(sim, 'name', 'Product name', { hint: 'What the device answers as its name.', class: 'field' }), text(sim, 'duration', 'Stop after', { hint: 'Empty: until you stop it. Example: 30m', class: 'short' }),
        many(sim, 'allowWrite', 'Client that may write', { hint: 'An address or a network. Example: 127.0.0.1', term: 'allowWrite' }), h('p', { class: 'hint' }, sim.allowWrite.length ? 'These clients can write every tag.' : 'Without a client here, the device refuses every write.'), flag(sim, 'acceptExtraData', 'Accept writes with more octets than the values declare')]),
      h('div', button({ id: 'sim', variant: 'flat', color: 'primary', disabled: running(simJob) || !state.info.originator || !sim.file || !sim.bind.trim(), onClick: () => start(simJob, simCall()) }, 'Start'))]), job(simJob)];
    const configurations = () => (state.info && state.info.configurations) || [];
    const serving = () => (!configurations().length ? [pane(null, null, blank('No configuration was given', 'A configuration can start programs of this computer. For this reason the page runs only the files that were named when the command started: ethip ui --serve-config FILE.'))]
      : [pane(['Serve a configuration', info('serveConfiguration')], 'A device whose values come from the programs, files or generators that a configuration file names. The file gives the address, the tags and who may write.', [
        pick(serve, 'file', 'Configuration', configurations().map((c, i) => ({ title: clean(c), value: i })), { class: 'field', hint: 'The files that were named when the command started.' }),
        fold([text(serve, 'metrics', 'Metrics address', { hint: 'Empty for no metrics. Example: 127.0.0.1:9100', term: 'metrics', class: 'field' }), serve.metrics.trim() ? [network(serve.metrics), many(serve, 'metricsAllowFrom', 'Client that may read the metrics', { hint: 'The metrics have no authentication. Example: 127.0.0.1' })] : null,
          text(serve, 'duration', 'Stop after', { hint: 'Empty: until you stop it. Example: 8h', class: 'short' }), flag(serve, 'watchConfig', 'Read the file again when it changes')]),
        h('div', { class: 'form' }, [button({ id: 'serve', variant: 'flat', color: 'primary', disabled: running(serveJob), onClick: () => start(serveJob, serveCall()) }, 'Start'), button({ id: 'serve-check', variant: 'outlined', disabled: check.busy, onClick: () => check.go('serve-check', { file: serve.file }) }, 'Check the file')]),
        check.error ? failure(check.error, null, 'serve-check') : check.result ? outcomeLine(check.result.failedSources.length ? 'warning' : 'ok', check.result.failedSources.length ? `These sources failed: ${clean(check.result.failedSources.join(', '), 500)}.` : `${check.result.tags} tags and ${check.result.assemblies} assemblies; every source works.`) : null]), job(serveJob)]);
    return () => h('div', { class: 'view' }, [head('Simulate', 'Devices that this computer runs, to test a client without a controller. Nothing is sent to a device of the site.'), places('simulate', state.tab, [['sim', 'Devices'], ['serve', 'Serve a configuration']]),
      ...(state.tab === 'serve' ? serving() : simulate()),
      h(Command, { words: state.tab === 'serve' ? ['serve', ...options(serveCall(), serveFlags), configurations()[serve.file] || 'FILE'] : ['sim', ...options(simShown(), simFlags)] })]);
  },
};
