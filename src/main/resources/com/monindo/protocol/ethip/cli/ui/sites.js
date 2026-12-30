// The sites: the chooser at the start, the button and the menu of the bar, and what goes into a site profile.
import { run, site as askSite } from '/api.js';
import { C, age, blank, button, chip, clean, device, failure, fold, icon, info, loading, mark, outcomeLine, pane, text } from '/parts.js';
import { about, adopt, chosen, deviceName, go, open, siteName, state, unsaved } from '/state.js';
import { tasks, useRun } from '/work.js';
const { h, reactive, ref, computed, onMounted, nextTick } = window.Vue;

// ---- the change of the site

const moving = reactive({ open: false, name: '', then: null, tasks: [], stopping: false, busy: false, error: null });

/** Changes the site, or works without one when the name is empty. Tasks that work on a device stop only when the person says so. */
export async function changeTo(name, then = null, stop = false) {
  const first = !chosen();
  Object.assign(moving, { busy: true, error: null, name, then });
  const r = await askSite(name, stop);
  Object.assign(moving, { busy: false, tasks: r.tasks || [], stopping: !!r.stopping, open: !!r.tasks });
  if (r.error) {
    moving.error = r.error;
  } else if (!r.tasks) {
    if (!first) {
      go('site', 'devices');
    }
    adopt(r);
    await nextTick();
    if (then) {
      then();
    }
  }
  return !r.error && !r.tasks;
}

const nameOf = (name) => (name ? ['the site ', h('strong', device(name, 64))] : 'the work without a site');
const mover = () => h(C.VDialog, { modelValue: moving.open, 'onUpdate:modelValue': (v) => { moving.open = v; }, maxWidth: 520, 'aria-labelledby': 'moving-title' }, () => h(C.VCard, { class: 'dialog', role: 'alertdialog' }, () => [
  h('h1', { id: 'moving-title' }, 'Stop these tasks and change the site?'), h('p', { class: 'lead' }, ['They work on a device of the open site. The page changes to ', nameOf(moving.name), ' only after they end.']),
  h('ul', { class: 'plain' }, moving.tasks.map((j) => h('li', { key: j.id }, [h('strong', tasks[j.operation] || clean(j.operation)), j.device ? [' · ', device(j.device, 80)] : null]))),
  moving.stopping ? outcomeLine('busy', 'A task still does its last work, for example it writes a value back. Try again in a moment.') : null,
  h('div', { class: 'actions' }, [button({ id: 'stay', autofocus: true, onClick: () => { moving.open = false; } }, 'Stay here'), button({ id: 'stop-and-change', variant: 'outlined', disabled: moving.busy, onClick: () => changeTo(moving.name, moving.then, true) }, 'Stop them and change')])]));

// ---- a profile from the session

// A name for a terminal: no space, and nothing that a command line reads in another way.
const plain = (t) => t.toLowerCase().replace(/[^a-z0-9._-]+/g, '-').replace(/^[^a-z0-9]+|-+$/g, '').slice(0, 40);
const saving = reactive({ open: false, fresh: false, name: '', description: '', broadcast: '', originator: '', timeout: '', readOnly: false, devices: [], names: [], busy: false, error: null });
const isAlias = (spec) => !!(state.info.profile && state.info.profile.devices[spec.split('/')[0]]);

/** Asks for the name of a new site. `fresh` starts with an empty form, else with what this session has. */
export async function saveAsSite(fresh = false) {
  const p = state.info.profile || {};
  const of = (k) => (fresh ? '' : state.info.settings[k] || p[k] || '');
  const used = new Set();
  const devices = fresh ? [] : state.devices.map((x) => {
    const alias = isAlias(x.spec);
    const base = alias ? x.spec : plain(deviceName(x.spec)) || 'device';
    let name = base;
    for (let n = 2; used.has(name); n++) {
      name = `${base}-${n}`;
    }
    used.add(name);
    return { name, address: alias && p.devices[x.spec] ? p.devices[x.spec] : x.spec };
  });
  Object.assign(saving, { open: true, fresh, name: '', description: '', broadcast: of('broadcast'), originator: of('originator'), timeout: of('timeout'), readOnly: !fresh && state.info.siteLocked, devices, names: null, busy: false, error: null });
  // A site with the same name would be replaced: the button waits for the names.
  const r = await run('sites', {});
  saving.names = r.result ? r.result.sites.map((s) => s.name) : null;
  saving.error = r.result ? null : r;
}

