// The page of one device: what it is and how it is, then one tab for each kind of its data, and its checks.
import { C, Command, blank, button, chip, choice, clean, device, facts, failure, head, icon, info, loading, outcomeLine, pane, places, shown, table, text, useNow, age } from '/parts.js';
import { about, addressOf, args, chipsOf, close, deviceName, go, interval, intervals, load, open, problems, place, remember, state } from '/state.js';
import { canName, nameDevice, saveAsSite } from '/sites.js';
import { downloads, locked, put, useChange, useRun } from '/work.js';
import ChecksTab from '/device-checks.js';
import FilesTab from '/device-files.js';
import IoTab from '/device-io.js';
import ObjectsTab from '/device-objects.js';
import TagsTab from '/device-tags.js';
const { h, reactive, ref, watch, onMounted, onBeforeUnmount } = window.Vue;

// Live reads values: these tabs show some.
const follows = { tags: true, files: true };

const kinds = { info: 'info', warning: 'warning', error: 'error', problem: 'warning' };
const names = { interfaceStatus: 'Interface status', configurationCapability: 'Configuration capability', configurationControl: 'Configuration control', hostName: 'Host name', speedMbps: 'Speed, Mbit/s', linkFlags: 'Link flags', macAddress: 'MAC address', address: 'Address', mask: 'Network mask', gateway: 'Gateway', nameServer: 'Name server', nameServer2: 'Second name server', domain: 'Domain name' };
const flat = (o) => Object.entries(o).flatMap(([k, v]) => (v !== null && typeof v === 'object' ? flat(v) : [[names[k] || clean(k), shown(v)]]));
const resets = [['0', 'Restart', 'The device restarts as after a power cycle. Its configuration stays.'], ['1', 'Restart with the factory defaults', 'The configuration of the device is lost, also its network settings.'], ['2', 'Factory defaults, keep the network settings', 'The configuration is lost. The address of the device stays.']];
const tabs = { tags: TagsTab, files: FilesTab, objects: ObjectsTab, io: IoTab, checks: ChecksTab };

