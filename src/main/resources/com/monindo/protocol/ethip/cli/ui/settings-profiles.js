import { C, blank, button, clean, device, failure, filled, flag, loading, mark, round, table, text } from '/parts.js';
import { refreshInfo, state } from '/state.js';
import { useRun } from '/work.js';
const { h, reactive, ref, onMounted } = window.Vue;

const fresh = () => ({ name: '', broadcast: '', originator: '', timeout: '', readOnly: false, devices: [] });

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
        Object.assign(form, { name: p.name, broadcast: p.broadcast || '', originator: p.originator || '', timeout: p.timeout || '', readOnly: p.readOnly, devices: Object.entries(p.devices).map(([alias, address]) => ({ alias, address })) });
        editing.value = true;
      }
    }
    async function act(operation, args) {
      const r = await done.go(operation, args);
      await list.go('sites', {});
      await refreshInfo();
      return r.code === 0;
    }
    async function save(e) {
      e.preventDefault();
      if (await act('site-add', filled({ name: form.name, broadcast: form.broadcast, originator: form.originator, timeout: form.timeout, readOnly: form.readOnly, devices: form.devices.filter((d) => d.alias.trim() && d.address.trim()).map((d) => `${d.alias.trim()}=${d.address.trim()}`) }))) {
        editing.value = false;
      }
    }
    const locked = () => known.value && known.value.readOnly && known.value.name === form.name;
    const editor = () => h('form', { class: 'panel pad stack gap', onSubmit: save }, [h('h2', known.value ? `Profile ${clean(known.value.name)}` : 'New profile'), text(form, 'name', 'Name of the profile', { id: 'site-name', maxlength: 64, hint: 'A short name of the site. Example: plant', class: 'field' }), text(form, 'broadcast', 'Broadcast address', { hint: 'For "Find devices". Example: 192.168.1.255', term: 'broadcast', class: 'field' }), text(form, 'originator', 'Originator identity', { hint: 'Your vendor id and a serial number. Example: 1234:1', term: 'originator', class: 'field' }), text(form, 'timeout', 'Timeout', { hint: 'Empty for the default. Example: 3s', term: 'timeout', class: 'short' }),
      flag(form, 'readOnly', 'Read-only: refuse every change for this site', { disabled: locked() }), locked() ? h('p', { class: 'muted small' }, 'This page never removes a read-only lock. Use "ethip site add" in a terminal.') : null,
      h('h3', 'Device names'), h('p', { class: 'hint' }, 'A name that you type in place of an address. Example: line1 for 192.0.2.10, or 192.0.2.10/1,0 for the controller in slot 0.'), ...form.devices.map((d, i) => h('div', { class: 'form', key: i }, [text(d, 'alias', 'Name', { class: 'short' }), text(d, 'address', 'Address or route', { class: 'field' }), round('close', `Remove ${clean(d.alias || 'this row')}`, { onClick: () => form.devices.splice(i, 1) })])), h('div', button({ variant: 'outlined', onClick: () => form.devices.push({ alias: '', address: '' }) }, 'Add a device')),
      known.value && known.value.writable.length && known.value.name === form.name ? h('p', mark('warning', `Saving removes the ${known.value.writable.length} tags that an AI agent may write from this profile. The file has no such list any more.`)) : null,
      h('div', { class: 'actions' }, [button({ onClick: () => { editing.value = false; } }, 'Cancel'), button({ id: 'site-save', type: 'submit', variant: 'flat', color: 'primary', disabled: !form.name.trim() }, names().some((s) => s.name === form.name.trim()) ? 'Replace the profile' : 'Save the profile')])]);
    return () => [h('section', { class: 'panel' }, [h('div', { class: 'pad form' }, [h('div', { class: 'grow' }, [h('h2', 'Site profiles'), h('p', { class: 'lead' }, 'A profile keeps the settings of one site and the names of its devices in a file of your user. Saving or removing one changes that file, never a device.')]), button({ id: 'site-new', variant: 'outlined', onClick: () => { known.value = null; Object.assign(form, fresh()); editing.value = true; } }, 'New profile')]),
      done.error ? failure(done.error) : null, one.error ? failure(one.error) : null, list.error ? failure(list.error) : !list.result ? loading('Reading the profiles.') : names().length ? table(['Name', '', ''], names().map((s) => [h('button', { type: 'button', class: 'link', onClick: () => open(s.name) }, device(s.name)), s.default ? mark('ok', 'default') : button({ variant: 'text', onClick: () => act('site-use', { name: s.name }) }, 'Make it the default'), h('span', { class: 'form' }, [button({ onClick: () => open(s.name) }, 'Change'), button({ onClick: () => { removing.value = s.name; } }, 'Remove…')])]), 'Site profiles') : blank('No profile yet', 'Without a profile, the page asks for the broadcast address and the originator identity at each start.')]),
    editing.value ? editor() : null, known.value && Object.keys(known.value.devices).length ? h('section', { class: 'panel pad gap' }, [h('h2', `Devices of ${clean(known.value.name)}`), h('p', { class: 'muted' }, state.info && state.info.site === known.value.name ? 'This profile is in use: the page can open its devices by name.' : 'Choose this profile in "This session" to open its devices by name.'), state.info && state.info.site === known.value.name ? button({ variant: 'outlined', href: '#site/devices' }, 'Show them in Site') : null]) : null,
    h(C.VDialog, { modelValue: removing.value !== null, 'onUpdate:modelValue': (v) => { if (!v) { removing.value = null; } }, maxWidth: 440, 'aria-label': 'Remove the profile' }, () => h(C.VCard, { class: 'pad', role: 'alertdialog' }, () => [h('h1', 'Remove the profile'), h('p', { class: 'gap' }, ['This deletes the file of ', h('strong', device(removing.value || '')), '. No device changes.']), h('div', { class: 'actions' }, [button({ autofocus: true, onClick: () => { removing.value = null; } }, 'Cancel'), button({ id: 'site-remove', variant: 'flat', color: 'primary', onClick: async () => { const name = removing.value; removing.value = null; if (await act('site-remove', { name })) { editing.value = false; known.value = null; } } }, 'Remove')])]))];
  },
};