async function save(e) {
  e.preventDefault();
  saving.busy = true;
  const some = Object.fromEntries(['description', 'broadcast', 'originator', 'timeout'].map((k) => [k, saving[k].trim()]).filter(([, v]) => v));
  const name = saving.name.trim();
  const devices = saving.devices.filter((d) => d.name.trim()).map((d) => `${d.name.trim()}=${d.address}`);
  const r = await run('site-add', { name, ...some, ...(saving.readOnly ? { readOnly: true } : {}), ...(devices.length ? { devices } : {}) });
  saving.busy = false;
  saving.error = r.code === 0 ? null : r;
  if (r.code === 0) {
    saving.open = false;
    await changeTo(name);
  }
}

const goodName = (t) => /^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$/.test(t);
const saver = () => {
  const name = saving.name.trim();
  const taken = !!saving.names && saving.names.some((n) => n.toLowerCase() === name.toLowerCase());
  return h(C.VDialog, { modelValue: saving.open, 'onUpdate:modelValue': (v) => { saving.open = v; }, maxWidth: 560, scrollable: true, 'aria-labelledby': 'saving-title' }, () => h(C.VCard, { class: 'dialog' }, () => h('form', { class: 'stack', onSubmit: save }, [
    h('h1', { id: 'saving-title' }, saving.fresh ? 'Add a site' : 'Save as a site'), h('p', { class: 'lead' }, saving.fresh ? 'A site profile keeps the settings and the device names of one site in a file of this computer. No device changes.' : 'Writes what this session has into a new site profile, a file of this computer. No device changes.'),
    text(saving, 'name', 'Name of the site', { id: 'saving-name', autofocus: true, maxlength: 64, hint: 'Letters, digits, points and dashes. Example: plant-north', term: 'siteProfile' }),
    taken ? outcomeLine('warning', 'A site has this name already. Give another name, or change that site in Settings.') : name && !goodName(name) ? outcomeLine('warning', 'Start with a letter or a digit, and use no space.') : null,
    text(saving, 'description', 'Description', { id: 'saving-description', maxlength: 200, hint: 'One line for you. Example: Bottling hall, line 1 to 4' }),
    text(saving, 'broadcast', 'Broadcast address', { id: 'saving-broadcast', hint: 'For "Find devices". Example: 192.168.1.255', term: 'broadcast', maxlength: 256 }),
    saving.devices.length ? h('div', { class: 'stack' }, [h('h3', ['Names of the devices', info('alias')]), h('p', { class: 'hint' }, 'You type the name in place of the address. Empty: the device is not saved.'), ...saving.devices.map((d, i) => h('div', { class: 'form', key: i }, [text(d, 'name', 'Name', { maxlength: 64, 'aria-label': `Name for ${clean(d.address, 80)}` }), h('span', { class: 'mono' }, device(d.address, 80))]))]) : null,
    fold([text(saving, 'originator', 'Originator identity', { hint: 'Your vendor id and a serial number. Example: 1234:1', term: 'originator', maxlength: 64 }), text(saving, 'timeout', 'Timeout', { hint: 'Empty for the default. Example: 3s', term: 'timeout', class: 'short', maxlength: 32 }),
      h(C.VCheckbox, { label: 'Read-only: refuse every change for this site', modelValue: saving.readOnly, disabled: !saving.fresh && state.info.siteLocked, 'onUpdate:modelValue': (v) => { saving.readOnly = v; }, density: 'compact', hideDetails: true, color: 'primary' })]),
    !saving.fresh && state.info.siteLocked ? h('p', { class: 'hint' }, 'The open site is read-only, so its copy is read-only too.') : null,
    saving.error ? failure(saving.error, null, 'site-add') : null,
    h('div', { class: 'actions' }, [button({ onClick: () => { saving.open = false; } }, 'Cancel'), button({ id: 'saving-save', type: 'submit', variant: 'flat', color: 'primary', disabled: saving.busy || !saving.names || taken || !goodName(name) }, 'Save the site')])])));
};