const Overview = {
  setup() {
    const spec = state.device;
    const d = about(spec);
    const network = useRun();
    const ping = useRun();
    const chassis = useRun();
    const form = reactive({ count: '4', slots: '17' });
    const read = () => network.go('network', args(spec));
    onMounted(read);
    watch(() => d.again, read);
    const number = (t, other) => (/^\d+$/.test(t) ? Number(t) : other);
    const times = () => { const all = ping.result.replies.filter((x) => x.milliseconds !== null).map((x) => x.milliseconds); return all.length ? `${ping.result.answered} of ${ping.result.replies.length} requests answered, ${Math.min(...all)} to ${Math.max(...all)} ms.` : 'No request was answered.'; };
    const parts = [['tags', 'Tags', 'The named variables of a Logix controller: read, follow and write them.'], ['files', 'Data files', 'The numbered tables of an SLC 500, a MicroLogix or a PLC-5.'], ['objects', 'Objects', 'The attributes and the assemblies of any device, as raw data.'],
      ['io', 'I/O', 'Open an I/O connection as a scanner does, and see its data.'], ['checks', 'Checks', 'Check on a test bench how the command works with this device.']];
    const count = () => (d.tags ? `${d.tags.length.toLocaleString('en')} tags` : d.tagError ? 'no tag list' : null);
    return () => {
      const i = d.identity;
      const bad = problems(d.health);
      const findings = d.health ? d.health.findings : [];
      return h('div', { class: 'columns-2' }, [h('div', { class: 'stack' }, [
        pane('Health', 'What the status word, the link and the network settings of the device say.', [d.healthError ? failure({ error: d.healthError, code: 4 }, null, 'health') : !d.health ? (d.loading ? loading('Reading the device.') : null)
          : [outcomeLine(bad.length ? 'warning' : 'ok', bad.length ? `${bad.length} finding${bad.length > 1 ? 's need' : ' needs'} a look.` : 'No problem found in what the device gives.'),
            findings.length ? h('ul', { class: 'plain findings' }, findings.map((f, n) => h('li', { key: n, class: f.severity }, [icon(kinds[f.severity] || 'info', 16), h('span', [h('strong', clean(f.check)), ': ', clean(f.message, 400)])]))) : null,
            findings.some((f) => f.severity === 'info' && /cannot be read/.test(f.message)) ? h('p', { class: 'hint' }, '"cannot be read" means that the device does not have this value. It is no fault.') : null]], { id: 'health' }),
        pane('Network settings', 'As the device gives them.', [network.error ? failure(network.error, read, 'network') : !network.result ? loading('Reading the network settings.') : Object.keys(network.result.network).length ? facts(flat(network.result.network)) : h('p', { class: 'muted' }, 'This device gives no network settings.'),
          h('h3', 'Response time'), h('div', { class: 'form' }, [text(form, 'count', 'Requests', { hint: '1 to 100', class: 'short' }), button({ id: 'ping', variant: 'outlined', disabled: ping.busy, onClick: () => ping.go('ping', args(spec, { count: number(form.count, 4) })) }, 'Run')]),
          ping.busy ? outcomeLine('busy', 'Measuring.') : ping.error ? failure(ping.error, null, 'ping') : ping.result ? outcomeLine(ping.result.answered ? 'ok' : 'error', times()) : null]),
        pane(['Modules of the chassis', info('slot')], 'For a communication module of a chassis: asks each slot for its identity. Open a module to work with it, for example the controller.', [
          h('div', { class: 'form' }, [text(form, 'slots', 'Slots to ask, from 0', { hint: 'The size of the chassis. Example: 17', class: 'short' }), button({ id: 'chassis', variant: 'outlined', disabled: chassis.busy, onClick: () => chassis.go('chassis', args(spec, { slots: number(form.slots, 17) })) }, 'Run')]),
          chassis.busy ? loading('Asking each slot.') : chassis.error ? failure(chassis.error, null, 'chassis') : chassis.result ? (chassis.result.modules.length ? table(['Slot', 'Product', 'Type', 'Revision', 'Serial number', ''], chassis.result.modules.map((m) => [m.slot, m.productName, m.deviceType, m.revision, m.serialNumber, button({ class: 'open-module', variant: 'outlined', onClick: () => open(spec, m.slot) }, 'Open')]), 'Modules')
            : outcomeLine('quiet', 'No slot answered. A device without a backplane has no slots.')) : null])]),
      h('div', { class: 'stack' }, [
        pane('Identity', null, i ? facts([['Product', i.productName || 'No name'], ['Address', addressOf(spec)], ['Vendor', i.vendorId], ['Device type', i.deviceType], ['Product code', i.productCode], ['Revision', i.revision], ['Serial number', i.serialNumber], ['Status word', `0x${Number(i.status).toString(16).toUpperCase().padStart(4, '0')}`]]) : loading('Reading the device.')),
        pane('Its data', 'Which tab holds what.', h('ul', { class: 'plain where' }, parts.map(([k, label, sentence]) => h('li', { key: k }, [h('a', { href: place('device', k) }, label), k === 'tags' && count() ? h('span', { class: 'count num' }, count()) : null, h('span', { class: 'muted' }, sentence)]))))])]);
    };
  },
};

