// The frame of the page: the bar, the rail, the activity, the search and the help panel. Each view is one file.
import brand from '/brand.js';
import { history, link, listen, stop } from '/api.js';
import { help, showHelp, terms } from '/help.js';
import { icons } from '/icons.js';
import { C, HelpPanel, button, chip, clean, device, icon, mark, round } from '/parts.js';
import { about, current, deviceName, go, healthOf, open, refreshInfo, restore, state } from '/state.js';
import { Changes, alarm, guard } from '/work.js';
import ChangesView from '/view-changes.js';
import CheckoutView from '/view-checkout.js';
import CompareView from '/view-compare.js';
import DeviceView from '/view-device.js';
import SettingsView from '/view-settings.js';
import SimulateView from '/view-simulate.js';
import SiteView from '/view-site.js';
import WatchView from '/view-watch.js';
const { h, ref, reactive, computed, watch, createApp, onMounted } = window.Vue;

// The rail: three sections. A view of the rail is for several devices, for files, or for this computer; what is for
// one device is a tab of the device.
const views = {
  site: { title: 'Site', section: 'Operate', icon: 'network', view: SiteView, tabs: { devices: 'Devices', survey: 'Survey' } },
  device: { title: 'Device', section: 'Operate', icon: 'device', view: DeviceView, device: true, tabs: { overview: 'Overview', tags: 'Tags', files: 'Data files', objects: 'Objects', io: 'I/O', checks: 'Checks' } },
  watch: { title: 'Watch', section: 'Operate', icon: 'watch', view: WatchView },
  checkout: { title: 'Checkout', section: 'Engineer', icon: 'plan', view: CheckoutView },
  compare: { title: 'Compare', section: 'Engineer', icon: 'compare', view: CompareView, tabs: { snapshots: 'Snapshots', lists: 'Tag lists' } },
  simulate: { title: 'Simulate', section: 'This computer', icon: 'simulate', view: SimulateView, tabs: { sim: 'Simulate', serve: 'Serve a configuration' } },
  changes: { title: 'Changes', section: 'This computer', icon: 'changes', view: ChangesView },
  settings: { title: 'Settings', section: 'This computer', icon: 'settings', view: SettingsView, tabs: { session: 'This session', profiles: 'Site profiles', agents: 'AI agents', terminal: 'Command line', about: 'About' } },
};
const sections = ['Operate', 'Engineer', 'This computer'];
const aliases = { collapse: 'up', complete: 'check', cancel: 'close', close: 'close', delete: 'close', clear: 'close', success: 'ok', info: 'info', warning: 'warning', error: 'error', prev: 'right', next: 'right', checkboxOn: 'boxOn', checkboxOff: 'boxOff', checkboxIndeterminate: 'minus', expand: 'down', menu: 'menu', dropdown: 'down' };
const svg = { component: (p) => h(p.tag || 'i', [h('svg', { class: 'v-icon__svg', viewBox: '0 0 24 24', role: 'img', 'aria-hidden': true }, [h('path', { d: p.icon })])]) };
const saved = window.sessionStorage.getItem('theme');
const vuetify = window.Vuetify.createVuetify({
  theme: { cspNonce: document.querySelector('meta[name=style-nonce]').content, defaultTheme: saved || (window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'),
    themes: { light: { dark: false, colors: brand.light, variables: { 'high-emphasis-opacity': 1, 'medium-emphasis-opacity': 0.78 } }, dark: { dark: true, colors: brand.dark, variables: { 'high-emphasis-opacity': 1, 'medium-emphasis-opacity': 0.8 } } } },
  icons: { defaultSet: 'svg', sets: { svg }, aliases: Object.fromEntries(Object.entries(aliases).map(([k, v]) => [k, `svg:${icons[v]}`])) },
  defaults: { global: { ripple: false }, VBtn: { variant: 'text', size: 'small' }, VTextField: { density: 'compact', variant: 'outlined', hideDetails: 'auto', color: 'primary' }, VSelect: { density: 'compact', variant: 'outlined', hideDetails: 'auto', color: 'primary' }, VSwitch: { density: 'compact' } },
});

const name = () => h('span', { class: 'name-of-tool' }, [h('span', { class: 'brand' }, brand.maker), ` ${brand.tool}`]);
const shown = (k) => !views[k].device || state.device;
const text = { queued: 'waits', running: 'runs' };
// What the page reads for itself is no news for the person.
// A short read shows its result in its view: the activity lists it only on request.
const quiet = new Set(['read', 'programs', 'describe', 'reference', 'sites', 'site-show', 'skills', 'skill-show', 'completion', 'audit-log', 'version', 'identify', 'health', 'network', 'ping', 'chassis', 'tags', 'template', 'objects', 'attr-get', 'attr-list', 'assembly-get', 'pccc-read', 'doctor', 'serve-check', 'tags-check']);
const every = ref(false);
const listed = () => link.jobs.filter((j) => every.value || j.state !== 'ended' || !quiet.has(j.operation)).slice().reverse();
// The name of a task, in the words of the views.
const tasks = { discover: 'Find devices', survey: 'Survey', ping: 'Response time', doctor: 'Check this computer', identify: 'Read the identity', health: 'Read the health', network: 'Read the network settings', chassis: 'Read the modules of the chassis', reset: 'Restart the device',
  tags: 'Read the tag list', programs: 'Read the programs', 'template': 'Read a structure', read: 'Read values', write: 'Write a value', watch: 'Follow values', objects: 'Read the object list', 'attr-get': 'Read an attribute', 'attr-list': 'Read the attributes', 'attr-set': 'Set an attribute',
  'assembly-get': 'Read an assembly', 'assembly-set': 'Set the data of an assembly', service: 'Send one service', 'pccc-read': 'Read data file addresses', 'pccc-write': 'Write a data file address', 'io-listen': 'I/O connection, inputs', 'io-run': 'I/O connection, outputs',
  snapshot: 'Take a snapshot', diff: 'Compare two snapshots', 'diff-live': 'Compare a snapshot with the device', 'tags-export': 'Export the tag list', 'tags-check': 'Check a tag list', 'tags-diff': 'Compare two tag lists', 'tags-diff-live': 'Compare a tag list with the device',
  'audit-log': 'Read the record of changes', undo: 'Undo a session', checkout: 'Checkout plan', probe: 'Device check', 'probe-write': 'Write check', sim: 'Simulated device', serve: 'Served configuration', 'serve-check': 'Check a configuration',
  sites: 'Read the site profiles', 'site-show': 'Read a site profile', 'site-add': 'Save a site profile', 'site-use': 'Set the default site profile', 'site-remove': 'Remove a site profile', skills: 'Read the skills', 'skill-show': 'Read a skill',
  'skills-install': 'Install skills', 'skills-update': 'Update skills', 'skills-remove': 'Remove skills', completion: 'Completion script', describe: 'Read the commands', reference: 'Read the reference', version: 'Read the versions' };
const taskName = (j) => `${tasks[j.operation] || clean(j.operation)}${j.plan ? ', shown first' : ''}`;
// The tab of each view where the person was.
const last = {};

const Finder = {
  emits: ['close'],
  setup(p, { emit }) {
    const typed = ref('');
    const at = ref(0);
    const found = computed(() => {
      const q = typed.value.trim().toLowerCase();
      const d = current();
      const all = [...Object.entries(views).filter(([k]) => shown(k)).flatMap(([k, v]) => (v.tabs ? Object.entries(v.tabs).map(([t, label]) => ({ kind: v.title, label, go: () => go(k, t) })) : [{ kind: 'View', label: v.title, go: () => go(k) }])),
        ...state.devices.map((x) => ({ kind: 'Device', label: `${deviceName(x.spec)} ${x.spec}`, go: () => open(x.spec, about(x.spec).slot) })),
        ...(q && d && d.tags ? d.tags.map((t) => ({ kind: 'Tag', label: t.name, go: () => { state.wanted = t.name; go('device', 'tags'); } })) : []),
        ...(q ? Object.entries(terms).map(([k, t]) => ({ kind: 'Help', label: t.title, go: () => showHelp(true, k) })) : [])];
      const out = [];
      for (const x of all) {
        if (!q || x.label.toLowerCase().includes(q)) {
          out.push(x);
        }
        if (out.length === 12) {
          break;
        }
      }
      return out;
    });
    watch(typed, () => { at.value = 0; });
    // At once, so that no key is lost while the dialog opens.
    onMounted(() => { const f = document.getElementById('find'); if (f) { f.focus(); } });
    const take = (x) => { if (x) { emit('close'); x.go(); } };
    function key(e) {
      const step = { ArrowDown: 1, ArrowUp: -1 }[e.key];
      if (step) {
        e.preventDefault();
        at.value = Math.max(0, Math.min(found.value.length - 1, at.value + step));
      } else if (e.key === 'Enter') {
        take(found.value[at.value]);
      }
    }
    return () => h(C.VCard, { class: 'finder' }, () => [h(C.VTextField, { id: 'find', autofocus: true, placeholder: 'A device, a tag, a view or a word of the help', 'aria-label': 'Search a device, a tag, a view or a word of the help', modelValue: typed.value, 'onUpdate:modelValue': (v) => { typed.value = v || ''; }, onKeydown: key }),
      h('ul', { class: 'plain', role: 'listbox', 'aria-label': 'Results' }, found.value.map((x, i) => h('li', { key: i, role: 'option', 'aria-selected': i === at.value, class: i === at.value && 'on', onClick: () => take(x) }, [device(x.label), h('span', { class: 'muted' }, x.kind)]))), found.value.length ? null : h('p', { class: 'muted' }, 'Nothing has this text.')]);
  },
};

const App = {
  setup() {
    const theme = window.Vuetify.useTheme();
    const display = window.Vuetify.useDisplay();
    const rail = ref(true);
    const jobsOpen = ref(false);
    const finding = ref(false);
    const narrow = computed(() => display.width.value < 900);
    const beside = computed(() => display.width.value >= 1280);
    watch(narrow, (n) => { rail.value = !n; }, { immediate: true });
    const show = () => {
      const [v, t] = window.location.hash.slice(1).split('/');
      const view = views[v] && shown(v) ? v : 'site';
      const tabs = views[view].tabs ? Object.keys(views[view].tabs) : [];
      state.view = view;
      state.tab = tabs.includes(t) && view === v ? t : tabs.includes(last[view]) ? last[view] : tabs[0] || null;
      last[view] = state.tab;
      help.term = null;
      if (narrow.value) {
        rail.value = false;
      }
    };
    if (link.key) {
      restore();
    }
    window.addEventListener('hashchange', show);
    show();
    watch(() => [state.view, state.tab], ([v, t]) => { document.title = `${t && views[v].tabs[t] !== views[v].title ? `${views[v].tabs[t]} · ` : ''}${views[v].title} · ${brand.tool} · ${brand.maker}`; }, { immediate: true });
    // The notes of one job, read when the person opens them.
    const logs = reactive({});
    async function log(j) {
      if (logs[j.id]) {
        delete logs[j.id];
        return;
      }
      const past = await history(j.id);
      logs[j.id] = (past.events || []).filter((e) => e.type === 'note' || (e.type === 'end' && e.error)).map((e) => e.text || e.error).slice(-300);
    }
    const active = computed(() => link.jobs.filter((j) => j.state !== 'ended'));
    window.addEventListener('beforeunload', (e) => { if (active.value.some((j) => j.change || j.lines)) { e.preventDefault(); } });
    window.addEventListener('keydown', (e) => {
      const typing = /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName);
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        finding.value = true;
      } else if (e.key === '/' && !typing) {
        const f = document.getElementById('filter');
        if (f) {
          e.preventDefault();
          f.focus();
        }
      } else if (e.key === '?' && !typing && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        showHelp(!help.open);
      } else if (e.key === 'Escape' && jobsOpen.value) {
        jobsOpen.value = false;
      }
    });
    guard();
    onMounted(async () => { if (link.key) { listen(); await refreshInfo(); } });
    function turn() {
      const next = theme.global.current.value.dark ? 'light' : 'dark';
      theme.global.name.value = next;
      window.sessionStorage.setItem('theme', next);
    }
    const target = () => {
      if (!state.device) {
        return h('span', { class: 'muted wide' }, 'No device open');
      }
      const d = current();
      return h('a', { class: 'current', href: '#device', title: 'Open the device' }, [h('strong', device(deviceName(state.device), 60)), deviceName(state.device) === state.device ? null : h('span', { class: 'muted mono wide' }, device(d.slot === null ? state.device : `${state.device} slot ${d.slot}`, 60)), chip(...healthOf(state.device))]);
    };
    const lock = () => (!state.info ? null : state.info.readOnly ? h('span', { id: 'lock', class: 'lock-chip locked', title: `Every change is refused, because ${clean(state.info.readOnly)}` }, [icon('lock', 14), h('span', 'read-only')])
      : h('span', { id: 'lock', class: 'lock-chip wide', title: 'Each change shows its values and asks before it is sent' }, [icon('pencil', 14), h('span', 'changes ask first')]));
    const bar = () => h(C.VAppBar, { height: 48, flat: true, class: 'bar', color: 'surface' }, () => h('div', { class: 'inside' }, [
      narrow.value ? round('menu', 'Navigation', { onClick: () => { rail.value = !rail.value; } }) : null, name(), h('span', { class: 'sep' }), target(), h('span', { class: 'grow' }), lock(),
      h(C.VBtn, { id: 'jobs', prependIcon: icons.pulse, onClick: () => { jobsOpen.value = !jobsOpen.value; }, 'aria-expanded': jobsOpen.value, title: 'The tasks of this page', 'aria-label': 'Activity' }, () => [h('span', { class: 'wide' }, 'Activity'), active.value.length ? h('span', { class: 'count num busy' }, active.value.length) : null]),
      narrow.value ? round('search', 'Search', { onClick: () => { finding.value = true; } }) : h(C.VBtn, { prependIcon: icons.search, onClick: () => { finding.value = true; } }, () => ['Search', h('kbd', /Mac/.test(window.navigator.platform) ? '⌘K' : 'Ctrl+K')]),
      round('help', 'Help', { id: 'help', 'aria-pressed': help.open, class: help.open && 'pressed', onClick: () => showHelp(!help.open) }),
      round(theme.global.current.value.dark ? 'light' : 'dark', 'Change the theme', { id: 'theme', class: 'wide', onClick: turn })]));
    const item = (k, v) => h('a', { key: k, href: `#${k}`, id: `nav-${k}`, class: ['item', state.view === k && 'on'], 'aria-current': state.view === k ? 'page' : undefined }, [icon(v.icon), h('span', { class: 'label' }, v.title),
      k === 'device' ? h('span', { class: 'sub' }, device(deviceName(state.device), 40)) : null]);
    const nav = () => h(C.VNavigationDrawer, { modelValue: rail.value, 'onUpdate:modelValue': (v) => { rail.value = v; }, permanent: !narrow.value, temporary: narrow.value, width: 208, class: 'rail', color: 'surface', tag: 'div' }, { default: () => h('nav', { 'aria-label': 'Views' }, sections.map((s) => {
      const items = Object.entries(views).filter(([k, v]) => v.section === s && shown(k));
      return items.length ? h('div', { key: s }, [h('div', { class: 'group' }, s), ...items.map(([k, v]) => item(k, v))]) : null;
    })),
    // The one place of the brand outside the bar: name, version and licence.
    append: () => h('div', { class: 'rail-foot', role: 'contentinfo' }, [h('div', `${brand.maker} ${brand.tool} ${state.info ? state.info.version : ''}`), h('div', brand.licence)]) });
    const job = (j) => h('li', { key: j.id, class: 'job' }, [h('div', { class: 'top' }, [h('strong', taskName(j)), j.state !== 'ended' ? chip('busy', j.question ? 'asks you' : j.stopping ? 'stops' : text[j.state]) : j.code === 0 ? (j.plan ? chip('quiet', 'nothing sent') : chip('ok', 'ended')) : chip(j.code === 6 ? 'warning' : 'error', j.code === 6 ? 'in part' : 'failed'), h('span', { class: 'grow' }),
      j.state !== 'ended' ? button({ variant: 'outlined', disabled: j.stopping, onClick: () => stop(j.id) }, 'Stop') : null]), h('code', clean(j.command, 160)), j.lost ? h('div', { class: 'muted' }, `${j.lost} earlier events are not kept`) : null, h('div', { class: 'form' }, [button({ class: 'log-of', onClick: () => log(j) }, logs[j.id] ? 'Hide the log' : 'Show the log')]),
      logs[j.id] ? (logs[j.id].length ? h('ul', { class: 'plain log', tabindex: 0 }, logs[j.id].map((t, i) => h('li', { key: i }, clean(t, 1000)))) : h('p', { class: 'muted small' }, 'This task wrote no note.')) : null]);
    const jobs = () => h(C.VNavigationDrawer, { modelValue: jobsOpen.value, 'onUpdate:modelValue': (v) => { jobsOpen.value = v; }, location: 'end', temporary: true, width: 400, color: 'surface', class: 'jobs', tag: 'aside', 'aria-label': 'Activity' }, () => [h('div', { class: 'top' }, [h('h2', 'Activity'), h('span', { class: 'grow' }), round('close', 'Close the activity', { onClick: () => { jobsOpen.value = false; } })]),
      h('p', { class: 'lead' }, 'The tasks that this page started. A task goes on when you close the page. Each one shows the same action for a terminal.'),
      h(C.VSwitch, { label: 'Keep each request and its time in the log of new tasks', modelValue: link.verbose, 'onUpdate:modelValue': (v) => { link.verbose = v; }, color: 'primary', hideDetails: true, id: 'verbose' }),
      listed().length ? h('ul', { class: 'plain' }, listed().map(job)) : h('p', { class: 'muted' }, 'No task yet. A task that takes time, and each change, shows here.'),
      h(C.VCheckbox, { id: 'every', label: 'Show the short reads too', modelValue: every.value, 'onUpdate:modelValue': (v) => { every.value = v; }, density: 'compact', hideDetails: true, color: 'primary' })]);
    const where = () => (state.tab ? `${state.view}/${state.tab}` : state.view);
    const placeName = () => { const v = views[state.view] || views.site; const tab = v.tabs && v.tabs[state.tab]; return tab ? `${v.title} · ${tab}` : v.title; };
    const helper = () => (link.key ? h(C.VNavigationDrawer, { modelValue: help.open, 'onUpdate:modelValue': (v) => { if (!v) { showHelp(false); } }, location: 'end', permanent: beside.value, temporary: !beside.value, width: 340, color: 'surface', class: 'help-drawer', tag: 'aside', 'aria-label': 'Help' }, () => h(HelpPanel, { where: where(), title: placeName() })) : null);
    const main = () => {
      if (!link.key) {
        return h('div', { class: 'splash' }, [h('p', { class: 'large' }, name()), h('p', 'This tab has no key. Open the address that "ethip ui" printed in this tab.')]);
      }
      const v = views[state.view];
      return [link.lost ? h('div', { class: 'state-note bad top-note', role: 'alert' }, mark('error', 'No answer from the ethip command. Start "ethip ui" again and open its new address.')) : null,
        ...alarm(), h('div', { class: 'print-head' }, [name(), state.device ? h('span', device(deviceName(state.device), 60)) : null]), h(v.view, { key: `${state.view} ${v.device ? `${state.device} ${about(state.device).slot}` : ''}` }),
        h('div', { class: 'print-foot muted' }, `${brand.maker} ${brand.tool} ${state.info ? state.info.version : ''}, ${new Date().toISOString().slice(0, 16).replace('T', ' ')} UTC`), h(Changes)];
    };
    return () => h(C.VApp, () => [bar(), link.key ? nav() : null, jobs(), helper(), h(C.VMain, main),
      h(C.VDialog, { modelValue: finding.value, 'onUpdate:modelValue': (v) => { finding.value = v; }, maxWidth: 560, location: 'top', 'aria-label': 'Search' }, () => h(Finder, { onClose: () => { finding.value = false; } }))]);
  },
};

createApp(App).use(vuetify).mount('#app');