// ---- one device into the open site

const naming = reactive({ open: false, spec: '', name: '', busy: false, error: null });
/** Whether the open site can take the name of this device. */
export const canName = (spec) => !!siteName() && !isAlias(spec);
export function nameDevice(spec) {
  Object.assign(naming, { open: true, spec, name: plain(deviceName(spec)) || 'device', busy: false, error: null });
}
async function putName(e) {
  e.preventDefault();
  const name = naming.name.trim();
  naming.busy = true;
  const r = await run('site-set', { name: siteName(), devices: [`${name}=${naming.spec}`] });
  Object.assign(naming, { busy: false, error: r.code === 0 ? null : r });
  if (r.code === 0) {
    naming.open = false;
    const place = state.view === 'device' ? state.tab : null;
    if (place && state.device === naming.spec) {
      open(name, null, place);
    }
  }
}
const namer = () => {
  const name = naming.name.trim();
  const taken = !!(state.info && state.info.profile && state.info.profile.devices[name]);
  return h(C.VDialog, { modelValue: naming.open, 'onUpdate:modelValue': (v) => { naming.open = v; }, maxWidth: 480, 'aria-labelledby': 'naming-title' }, () => h(C.VCard, { class: 'dialog' }, () => h('form', { class: 'stack', onSubmit: putName }, [
    h('h1', { id: 'naming-title' }, 'Add to the site'), h('p', { class: 'lead' }, ['Writes a name for ', h('strong', { class: 'mono' }, device(naming.spec, 120)), ' into the profile of ', h('strong', device(siteName(), 64)), '. No device changes.']),
    text(naming, 'name', 'Name of the device', { id: 'naming-name', autofocus: true, maxlength: 64, hint: 'Example: line1', term: 'alias' }), taken ? outcomeLine('warning', 'A device of this site has this name already.') : null,
    naming.error ? failure(naming.error, null, 'site-add') : null, h('div', { class: 'actions' }, [button({ onClick: () => { naming.open = false; } }, 'Cancel'), button({ id: 'naming-save', type: 'submit', variant: 'flat', color: 'primary', disabled: naming.busy || taken || !name }, 'Add')])])));
};

/** The dialogs of the sites: one time, in the frame. */
export const SiteDialogs = { setup: () => () => (state.info ? [mover(), saver(), namer()] : null) };

// ---- settings that only the session has

const words = { broadcast: 'broadcast address', originator: 'originator identity', timeout: 'timeout' };
const keeping = reactive({ busy: false, error: null });
export async function keepInSite() {
  keeping.busy = true;
  const s = state.info.settings;
  const r = await run('site-set', { name: siteName(), ...Object.fromEntries(unsaved().map((k) => [k, s[k]])) });
  Object.assign(keeping, { busy: false, error: r.code === 0 ? null : r });
}

/** Says that the session differs from the profile, and offers to keep it. Nothing is saved without the button. */
export const unsavedLine = (more = null) => {
  const all = state.info ? unsaved() : [];
  if (!all.length) {
    return null;
  }
  const what = `The ${all.map((k) => words[k]).join(' and the ')} of this session ${all.length > 1 ? 'are' : 'is'} not in ${siteName() ? 'the profile of the site' : 'a site profile'}.`;
  return h('div', { class: 'state-note unsaved', role: 'status' }, [h('div', { class: 'form' }, [outcomeLine('quiet', what), !siteName() ? button({ class: 'save-as', variant: 'outlined', onClick: () => saveAsSite() }, 'Save as a site…') : state.info.siteLocked ? h('span', { class: 'hint' }, 'The profile is read-only: the page does not change it.')
    : button({ id: 'keep-in-site', variant: 'outlined', disabled: keeping.busy, onClick: keepInSite }, `Save to ${clean(siteName(), 40)}`), more]), keeping.error ? failure(keeping.error, null, 'site-add') : null]);
};