export default {
  setup() {
    const spec = state.device;
    const d = about(spec);
    const now = useNow();
    const snapshot = useRun();
    const reset = useChange();
    const restart = reactive({ open: false, type: '0' });
    const menu = ref(false);
    async function take() {
      const r = await snapshot.go('snapshot', args(spec));
      (r.files || []).forEach((f) => put(f, `${clean(spec)} at ${new Date().toLocaleTimeString('en-GB')}`));
    }
    async function review() {
      restart.open = false;
      await reset.go('reset', args(spec, { type: Number(restart.type) }));
    }
    const again = () => { load(spec); d.again++; };
    const item = (id, label, act, sentence) => h('button', { type: 'button', class: 'menu-item', id, role: 'menuitem', onClick: () => { menu.value = false; act(); } }, [h('span', label), sentence ? h('span', { class: 'muted' }, sentence) : null]);
    const more = () => h(C.VMenu, { modelValue: menu.value, 'onUpdate:modelValue': (v) => { menu.value = v; }, attach: true, location: 'bottom end', offset: 4 }, {
      activator: ({ props }) => h(C.VBtn, { ...props, id: 'more', variant: 'outlined', appendIcon: undefined }, () => ['More', icon('down', 16)]),
      default: () => h('div', { class: 'menu', role: 'menu' }, [item('take-snapshot', 'Take a snapshot', take, 'Reads the identity and the tag values into a file'), item('to-changes', 'Changes sent to this device', () => { state.only = spec; go('changes'); }), item('to-compare', 'Compare with a snapshot', () => go('compare', 'snapshots'), 'What changed since the file'),
        item('to-watch', 'Watch its values', () => go('watch')), canName(spec) && !state.info.siteLocked ? item('to-site', 'Add to the site…', () => nameDevice(spec), 'Keeps its name in the site profile') : null, item('save-as', 'Save as a site…', () => saveAsSite(), 'A new profile from this session'), state.info && state.info.readOnly ? null : item('restart', 'Restart the device…', () => { restart.open = true; }, 'Stops the process that it controls'), item('close-device', 'Close this device', () => { close(spec); go('site', 'devices'); }, 'Nothing is sent to it')]),
    });
    const results = () => [snapshot.busy ? outcomeLine('busy', 'Reading the device for the snapshot.') : snapshot.error ? failure(snapshot.error, take, 'snapshot') : snapshot.result ? h('div', { class: 'state-note', role: 'status' }, [outcomeLine(snapshot.result.tagError ? 'warning' : 'ok', snapshot.result.tagError ? 'Snapshot of the identity only: this device gives no tag list.' : `Snapshot of ${snapshot.result.tags} tags taken.`), downloads(snapshot, 'snapshot.json')]) : null,
      reset.error ? failure(reset.error, null, 'reset') : reset.done ? outcomeLine('ok', 'The device accepted the restart. It does not answer for some time.') : null];
    const restarting = () => h(C.VDialog, { modelValue: restart.open, 'onUpdate:modelValue': (v) => { restart.open = v; }, maxWidth: 520, 'aria-label': 'Restart the device' }, () => h(C.VCard, { class: 'dialog' }, () => [h('h1', 'Restart the device'), h('p', { class: 'lead' }, 'The device and the process that it controls stop for some time. Nothing can take this back.'), locked() || choice(restart, 'type', resets, { id: 'reset-type' }),
      h('div', { class: 'actions' }, [button({ onClick: () => { restart.open = false; } }, 'Cancel'), button({ id: 'reset', variant: 'outlined', disabled: !!locked(), onClick: review }, 'Review the change…')])]));
    onBeforeUnmount(() => { d.live = false; });
    watch(() => state.tab, () => { d.live = false; });
    // The switch is on each tab. A tab without values shows it off, with the reason.
    const live = () => {
      const can = follows[state.tab] && !!d.identity;
      const why = can ? 'Reads the values on the screen again and again' : 'Nothing to follow here: Live works in Tags and in Data files';
      return h('div', { class: 'live', title: why }, [h(C.VSwitch, { id: 'live', label: 'Live', 'aria-describedby': can ? undefined : 'live-why', disabled: !can, modelValue: can && d.live, 'onUpdate:modelValue': (v) => { d.live = v; }, color: 'primary', hideDetails: true }), can ? null : h('span', { id: 'live-why', class: 'hidden' }, why),
        h('select', { id: 'interval', 'aria-label': 'Interval of Live', disabled: !can, value: interval(), onChange: (e) => remember('live', e.target.value) }, intervals.map(([k, words]) => h('option', { key: k, value: k, selected: k === interval() }, words)))]);
    };
    return () => {
      const i = d.identity;
      const tab = state.tab;
      const line = i ? [i.productName && deviceName(spec) !== i.productName ? clean(i.productName, 60) : null, `Revision ${clean(i.revision)}`, `serial ${clean(i.serialNumber)}`].filter(Boolean).join(' · ') : null;
      const lead = [line, line ? ' · ' : null, h('span', { class: 'mono' }, device(addressOf(spec), 80)), d.loaded ? h('span', { class: ['read-at', d.error && 'old'] }, ` · read ${age(d.loaded, now.value)}`) : null];
      const tagCount = d.tags ? d.tags.length.toLocaleString('en') : null;
      return h('div', { class: ['view', (tab === 'tags') && 'full'] }, [
        head(device(deviceName(spec), 80), lead, [...chipsOf(spec).map(([k, w]) => chip(k, w)), live(),
          button({ id: 'refresh', variant: 'outlined', disabled: d.loading || d.live, onClick: again }, 'Read again'), more()]),
        ...results(),
        !i && d.error ? failure(d.error, () => load(spec), 'identify') : null,
        places('device', tab, [['overview', 'Overview'], ['tags', 'Tags', tagCount], ['files', 'Data files'], ['objects', 'Objects'], ['io', 'I/O'], ['checks', 'Checks']], spec),
        !i && !d.error ? pane(null, null, loading('Reading the device.')) : !i ? pane(null, null, blank('This device is not read', 'The page needs its identity first. Check the address, then press "Try again" above.')) : h(tabs[tab] || Overview, { key: tab }),
        tab === 'overview' || !tabs[tab] ? h(Command, { words: ['identify', spec] }) : null, restarting()]);
    };
  },
};
