// The site profiles of the person: one file of this computer for each site.
import { C, blank, button, chip, clean, device, failure, filled, flag, loading, mark, round, table, text } from '/parts.js';
import { chosen, refreshInfo, siteName } from '/state.js';
import { changeTo, saveAsSite } from '/sites.js';
import { useRun } from '/work.js';
const { h, reactive, ref, onMounted } = window.Vue;

const fresh = () => ({ name: '', description: '', broadcast: '', originator: '', timeout: '', readOnly: false, devices: [] });

export default {
  setup() {
    const list = useRun();
    const one = useRun();
    const done = useRun();
    const form = reactive(fresh());
    const editing = ref(false);
    const known = ref(null);
    const removing = ref(null);
    const names = () => (list.result ? list.result.sites : []);
    onMounted(() => list.go('sites', {}));
    async function open(name) {
      await one.go('site-show', { name });
      const p = one.result;
      if (p) {
        known.value = p;
        Object.assign(form, { name: p.name, description: p.description || '', broadcast: p.broadcast || '', originator: p.originator || '', timeout: p.timeout || '', readOnly: p.readOnly, devices: Object.entries(p.devices).map(([alias, address]) => ({ alias, address })) });
        editing.value = true;
      }
    }
    async function act(operation, args) {
      const r = await done.go(operation, args);
      await list.go('sites', {});
      await refreshInfo();
      return r.code === 0;
    }
    // Only what changed goes to the command: it keeps the rest of the file, with its comments.
    const rows = () => Object.fromEntries(form.devices.filter((d) => d.alias.trim() && d.address.trim()).map((d) => [d.alias.trim(), d.address.trim()]));
    function changes() {
      const p = known.value;
      const all = rows();
      const keys = ['description', 'broadcast', 'originator', 'timeout'];
      return filled({ ...Object.fromEntries(keys.filter((k) => form[k].trim() !== (p[k] || '')).map((k) => [k, form[k]])), unset: keys.filter((k) => p[k] && !form[k].trim()), readOnly: form.readOnly && !p.readOnly,
        devices: Object.entries(all).filter(([k, v]) => p.devices[k] !== v).map(([k, v]) => `${k}=${v}`), removeDevices: Object.keys(p.devices).filter((k) => !(k in all)) });
    }
    async function save(e) {
      e.preventDefault();
      if (await act('site-set', { name: form.name, ...changes() })) {
        editing.value = false;
      }
    }
    const editor = () => h('form', { class: 'panel pad stack gap', onSubmit: save }, [h('h2', ['Site ', device(known.value.name)]),
      known.value.readOnly ? h('p', mark('lock', 'This profile is read-only: the page does not change it, and never removes the lock. Use "ethip site set" in a terminal.')) : [
        text(form, 'description', 'Description', { id: 'site-description', maxlength: 200, hint: 'One line for you. Example: Bottling hall, line 1 to 4', class: 'field' }), text(form, 'broadcast', 'Broadcast address', { hint: 'For "Find devices". Example: 192.168.1.255', term: 'broadcast', class: 'field' }), text(form, 'originator', 'Originator identity', { hint: 'Your vendor id and a serial number. Example: 1234:1', term: 'originator', class: 'field' }), text(form, 'timeout', 'Timeout', { hint: 'Empty for the default. Example: 3s', term: 'timeout', class: 'short' }),
        flag(form, 'readOnly', 'Read-only: refuse every change for this site'), form.readOnly ? h('p', { class: 'hint' }, 'The page cannot remove this lock later. Only a terminal can.') : null],
      h('h3', 'Device names'), h('p', { class: 'hint' }, 'A name that you type in place of an address. Example: line1 for 192.0.2.10, or 192.0.2.10/1,0 for the controller in slot 0.'),
      ...form.devices.map((d, i) => h('div', { class: 'form', key: i }, known.value.readOnly ? [h('strong', device(d.alias)), h('span', { class: 'mono' }, device(d.address))] : [text(d, 'alias', 'Name', { class: 'short' }), text(d, 'address', 'Address or route', { class: 'field' }), round('close', `Remove ${clean(d.alias || 'this row')}`, { onClick: () => form.devices.splice(i, 1) })])),
      known.value.readOnly ? null : h('div', button({ variant: 'outlined', onClick: () => form.devices.push({ alias: '', address: '' }) }, 'Add a device')),
      h('div', { class: 'actions' }, [button({ onClick: () => { editing.value = false; } }, known.value.readOnly ? 'Close' : 'Cancel'), known.value.readOnly ? null : button({ id: 'site-save', type: 'submit', variant: 'flat', color: 'primary', disabled: !Object.keys(changes()).length }, 'Save the changes')])]);
    return () => [h('section', { class: 'panel' }, [h('div', { class: 'pad form' }, [h('div', { class: 'grow' }, [h('h2', 'Site profiles'), h('p', { class: 'lead' }, 'A profile keeps the settings of one site and the names of its devices in a file of your user. Saving or removing one changes that file, never a device.')]), button({ id: 'site-new', variant: 'outlined', onClick: () => saveAsSite(true) }, 'Add a site')]),
      done.error ? failure(done.error) : null, one.error ? failure(one.error) : null, list.error ? failure(list.error) : !list.result ? loading('Reading the profiles.') : names().length ? table(['Name', 'Description', 'At the start', ''], names().map((s) => [h('span', { class: 'site-name' }, [h('button', { type: 'button', class: 'link', disabled: !!s.error, onClick: () => open(s.name) }, device(s.name)), s.readOnly ? chip('lock', 'read-only') : null]), s.error ? mark('warning', clean(s.error, 200)) : s.description || '', s.default ? h('span', { class: 'form' }, [mark('ok', 'opens by itself'), button({ onClick: () => act('site-use', { none: true }) }, 'Ask at each start')]) : button({ variant: 'text', disabled: !!s.error, onClick: () => act('site-use', { name: s.name }) }, 'Open this site at each start'), h('span', { class: 'form' }, [chosen() && s.name === siteName() ? chip('ok', 'open') : button({ variant: 'outlined', disabled: !!s.error, onClick: () => changeTo(s.name) }, 'Open'), button({ disabled: !!s.error, onClick: () => open(s.name) }, s.readOnly ? 'Look' : 'Change'), s.readOnly ? null : button({ onClick: () => { removing.value = s.name; } }, 'Remove…')])]), 'Site profiles') : blank('No profile yet', 'Without a profile, the page asks for the broadcast address and the originator identity at each start.')]),
    editing.value ? editor() : null,
    h(C.VDialog, { modelValue: removing.value !== null, 'onUpdate:modelValue': (v) => { if (!v) { removing.value = null; } }, maxWidth: 440, 'aria-label': 'Remove the profile' }, () => h(C.VCard, { class: 'pad', role: 'alertdialog' }, () => [h('h1', 'Remove the profile'), h('p', { class: 'gap' }, ['This deletes the file ', h('strong', device(`${removing.value || ''}.yaml`)), ' of this computer, with the names of its devices. No device changes.']), h('div', { class: 'actions' }, [button({ autofocus: true, onClick: () => { removing.value = null; } }, 'Cancel'), button({ id: 'site-remove', variant: 'flat', color: 'primary', onClick: async () => { const name = removing.value; removing.value = null; if (await act('site-remove', { name })) { editing.value = false; known.value = null; } } }, 'Remove')])]))];
  },
};