// ---- the list of the sites

const FEW = 8;
/** The sites, the last ones first, with a filter. */
function useSites() {
  const list = useRun();
  const filter = ref('');
  const recent = () => state.info.memory.recent;
  const sites = computed(() => {
    const at = (s) => { const i = recent().findIndex((r) => r.site === s.name); return i < 0 ? recent().length : i; };
    const q = filter.value.trim().toLowerCase();
    return ((list.result && list.result.sites) || []).filter((s) => !q || `${s.name} ${s.description || ''}`.toLowerCase().includes(q)).slice().sort((a, b) => at(a) - at(b));
  });
  const count = () => ((list.result && list.result.sites) || []).length;
  const when = (s) => { const r = recent().find((x) => x.site === s.name); return r ? `open ${age(Date.parse(r.time), Date.now())}` : null; };
  onMounted(() => list.go('sites', {}));
  const field = () => (count() > FEW ? h(C.VTextField, { class: 'site-filter', placeholder: 'Filter the sites', 'aria-label': 'Filter the sites', modelValue: filter.value, 'onUpdate:modelValue': (v) => { filter.value = v || ''; }, maxlength: 200, clearable: true }) : null);
  return { list, filter, sites, count, when, field };
}

/** The page before the choice of a site. It sends nothing to a device. */
export const Chooser = {
  setup() {
    const s = useSites();
    const set = useRun();
    const row = (x) => h('li', { key: x.name, class: 'site-row' }, [h('button', { type: 'button', class: 'site-open', disabled: !!x.error || moving.busy, 'data-site': x.name, onClick: () => changeTo(x.name) }, [
      h('span', { class: 'site-name' }, [device(x.name, 64), x.readOnly ? chip('lock', 'read-only') : null]), x.error ? h('span', mark('warning', clean(x.error, 200))) : x.description ? h('span', { class: 'muted' }, device(x.description, 200)) : null,
      h('span', { class: 'hint' }, [s.when(x), x.devices === null ? null : `${x.devices} device${x.devices === 1 ? '' : 's'}`].filter(Boolean).join(' · '))]),
    x.default ? button({ class: 'ask-each', onClick: () => use({ none: true }) }, 'Ask at each start') : button({ class: 'open-each', disabled: !!x.error, onClick: () => use({ name: x.name }) }, 'Open this site at each start')]);
    async function use(what) {
      await set.go('site-use', what);
      s.list.go('sites', {});
    }
    const alone = () => state.info.memory.recent.filter((r) => !r.site);
    return () => h('div', { class: 'view chooser' }, [h('header', { class: 'head' }, h('div', { class: 'titles' }, [h('h1', 'Choose a site'), h('p', { class: 'lead' }, 'The page sends nothing to a device before you choose.')])),
      moving.error ? failure({ error: moving.error, code: 2 }, null, 'settings') : null, set.error ? failure(set.error, null, 'site-add') : null,
      s.list.error ? failure(s.list.error, () => s.list.go('sites', {})) : !s.list.result ? pane(null, null, loading('Reading the sites.')) : s.count() ? pane('Your sites', null, [s.field(), h('ul', { class: 'plain site-list', 'data-list': '' }, s.sites.value.map(row)), s.sites.value.length ? null : h('p', { class: 'muted' }, 'No site has this text.')])
        : pane(null, null, blank('No site yet', 'A site keeps the network settings and the names of the devices of one place, so that you find them again at the next start.', button({ class: 'add-site', variant: 'flat', color: 'primary', onClick: () => saveAsSite(true) }, 'Add a site'))),
      h('div', { class: 'stack' }, [h('div', { class: 'form' }, [s.count() ? button({ class: 'add-site', variant: 'outlined', onClick: () => saveAsSite(true) }, 'Add a site') : null, button({ id: 'no-site', variant: 'outlined', disabled: moving.busy, onClick: () => changeTo('') }, 'Work without a site'), unsaved().length ? button({ class: 'save-as', variant: 'outlined', onClick: () => saveAsSite() }, 'Save as a site…') : null]),
        alone().length ? h('div', { class: 'form' }, [h('span', { class: 'hint' }, 'Open last without a site:'), ...alone().map((r) => button({ key: r.device, variant: 'text', onClick: () => changeTo('', () => open(r.device)) }, device(r.device, 60)))]) : null])]);
  },
};

