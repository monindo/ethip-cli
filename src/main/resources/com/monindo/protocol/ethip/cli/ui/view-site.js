// The site: the devices of the network, how to find and open them, and a report of many of them.
import { link, run, stop, upload } from '/api.js';
import { C, Command, blank, button, chip, clean, combo, device, failure, fold, head, heads, loading, mark, outcomeLine, pane, places, round, table, text } from '/parts.js';
import { about, addDevice, addressOf, chipsOf, close, deviceAt, deviceName, go, open, siteName, state } from '/state.js';
import { goOn, saveAsSite, unsavedLine } from '/sites.js';
import { NeedBroadcast, NeedOriginator, downloads, marks, progress, put, running, start, track } from '/work.js';
const { h, reactive, ref } = window.Vue;

// A device of this computer, to try the page without a controller. It refuses each write until the person allows it.
// It is kept here, because the person leaves this view and comes back.
const trial = reactive({ show: false, busy: false, writes: false, error: null, address: null, job: null });
const TRIAL = 'Simulated device';

export default {
  setup() {
    const form = reactive({ address: '', slot: '', wait: '3s' });
    const d = state.discovery;
    const asking = ref(false);
    const left = ref([]);
    const survey = track('survey');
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
      survey.files.forEach((f) => put(f, 'from the site report'));
    }

    const names = () => state.devices.map((x) => ({ title: clean(deviceName(x.spec) === x.spec ? x.spec : `${x.spec}, ${deviceName(x.spec)}`), value: x.spec }));
    const opener = () => pane('Open a device', 'Type the address of a device, or take one of the list.', [
      h('form', { class: 'form top', onSubmit: add }, [combo(form, 'address', 'Address or name', names(), { id: 'address', hint: 'Example: 192.0.2.10. A name of the site profile works too.', class: 'field' }), button({ id: 'open', type: 'submit', variant: 'flat', color: 'primary', disabled: !form.address.trim() }, 'Open')]),
      fold([text(form, 'slot', 'Slot of a module in a chassis', { id: 'slot', hint: 'Empty for a device without a chassis. Example: 0', term: 'slot', maxlength: 3, class: 'short' })])]);

    const none = () => h('div', { class: 'state-note bad', role: 'status' }, [h('p', { class: 'what' }, mark('warning', 'No device answered.')), h('p', { class: 'todo' }, [h('strong', 'What to do: '), 'Check that the broadcast address is the one of the subnet of the devices, that this computer has an address in that subnet, and that its firewall allows UDP port 44818. A device that does not answer broadcast requests opens by its address.']),
      h('div', { class: 'form' }, [button({ variant: 'outlined', onClick: find }, 'Try again'), button({ id: 'check-setup', variant: 'outlined', onClick: () => go('checks', 'setup') }, 'Check the setup')])]);
    const row = (x) => {
      const i = x.identity || about(x.spec).identity;
      const known = about(x.spec).loaded || about(x.spec).error;
      return h('tr', { key: x.spec, class: ['pickable', state.device === x.spec && 'on'], 'data-device': x.spec, onClick: () => open(x.spec) }, [
        h('td', h('a', { href: deviceAt(x.spec), class: 'strong', onClick: (e) => { e.preventDefault(); } }, device(deviceName(x.spec) === x.spec && i ? i.productName && i.productName !== x.spec ? `${x.spec}, ${i.productName}` : x.spec : deviceName(x.spec)))),
        h('td', { class: 'mono' }, device(addressOf(x.spec))), h('td', h('span', { class: 'chips-of' }, known || !i ? chipsOf(x.spec).map(([k, w]) => chip(k, w)) : chip('ok', 'answers'))),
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
        parts.push(h('div', { class: 'wide-table' }, h('table', { class: 'list brief', 'data-list': '', 'aria-label': 'Devices' }, [h('thead', h('tr', heads(['Device', 'Address', 'State', 'Vendor', 'Type', 'Revision', 'Serial number', '']))), h('tbody', state.devices.map(row))])));
      } else if (!d.error && d.state !== 'done') {
        parts.push(blank('No device yet', 'This page reaches the EtherNet/IP devices of your network: controllers, drives, I/O modules. Find the devices of a subnet, or open one device by its address. Nothing is sent before you do.', h('div', { class: 'form centre' }, [button({ variant: 'flat', color: 'primary', onClick: find }, 'Find devices'), button({ id: 'try-sim', variant: 'outlined', disabled: trial.busy, onClick: simulate }, 'Start a simulated device')])));
      }
      return pane(state.devices.length ? 'Devices' : null, state.devices.length ? 'Select a device to open it. The list holds what answered and what you opened.' : null, parts, { class: 'flush' });
    };
    async function simulate() {
      trial.show = true;
      if (!state.info.originator) {
        return;
      }
      Object.assign(trial, { busy: true, error: null, address: null });
      const file = await upload(new window.File(['name,type,count\nCounter,DINT,1\nSpeed,REAL,1\nRun,BOOL,1\nSetpoint,INT,1\nRecipe,DINT,20\n'], 'example.csv'));
      // The port of the protocol can be in use: the next free one is good too.
      for (let port = 44818; port < 44828 && !trial.address; port++) {
        let started;
        const up = new Promise((done) => { started = done; });
        const end = file.error ? Promise.resolve(file) : run('sim', { tags: file.id, bind: `127.0.0.1:${port}`, name: TRIAL, ...(trial.writes ? { allowWrite: ['127.0.0.1'] } : {}) }, { started: (id) => { trial.job = id; }, data: (v) => { if (String(v).startsWith('listening on ')) { started(null); } } });
        const failed = await Promise.race([up, end]);
        if (!failed) {
          trial.address = `127.0.0.1:${port}`;
        } else if (!/in use|bind/i.test(failed.error || '')) {
          trial.error = failed;
          break;
        } else {
          trial.error = failed;
        }
      }
      trial.busy = false;
      if (trial.address) {
        Object.assign(trial, { show: false, error: null });
        open(trial.address);
      }
    }
    async function again() {
      const old = trial.job;
      stop(old);
      for (let n = 0; n < 50 && link.jobs.some((j) => j.id === old && j.state !== 'ended'); n++) {
        await new Promise((r) => { window.setTimeout(r, 100); });
      }
      await simulate();
    }
    const trying = () => { const j = link.jobs.find((x) => x.operation === 'sim' && x.state !== 'ended'); return trial.show && state.info && !state.info.originator ? h(NeedOriginator, { why: 'The simulated device answers with your originator identity.', then: simulate })
      : trial.error ? failure(trial.error, simulate, 'settings') : j ? pane('Simulated device', 'It runs on this computer and ends with the program. Only programs of this computer can reach it.', [h('div', { class: 'form' }, [!j.command.includes(TRIAL) ? null : h(C.VCheckbox, { id: 'sim-writes', label: 'Let it accept writes', modelValue: j.command.includes('--allow-write'), disabled: trial.busy, 'onUpdate:modelValue': (v) => { Object.assign(trial, { writes: v, job: j.id }); again(); }, hideDetails: true, density: 'compact', color: 'primary' }), button({ variant: 'outlined', onClick: () => go('simulate', 'sim') }, 'Show it in Simulate'), button({ variant: 'outlined', onClick: () => stop(j.id) }, 'Stop')])]) : null; };
    const devices = () => [state.unknown ? h('div', { class: 'state-note', id: 'unknown', role: 'status' }, h('div', { class: 'form' }, [outcomeLine('warning', ['The address of the page names ', h('strong', device(state.unknown, 120)), siteName() ? ', and this site does not know that device. Nothing was sent.' : ', and this session does not know that device. Nothing was sent.']), button({ id: 'open-unknown', variant: 'outlined', onClick: () => open(state.unknown) }, 'Open it')])) : null,
      goOn(), unsavedLine(), trying(), asking.value && !(state.info && state.info.broadcast) ? h(NeedBroadcast, { then: find }) : null, opener(), list(),
      state.info && state.info.broadcast ? fold([text(form, 'wait', 'Time to wait for the answers', { hint: 'From 1s to 60s. Example: 3s', class: 'short' }), h('p', { class: 'hint' }, ['"Find devices" sends to ', h('span', { class: 'mono' }, clean(state.info.broadcast)), '. Change the address in Settings.'])], 'Options of "Find devices"') : null,
      state.devices.length && !siteName() ? h('div', { class: 'form' }, [button({ class: 'save-as', variant: 'outlined', onClick: () => saveAsSite() }, 'Save as a site…'), h('span', { class: 'hint' }, 'Keeps these devices and settings for the next start, in a file of this computer.')]) : null,
      h(Command, { words: ['discover', `--wait=${form.wait}`] })];

    const surveyed = () => (survey.state === 'none' ? null : running(survey) ? progress(survey, 'Reading the devices') : !survey.result ? failure(survey.end, look, 'survey') : [
      outcomeLine(survey.result.devices.some((x) => x.error) ? 'warning' : 'ok', `${survey.result.devices.filter((x) => !x.error).length} of ${survey.result.devices.length} devices read.`),
      table(['Device', 'Product', 'Revision', 'Serial number', 'Tags', 'Address setting'], survey.result.devices.map((x) => { const i = x.identity || {}; const n = x.network && x.network.interface; return [x.device, x.error ? chip('error', `no answer: ${clean(x.error, 80)}`) : i.productName, i.revision, i.serialNumber, x.error ? '' : x.tagError ? 'no tag list' : x.tags, n && typeof n === 'object' ? n.address : '']; }), 'Site report'),
      downloads(survey, 'site-report.zip')]);
    const surveys = () => [pane('Make the site report', 'Reads the identity, the network settings and the tags of each device that you choose, and gives a snapshot of each one. Reads only.', [
      state.devices.length ? h('div', { class: 'checks' }, state.devices.map((x) => h(C.VCheckbox, { key: x.spec, label: clean(deviceName(x.spec) === x.spec ? x.spec : `${deviceName(x.spec)}, ${x.spec}`), modelValue: !left.value.includes(x.spec), 'onUpdate:modelValue': (v) => { left.value = v ? left.value.filter((s) => s !== x.spec) : [...left.value, x.spec]; }, hideDetails: true, density: 'compact', color: 'primary' })))
        : h('p', { class: 'muted' }, ['The list of devices is empty. ', h('a', { href: '#/site/devices' }, 'Find or open devices first')]),
      h('div', button({ id: 'survey', variant: 'flat', color: 'primary', disabled: !chosen().length || running(survey), onClick: look }, 'Run')), surveyed()], marks(survey)),
    h(Command, { words: ['survey', '--snapshots=snapshots', ...(chosen().length ? chosen() : ['DEVICE'])] })];

    const siteAbout = () => { const d2 = state.info.profile && state.info.profile.description; return [d2 ? [device(d2, 200), '. '] : null, 'The devices of your network. Finding and opening them reads only.']; };
    return () => h('div', { class: 'view' }, [
      head(state.info && state.info.site ? ['Site ', device(state.info.site, 64)] : 'Site', siteAbout(), [button({ id: 'discover', variant: 'flat', color: 'primary', prependIcon: undefined, disabled: d.state === 'run', onClick: () => { if (state.tab !== 'devices') { go('site', 'devices'); } find(); } }, 'Find devices')]),
      places('site', state.tab, [['devices', 'Devices', state.devices.length || null], ['report', 'Site report']]),
      ...(state.tab === 'report' ? surveys() : devices())]);
  },
};
