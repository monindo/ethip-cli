// The site: the devices of the network, how to find and open them, and a survey of many of them.
import { run } from '/api.js';
import { C, Command, blank, button, chip, clean, combo, device, failure, fold, head, heads, loading, mark, outcomeLine, pane, places, round, table, text } from '/parts.js';
import { about, addDevice, close, deviceName, healthOf, open, state } from '/state.js';
import { NeedBroadcast, downloads, progress, put, running, start, track, useRun } from '/work.js';
const { h, reactive, ref } = window.Vue;

export default {
  setup() {
    const form = reactive({ address: '', slot: '', wait: '3s' });
    const d = state.discovery;
    const asking = ref(false);
    const left = ref([]);
    const survey = track('survey');
    const doctor = useRun();
    const chosen = () => state.devices.map((x) => x.spec).filter((s) => !left.value.includes(s));

    async function find() {
      if (!(state.info && state.info.broadcast)) {
        asking.value = true;
        return;
      }
      asking.value = false;
      d.state = 'run';
      d.error = null;
      const r = await run('discover', { wait: form.wait });
      d.state = 'done';
      d.error = r.code === 0 ? null : r;
      const found = (r.result && r.result.devices) || [];
      d.count = found.length;
      found.forEach((x) => addDevice(x.address, x));
    }
    function add(e) {
      e.preventDefault();
      const spec = form.address.trim();
      const n = form.slot.trim();
      if (spec && (n === '' || /^\d{1,3}$/.test(n))) {
        open(spec, n === '' ? null : Number(n));
      }
    }
    async function look() {
      await start(survey, { devices: chosen(), snapshots: 'snapshots' });
      survey.files.forEach((f) => put(f, 'from the survey'));
    }

    const names = () => state.devices.map((x) => ({ title: clean(deviceName(x.spec) === x.spec ? x.spec : `${x.spec}, ${deviceName(x.spec)}`), value: x.spec }));
    const opener = () => pane('Open a device', 'Type the address of a device, or take one of the list.', [
      h('form', { class: 'form top', onSubmit: add }, [combo(form, 'address', 'Address or name', names(), { id: 'address', hint: 'Example: 192.0.2.10. A name of the site profile works too.', class: 'field' }), button({ id: 'open', type: 'submit', variant: 'flat', color: 'primary', disabled: !form.address.trim() }, 'Open')]),
      fold([text(form, 'slot', 'Slot of a module in a chassis', { id: 'slot', hint: 'Empty for a device without a chassis. Example: 0', term: 'slot', maxlength: 3, class: 'short' })])]);

    const checks = () => (doctor.busy ? loading('Checking the setup of this computer.') : doctor.error && !doctor.result ? failure(doctor.error, null, 'doctor')
      : doctor.result ? table(['Check', 'Result', 'Detail'], doctor.result.checks.map((c) => [c.check, c.ok ? chip('ok', 'good') : chip('warning', 'look'), c.detail]), 'Setup of this computer') : null);
    const none = () => h('div', { class: 'state-note bad', role: 'status' }, [h('p', { class: 'what' }, mark('warning', 'No device answered.')), h('p', { class: 'todo' }, [h('strong', 'What to do: '), 'Check that the broadcast address is the one of the subnet of the devices, that this computer has an address in that subnet, and that its firewall allows UDP port 44818. A device that does not answer broadcast requests opens by its address.']),
      h('div', { class: 'form' }, [button({ variant: 'outlined', onClick: find }, 'Try again'), button({ id: 'doctor', variant: 'outlined', disabled: doctor.busy, onClick: () => doctor.go('doctor', {}) }, 'Check this computer')]), checks()]);
    const row = (x) => {
      const i = x.identity || about(x.spec).identity;
      const known = about(x.spec).loaded || about(x.spec).error;
      return h('tr', { key: x.spec, class: ['pickable', state.device === x.spec && 'on'], onClick: () => open(x.spec, about(x.spec).slot) }, [
        h('td', h('a', { href: '#device', class: 'strong', onClick: (e) => { e.preventDefault(); } }, [i ? device(i.productName || 'No name') : device(x.spec)])),
        h('td', { class: 'mono' }, device(about(x.spec).slot === null ? x.spec : `${x.spec} slot ${about(x.spec).slot}`)), h('td', known ? chip(...healthOf(x.spec)) : h('span', { class: 'muted' }, i ? 'found' : 'not read yet')),
        h('td', { class: 'num' }, i ? i.vendorId : ''), h('td', { class: 'num' }, i ? i.deviceType : ''), h('td', { class: 'num' }, i ? i.revision : ''), h('td', { class: 'num' }, i ? i.serialNumber : ''),
        h('td', { class: 'row-actions' }, round('close', `Take ${clean(x.spec)} out of the list`, { size: 'x-small', onClick: (e) => { e.stopPropagation(); close(x.spec); } }))]);
    };
    const list = () => {
      if (d.state === 'run') {
        return pane(null, null, loading('Waiting for the devices to answer.'));
      }
      const parts = [];
      if (d.error) {
        parts.push(failure(d.error, find, 'discover'));
      } else if (d.state === 'done' && !d.count) {
        parts.push(none());
      } else if (d.state === 'done') {
        parts.push(outcomeLine('ok', `${d.count} device${d.count > 1 ? 's' : ''} answered on ${clean(state.info.broadcast)}.`));
      }
      if (state.devices.length) {
        parts.push(h('div', { class: 'wide-table' }, h('table', { class: 'list brief', 'aria-label': 'Devices' }, [h('thead', h('tr', heads(['Product', 'Address', 'State', 'Vendor', 'Type', 'Revision', 'Serial number', '']))), h('tbody', state.devices.map(row))])));
      } else if (!d.error && d.state !== 'done') {
        parts.push(blank('No device yet', 'Find the devices of a subnet, or open one device by its address.', button({ variant: 'outlined', onClick: find }, 'Find devices')));
      }
      return pane(state.devices.length ? 'Devices' : null, state.devices.length ? 'Select a device to open it. The list holds what answered and what you opened.' : null, parts, { class: 'flush' });
    };
    const devices = () => [asking.value && !(state.info && state.info.broadcast) ? h(NeedBroadcast, { onDone: find }) : null, opener(), list(),
      state.info && state.info.broadcast ? fold([text(form, 'wait', 'Time to wait for the answers', { hint: 'From 1s to 60s. Example: 3s', class: 'short' }), h('p', { class: 'hint' }, ['"Find devices" sends to ', h('span', { class: 'mono' }, clean(state.info.broadcast)), '. Change the address in Settings.'])], 'Options of "Find devices"') : null,
      h(Command, { words: ['discover', `--wait=${form.wait}`] })];

    const surveyed = () => (survey.state === 'none' ? null : running(survey) ? progress(survey, 'Reading the devices') : !survey.result ? failure(survey.end, look, 'survey') : [
      outcomeLine(survey.result.devices.some((x) => x.error) ? 'warning' : 'ok', `${survey.result.devices.filter((x) => !x.error).length} of ${survey.result.devices.length} devices read.`),
      table(['Device', 'Product', 'Revision', 'Serial number', 'Tags', 'Address setting'], survey.result.devices.map((x) => { const i = x.identity || {}; const n = x.network && x.network.interface; return [x.device, x.error ? chip('error', `no answer: ${clean(x.error, 80)}`) : i.productName, i.revision, i.serialNumber, x.error ? '' : x.tagError ? 'no tag list' : x.tags, n && typeof n === 'object' ? n.address : '']; }), 'Survey'),
      downloads(survey, 'survey.zip')]);
    const surveys = () => [pane('Survey', 'Reads the identity, the network settings and the tags of each device that you choose, and gives a snapshot of each one. Reads only.', [
      state.devices.length ? h('div', { class: 'checks' }, state.devices.map((x) => h(C.VCheckbox, { key: x.spec, label: clean(deviceName(x.spec) === x.spec ? x.spec : `${deviceName(x.spec)}, ${x.spec}`), modelValue: !left.value.includes(x.spec), 'onUpdate:modelValue': (v) => { left.value = v ? left.value.filter((s) => s !== x.spec) : [...left.value, x.spec]; }, hideDetails: true, density: 'compact', color: 'primary' })))
        : h('p', { class: 'muted' }, ['The list of devices is empty. ', h('a', { href: '#site/devices' }, 'Find or open devices first')]),
      h('div', button({ id: 'survey', variant: 'flat', color: 'primary', disabled: !chosen().length || running(survey), onClick: look }, 'Run')), surveyed()]),
    h(Command, { words: ['survey', '--snapshots=snapshots', ...(chosen().length ? chosen() : ['DEVICE'])] })];

    return () => h('div', { class: 'view' }, [
      head(state.info && state.info.site ? ['Site ', device(state.info.site, 64)] : 'Site', 'The devices of your network. Finding, opening and surveying devices reads only.', [button({ id: 'discover', variant: 'flat', color: 'primary', prependIcon: undefined, disabled: d.state === 'run', onClick: () => { if (state.tab !== 'devices') { window.location.hash = 'site/devices'; } find(); } }, 'Find devices')]),
      places('site', state.tab, [['devices', 'Devices', state.devices.length || null], ['survey', 'Survey']]),
      ...(state.tab === 'survey' ? surveys() : devices())]);
  },
};