const Menu = {
  emits: ['close'],
  setup(p, { emit }) {
    const s = useSites();
    const act = (f) => () => { emit('close'); f(); };
    const item = (id, label, f) => h('button', { type: 'button', class: 'menu-item', id, onClick: act(f) }, label);
    return () => h('div', { class: 'menu site-menu', role: 'dialog', 'aria-label': 'Sites' }, [s.field(),
      s.list.busy && !s.list.result ? h('p', { class: 'hint pad-x' }, 'Reading the sites.') : h('ul', { class: 'plain site-list' }, s.sites.value.map((x) => h('li', { key: x.name }, h('button', { type: 'button', class: ['menu-item', x.name === siteName() && 'on'], disabled: !!x.error, 'data-site': x.name, 'aria-current': x.name === siteName() ? 'true' : undefined, onClick: act(() => { if (x.name !== siteName()) { changeTo(x.name); } }) }, [h('span', { class: 'site-name' }, [device(x.name, 64), x.name === siteName() ? icon('check', 15) : null, x.readOnly ? icon('lock', 14) : null]), x.description ? h('span', { class: 'muted' }, device(x.description, 120)) : null])))),
      h('div', { class: 'menu-end' }, [item('menu-add', 'Add a site', () => saveAsSite(true)), item('menu-save', 'Save as a site…', () => saveAsSite()), siteName() || !chosen() ? item('menu-none', 'Work without a site', () => changeTo('')) : null, item('menu-manage', 'Manage the sites', () => go('settings', 'profiles'))])]);
  },
};

/** The site in the bar: always visible, because a wrong site is a wrong device. */
export const SiteButton = {
  setup() {
    const shown = ref(false);
    return () => h(C.VMenu, { modelValue: shown.value, 'onUpdate:modelValue': (v) => { shown.value = v; }, closeOnContentClick: false, location: 'bottom start', offset: 6 }, {
      activator: ({ props }) => h('button', { ...props, type: 'button', id: 'site', class: 'site-button', 'data-site': siteName(), title: 'Change the site', 'aria-haspopup': 'dialog', 'aria-expanded': shown.value }, [h('span', { class: ['site-word', !siteName() && 'muted'] }, siteName() ? device(siteName(), 64) : 'No site'), icon('down', 15)]),
      default: () => (shown.value ? h(Menu, { onClose: () => { shown.value = false; } }) : null),
    });
  },
};

/** The error of a change of the site, at the top of the page. */
export const siteError = () => (moving.error && chosen() ? h('div', { class: 'top-note' }, [failure({ error: moving.error, code: 2 }, null, 'settings'), button({ onClick: () => { moving.error = null; } }, 'Close')]) : null);

/** The place where the person was in this site the last time: the page goes there only when they ask. */
export const goOn = () => (state.last && !about(state.last.device).loaded ? h('div', { class: 'state-note', role: 'status' }, h('div', { class: 'form' }, [h('span', ['Last time you had ', h('strong', device(state.last.device, 80)), ' open.']), button({ id: 'go-on', variant: 'outlined', onClick: () => { const p = (state.last.place || '').split('/'); open(state.last.device, null, p[0] === 'device' ? p[1] : 'overview'); } }, 'Go on there')])) : null);
