// The frame of the page: the bar, the rail, the activity, the search and the help panel. Each view is one file.
import brand from '/brand.js';
import { history, info as readInfo, link, listen, quit, run, stop } from '/api.js';
import { help, showHelp, terms } from '/help.js';
import { icons } from '/icons.js';
import { C, HelpPanel, Info, age, button, chip, clean, device, icon, mark, round, useNow } from '/parts.js';
import { adopt, chipsOf, choose, chosen, current, deviceAt, deviceName, go, open, place, refreshInfo, remember, siteName, state, visit } from '/state.js';
import { Chooser, SiteButton, SiteDialogs, changeTo, siteError } from '/sites.js';
import { Changes, alarm, asks, downloads, said, tasks } from '/work.js';
import ChangesView from '/view-changes.js';
import ChecksView from '/view-checks.js';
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
  site: { title: 'Site', section: 'Operate', icon: 'network', view: SiteView, tabs: { devices: 'Devices', report: 'Site report' } },
  device: { title: 'Device', section: 'Operate', icon: 'device', view: DeviceView, device: true, tabs: { overview: 'Overview', tags: 'Tags', files: 'Data files', objects: 'Objects', io: 'I/O', checks: 'Checks' } },
  watch: { title: 'Watch', section: 'Operate', icon: 'watch', view: WatchView },
  checks: { title: 'Checks', section: 'Engineer', icon: 'checks', view: ChecksView, tabs: { setup: 'Setup', plan: 'Checkout plan' } },
  compare: { title: 'Compare', section: 'Engineer', icon: 'compare', view: CompareView, tabs: { snapshots: 'Snapshots', lists: 'Tag lists' } },
  simulate: { title: 'Simulate', section: 'This computer', icon: 'simulate', view: SimulateView, tabs: { sim: 'Devices', serve: 'Serve a configuration' } },
  changes: { title: 'Changes', section: 'This computer', icon: 'changes', view: ChangesView },
  settings: { title: 'Settings', section: 'This computer', icon: 'settings', view: SettingsView, tabs: { session: 'This session', profiles: 'Site profiles', agents: 'AI agents', terminal: 'Command line', about: 'About' } },
};
const sections = ['Operate', 'Engineer', 'This computer'];
// What the person can use before the choice of a site: it needs no device.
const free = new Set(['settings/profiles', 'settings/agents', 'settings/terminal', 'settings/about']);

// The memory gives the theme and the help panel before the page shows, so that nothing jumps.
const first = link.key ? await readInfo() : null;
if (first && !first.error) {
  adopt(first);
  help.open = first.memory.help;
}
const palette = (c) => ({ background: c.background, surface: c.surface, 'surface-variant': c.raised, 'on-surface-variant': c.text, raised: c.raised, 'on-background': c.text, 'on-surface': c.text, muted: c.muted, line: c.line,
  primary: c.accent, 'on-primary': c['on-accent'], secondary: c.muted, ok: c.ok, warning: c.warning, 'on-warning': c.surface, error: c.error, 'on-error': c.surface });
const aliases = { collapse: 'up', complete: 'check', cancel: 'close', close: 'close', delete: 'close', clear: 'close', success: 'ok', info: 'info', warning: 'warning', error: 'error', prev: 'right', next: 'right', checkboxOn: 'boxOn', checkboxOff: 'boxOff', checkboxIndeterminate: 'minus', expand: 'down', menu: 'menu', dropdown: 'down' };
const svg = { component: (p) => h(p.tag || 'i', [h('svg', { class: 'v-icon__svg', viewBox: '0 0 24 24', role: 'img', 'aria-hidden': true }, [h('path', { d: p.icon })])]) };
const vuetify = window.Vuetify.createVuetify({
  theme: { cspNonce: document.querySelector('meta[name=style-nonce]').content, defaultTheme: (state.info && state.info.memory.theme) || (window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'),
    themes: { light: { dark: false, colors: palette(brand.themes.light), variables: { 'high-emphasis-opacity': 1, 'medium-emphasis-opacity': 0.78 } }, dark: { dark: true, colors: palette(brand.themes.dark), variables: { 'high-emphasis-opacity': 1, 'medium-emphasis-opacity': 0.8 } } } },
  icons: { defaultSet: 'svg', sets: { svg }, aliases: Object.fromEntries(Object.entries(aliases).map(([k, v]) => [k, `svg:${icons[v]}`])) },
  defaults: { global: { ripple: false }, VBtn: { variant: 'text', size: 'small' }, VTextField: { density: 'compact', variant: 'outlined', hideDetails: 'auto', color: 'primary' }, VSelect: { density: 'compact', variant: 'outlined', hideDetails: 'auto', color: 'primary' }, VSwitch: { density: 'compact' } },
});

const name = () => h('span', { class: 'name-of-tool' }, [h('span', { class: 'brand' }, brand.vendor), ` ${brand.tool}`]);
const shown = (k) => !views[k].device || state.device;

// ---- the tasks in the activity

// A short read shows its result in its view: the activity lists it only on request.
const quiet = new Set(['read', 'programs', 'describe', 'reference', 'sites', 'site-show', 'site-add', 'site-set', 'site-use', 'site-remove', 'skills', 'skill-show', 'completion', 'audit-log', 'version', 'identify', 'health', 'network', 'ping', 'chassis', 'tags', 'template', 'objects', 'attr-get', 'attr-list', 'assembly-get', 'pccc-read', 'doctor', 'serve-check', 'tags-check', 'diff', 'tags-diff']);
const every = ref(false);
/** The state of a task: a kind for the chip, and its word. */
function stateOf(j) {
  if (j.state !== 'ended') {
    return j.question ? ['busy', 'asks you'] : j.stopping ? ['busy', 'stops'] : j.state === 'queued' ? ['quiet', 'waits'] : ['busy', 'runs'];
  }
  if (j.plan && j.code === 0) {
    return j.answer === null && Date.now() - Date.parse(j.ended) < 300000 ? ['busy', 'asks you'] : ['quiet', 'not sent'];
  }
  return j.answer === false ? ['quiet', 'not sent'] : j.code === 0 && !j.stopped ? ['ok', 'ended'] : j.stopped ? ['quiet', 'stopped'] : j.code === 6 ? ['warning', 'in part'] : ['error', 'failed'];
}
// The task that sends a change comes after the one that only planned it: one row is sufficient.
const listed = () => link.jobs.filter((j) => !(j.plan && j.answer === true) && (every.value || j.state !== 'ended' || !quiet.has(j.operation) || stateOf(j)[1] === 'failed' || j.files.length)).slice().reverse();
const places = { discover: ['site', 'devices'], survey: ['site', 'report'], doctor: ['checks', 'setup'], checkout: ['checks', 'plan'], watch: ['watch'], snapshot: ['compare', 'snapshots'], diff: ['compare', 'snapshots'], 'diff-live': ['compare', 'snapshots'], restore: ['compare', 'snapshots'], 'tags-export': ['compare', 'lists'], 'tags-check': ['compare', 'lists'], 'tags-diff': ['compare', 'lists'], 'tags-diff-live': ['compare', 'lists'],
  'audit-log': ['changes'], undo: ['changes'], sim: ['simulate', 'sim'], serve: ['simulate', 'serve'], 'serve-check': ['simulate', 'serve'], describe: ['settings', 'terminal'], reference: ['settings', 'terminal'], completion: ['settings', 'terminal'], version: ['settings', 'about'],
  sites: ['settings', 'profiles'], 'site-show': ['settings', 'profiles'], 'site-add': ['settings', 'profiles'], 'site-set': ['settings', 'profiles'], 'site-use': ['settings', 'profiles'], 'site-remove': ['settings', 'profiles'], skills: ['settings', 'agents'], 'skill-show': ['settings', 'agents'], 'skills-install': ['settings', 'agents'], 'skills-update': ['settings', 'agents'], 'skills-remove': ['settings', 'agents'] };
const tabOf = { tags: 'tags', programs: 'tags', 'template': 'tags', read: 'tags', write: 'tags', objects: 'objects', 'attr-get': 'objects', 'attr-list': 'objects', 'attr-set': 'objects', 'assembly-get': 'objects', 'assembly-set': 'objects', service: 'objects', 'pccc-read': 'files', 'pccc-write': 'files', 'io-listen': 'io', 'io-run': 'io', probe: 'checks', 'probe-write': 'checks' };
// The place of the result. A device of another site has no place in this one.
function resultOf(j) {
  if (places[j.operation]) {
    return () => go(...places[j.operation]);
  }
  return j.device && j.site === siteName() ? () => open(j.device, null, tabOf[j.operation] || 'overview') : null;
}

// The tab of each view where the person was.
const last = {};
const addressLike = /^(\d{1,3}(\.\d{1,3}){3}|\[[0-9a-f:.]+\]|[a-z0-9-]+(\.[a-z0-9-]+)+|localhost)(:\d{1,5})?(\/\d+,\d+(,\d+,\d+)*)?$/i;

const Finder = {
  props: { act: { type: Object, required: true } },
  emits: ['close'],
  setup(p, { emit }) {
    const typed = ref('');
    const at = ref(0);
    const sites = ref([]);
    const words = 'A site, a device, a tag, a view or a word of the help';
    const found = computed(() => {
      const q = typed.value.trim().toLowerCase();
      const d = current();
      const all = [];
      const add = (kind, label, act, more = '') => { if (!q || `${label} ${more}`.toLowerCase().includes(q)) { all.push({ kind, label, go: act }); } };
      if (chosen()) {
        state.devices.forEach((x) => add('Device', deviceName(x.spec) === x.spec ? x.spec : `${deviceName(x.spec)}, ${x.spec}`, () => open(x.spec)));
      }
      Object.entries(views).filter(([k]) => shown(k)).forEach(([k, v]) => { if (v.tabs) { Object.entries(v.tabs).forEach(([t, label]) => add(v.title, label, () => go(k, t), v.title)); } else { add('View', v.title, () => go(k)); } });
      // Without a text, the rows of the views and devices are a start; the rest shows for a text only.
      if (q) {
        const site = sites.value.map((s) => ({ kind: 'Site', label: s.name, go: () => changeTo(s.name), text: `${s.name} ${s.description || ''}`.toLowerCase() })).filter((s) => s.text.includes(q));
        all.unshift(...site.slice(0, 4));
        ((d && d.tags) || []).slice(0, 100000).filter((t) => t.name.toLowerCase().includes(q)).slice(0, 5).forEach((t) => add('Tag', t.name, () => { state.wanted = t.name; go('device', 'tags'); }));
        Object.entries(places).filter(([k]) => !quiet.has(k) || k === 'doctor').forEach(([k, to]) => add('Task', tasks[k], () => go(...to)));
        if (state.device) {
          Object.entries(tabOf).filter(([k]) => !quiet.has(k)).forEach(([k, t]) => add('Task', tasks[k], () => go('device', t)));
        }
        add('Action', 'Add a device', () => { go('site', 'devices'); window.setTimeout(() => { const f = document.getElementById('address'); if (f) { f.focus(); } }, 200); }, 'open');
        add('Action', 'Activity', p.act.activity);
        add('Action', 'Help', () => showHelp(!help.open));
        add('Action', 'Change the theme', p.act.theme, 'dark light');
        Object.entries(terms).forEach(([k, t]) => add('Help', t.title, () => showHelp(true, k)));
      }
      const raw = typed.value.trim();
      const rows = all.slice(0, 12);
      if (chosen() && addressLike.test(raw) && !state.devices.some((x) => x.spec === raw)) {
        rows.splice(11);
        rows.push({ kind: 'Device', label: `Open ${raw}`, go: () => open(raw) });
      }
      return rows;
    });
    watch(typed, () => { at.value = 0; });
    // At once, so that no key is lost while the dialog opens.
    onMounted(async () => { const f = document.getElementById('find'); if (f) { f.focus(); } sites.value = await p.act.sites(); });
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
    return () => h(C.VCard, { class: 'finder' }, () => [h(C.VTextField, { id: 'find', autofocus: true, role: 'combobox', 'aria-controls': 'found', 'aria-expanded': true, 'aria-activedescendant': found.value.length ? `found-${at.value}` : undefined, placeholder: words, 'aria-label': `Search: ${words}`, modelValue: typed.value, 'onUpdate:modelValue': (v) => { typed.value = v || ''; }, onKeydown: key }),
      h('ul', { id: 'found', class: 'plain', role: 'listbox', 'aria-label': 'Results' }, found.value.map((x, i) => h('li', { key: i, id: `found-${i}`, role: 'option', 'aria-selected': i === at.value, class: i === at.value && 'on', onClick: () => take(x) }, [device(x.label), h('span', { class: 'muted' }, x.kind)]))), found.value.length ? null : h('p', { class: 'muted' }, 'Nothing has this text.')]);
  },
};

const App = {
  setup() {
    const theme = window.Vuetify.useTheme();
    const display = window.Vuetify.useDisplay();
    const now = useNow();
    const rail = ref(true);
    const activity = ref(false);
    const finding = ref(false);
    const ending = reactive({ open: false, tasks: [] });
    const narrow = computed(() => display.width.value < 960);
    const beside = computed(() => display.width.value >= 1280);
    watch(narrow, (n) => { rail.value = !n; }, { immediate: true });
    const allowed = () => chosen() || free.has(`${state.view}/${state.tab}`);
    const read = (x) => { try { return decodeURIComponent(x); } catch (e) { return ''; } };
    // The address says the place. An address with a device that the open site does not know sends nothing.
    function show() {
      const parts = window.location.hash.replace(/^#\/?/, '').split('/').map(read);
      const v = views[parts[0]] ? parts[0] : 'site';
      state.unknown = null;
      let view = v;
      let rest = parts.slice(1);
      if (v === 'device') {
        const spec = rest.shift() || state.device;
        if (!chosen()) {
          return;
        }
        if (spec && (state.device === spec || state.devices.some((x) => x.spec === spec))) {
          choose(spec);
        } else {
          state.unknown = spec || null;
          view = 'site';
          rest = [];
        }
      }
      const tabs = views[view].tabs ? Object.keys(views[view].tabs) : [];
      const tab = tabs.includes(rest[0]) ? rest[0] : view === v && tabs.includes(last[view]) ? last[view] : tabs[0] || null;
      Object.assign(state, { view, tab, item: rest[1] || null });
      last[view] = tab;
      help.term = null;
      if (narrow.value) {
        rail.value = false;
      }
      visit();
    }
    window.addEventListener('hashchange', show);
    show();
    watch(() => state.turn, show);
    watch(() => [state.view, state.tab, state.device, chosen()], ([v, , d]) => {
      const what = !link.key ? '' : !chosen() && !allowed() ? 'Choose a site' : v === 'device' && d ? clean(deviceName(d), 60) : views[v].title;
      document.title = `${what ? `${what} · ` : ''}${brand.tool} · ${brand.vendor}`;
    }, { immediate: true });
    // The notes of one task, read when the person opens them.
    const logs = reactive({});
    async function log(j, open) {
      if (open) {
        const past = await history(j.id);
        logs[j.id] = (past.events || []).filter((e) => e.type === 'note' || (e.type === 'end' && e.error)).map((e) => e.text || e.error).slice(-300);
      }
    }
    const active = computed(() => link.jobs.filter((j) => j.state !== 'ended'));
    // A read goes on without the page. A change, or a question, does not.
    window.addEventListener('beforeunload', (e) => { if (!link.stopped && (asks() || active.value.some((j) => j.question || (j.change && !j.plan)))) { e.preventDefault(); } });
    window.addEventListener('keydown', (e) => {
      const typing = /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName);
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        finding.value = !!state.info;
      } else if (e.key === '/' && !typing) {
        const f = document.getElementById('filter');
        if (f) {
          e.preventDefault();
          f.focus();
        }
      } else if (e.key === '?' && !typing && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        showHelp(!help.open);
      } else if (e.key === 'Escape' && activity.value) {
        activity.value = false;
      }
    });
    onMounted(async () => {
      if (link.key) {
        listen();
        if (!state.info) {
          await refreshInfo();
        } else if (state.info.memory.problem) {
          Object.assign(said, { open: true, text: `The memory of the page is not used: ${clean(state.info.memory.problem, 120)}.` });
        }
      }
    });
    function turn() {
      const next = theme.global.current.value.dark ? 'light' : 'dark';
      theme.global.name.value = next;
      remember('theme', next);
    }
    // Paper is light.
    let before = null;
    window.addEventListener('beforeprint', () => { before = theme.global.name.value; theme.global.name.value = 'light'; });
    window.addEventListener('afterprint', () => { if (before) { theme.global.name.value = before; before = null; } });
    async function end(all) {
      const r = await quit(all);
      if (r.tasks) {
        Object.assign(ending, { open: true, tasks: r.tasks });
      } else if (r.stopped) {
        ending.open = false;
        link.stopped = true;
      }
    }
    const askEnd = () => { Object.assign(ending, { open: true, tasks: active.value.filter((j) => !quiet.has(j.operation)) }); };
    const target = () => (!state.device ? h('span', { class: 'muted no-device' }, 'No device open')
      : h('a', { id: 'current', class: 'current', 'data-device': state.device, href: deviceAt(state.device, last.device || 'overview'), title: 'Go to the device' }, [h('strong', device(deviceName(state.device), 60)), deviceName(state.device) === state.device ? null : h('span', { class: 'muted mono wide' }, device(state.device, 60)), h('span', { class: 'chips-of' }, chipsOf(state.device).map(([k, w]) => chip(k, w)))]));
    const lock = () => (!state.info ? null : h('span', { id: 'lock', class: !state.info.readOnly && 'wide', 'data-lock': state.info.readOnly ? 'read-only' : 'asks' }, h(Info, { term: state.info.readOnly ? 'lock' : 'asks', more: state.info.readOnly ? `Every change is refused, because ${clean(state.info.readOnly, 300)}.` : null }, () => h('span', { class: ['lock-chip', state.info.readOnly && 'locked'] }, state.info.readOnly ? [icon('lock', 14), h('span', 'read-only')] : [icon('pencil', 14), h('span', 'changes ask first')]))));
    const bar = () => h(C.VAppBar, { height: 48, flat: true, class: 'bar', color: 'surface' }, () => h('div', { class: 'inside' }, [
      narrow.value && link.key ? round('menu', 'Navigation', { id: 'menu', 'aria-expanded': rail.value, onClick: () => { rail.value = !rail.value; } }) : null, name(), ...(state.info && link.key && !link.stopped ? [h('span', { class: 'sep' }), h(SiteButton), chosen() ? h('span', { class: 'sep' }) : null, chosen() ? target() : null, h('span', { class: 'grow' }), lock(),
        h(C.VBtn, { id: 'activity', onClick: () => { activity.value = !activity.value; }, 'aria-expanded': activity.value, title: 'The tasks of this page', 'aria-label': active.value.length ? `Activity, ${active.value.length} run` : 'Activity' }, () => [icon('pulse'), narrow.value ? null : h('span', { class: 'after-icon' }, 'Activity'), active.value.length ? h('span', { class: 'count num busy' }, active.value.length) : null]),
        h(C.VBtn, { id: 'search', 'aria-label': 'Search', title: 'Search', onClick: () => { finding.value = true; } }, () => [icon('search'), ...(narrow.value ? [] : [h('span', { class: 'after-icon' }, 'Search'), h('kbd', /Mac/.test(window.navigator.platform) ? '⌘K' : 'Ctrl+K')])]),
        round('help', 'Help', { id: 'help', 'aria-pressed': help.open, class: help.open && 'pressed', onClick: () => showHelp(!help.open) }),
        round(theme.global.current.value.dark ? 'light' : 'dark', 'Change the theme', { id: 'theme', onClick: turn }), round('power', 'Quit', { id: 'quit', onClick: askEnd })] : [])]));
    const item = (k, v) => h('a', { key: k, href: k === 'device' ? deviceAt(state.device, last.device || 'overview') : place(k), 'data-nav': k, class: ['item', state.view === k && allowed() && 'on'], 'aria-current': state.view === k && allowed() ? 'page' : undefined }, [icon(v.icon), h('span', { class: 'label' }, v.title),
      k === 'device' ? h('span', { class: 'sub' }, device(deviceName(state.device), 40)) : null]);
    const nav = () => h(C.VNavigationDrawer, { modelValue: rail.value, 'onUpdate:modelValue': (v) => { rail.value = v; }, permanent: !narrow.value, temporary: narrow.value, width: 208, class: 'rail', color: 'surface', tag: 'div' }, { default: () => h('nav', { 'aria-label': 'Views' }, sections.map((s) => {
      const items = Object.entries(views).filter(([k, v]) => v.section === s && shown(k));
      return items.length ? h('div', { key: s }, [h('div', { class: 'group' }, s), ...items.map(([k, v]) => item(k, v))]) : null;
    })),
    // The one place of the brand outside the bar: name, version and licence.
    append: () => h('div', { class: 'rail-foot', role: 'contentinfo' }, [h('div', `${brand.vendor} ${brand.tool} ${state.info ? state.info.version : ''}`), h('div', brand.licence)]) });

    const task = (j) => {
      const [kind, word] = stateOf(j);
      const result = resultOf(j);
      return h('li', { key: j.id, class: 'job', 'data-operation': j.operation, 'data-state': j.state, 'data-code': j.code === null ? undefined : j.code }, [
        h('div', { class: 'top' }, [h('strong', { class: 'grow' }, tasks[j.operation] || clean(j.operation)), chip(kind, word)]),
        h('div', { class: 'hint wrap' }, [j.device ? [device(j.device, 80), ' · '] : null, j.site && !j.service ? ['site ', device(j.site, 64), ' · '] : null, age(Date.parse(j.ended || j.created), now.value)]),
        j.lost ? h('div', { class: 'hint' }, `${j.lost} earlier events are not kept`) : null,
        h('div', { class: 'form' }, [j.state !== 'ended' ? button({ class: 'stop-task', variant: 'outlined', disabled: j.stopping, onClick: () => stop(j.id) }, 'Stop') : null, result ? button({ class: 'show-task', variant: 'outlined', onClick: () => { activity.value = false; result(); } }, 'Show') : null]),
        j.files.length ? downloads(j) : null,
        h('details', { class: 'command' }, [h('summary', 'Command line'), h('code', clean(j.command, 400))]),
        h('details', { class: 'command', onToggle: (e) => log(j, e.target.open) }, [h('summary', 'Log'), !logs[j.id] ? null : logs[j.id].length ? h('ul', { class: 'plain log', tabindex: 0 }, logs[j.id].map((t, i) => h('li', { key: i }, clean(t, 1000)))) : h('p', { class: 'hint' }, 'This task wrote no note.')])]);
    };
    const drawer = () => h(C.VNavigationDrawer, { modelValue: activity.value, 'onUpdate:modelValue': (v) => { activity.value = v; }, location: 'end', temporary: true, width: 420, color: 'surface', class: 'jobs', tag: 'aside', 'aria-label': 'Activity', 'data-activity': '' }, () => (!activity.value ? null : [h('div', { class: 'top' }, [h('h2', { class: 'grow' }, 'Activity'), active.value.length > 1 ? button({ id: 'stop-all', variant: 'outlined', onClick: () => active.value.forEach((j) => stop(j.id)) }, 'Stop all') : null, round('close', 'Close the activity', { onClick: () => { activity.value = false; } })]),
      h('p', { class: 'hint' }, 'The tasks of this page. A read goes on when you close the page.'),
      listed().length ? h('ul', { class: 'plain' }, listed().map(task)) : h('p', { class: 'muted' }, 'No task yet. A task that takes time, and each change, shows here.'),
      h(C.VCheckbox, { id: 'every', label: 'Show the short reads too', modelValue: every.value, 'onUpdate:modelValue': (v) => { every.value = v; }, density: 'compact', hideDetails: true, color: 'primary' }),
      h(C.VCheckbox, { id: 'verbose', label: 'Keep each request and its time in the log of new tasks', modelValue: link.verbose, 'onUpdate:modelValue': (v) => { link.verbose = v; }, density: 'compact', hideDetails: true, color: 'primary' })]));
    const where = () => (!allowed() ? 'sites' : state.tab ? `${state.view}/${state.tab}` : state.view);
    const placeName = () => { const v = views[state.view]; const tab = v.tabs && v.tabs[state.tab]; return !allowed() ? 'Choose a site' : tab ? `${v.title} · ${tab}` : v.title; };
    const helper = () => (state.info ? h(C.VNavigationDrawer, { modelValue: help.open, 'onUpdate:modelValue': (v) => { if (!v) { showHelp(false); } }, location: 'end', permanent: beside.value, temporary: !beside.value, width: 340, color: 'surface', class: 'help-drawer', tag: 'aside', 'aria-label': 'Help' }, () => h(HelpPanel, { where: where(), title: placeName(), lock: state.info.readOnly })) : null);
    const stamp = () => { const d = new Date(now.value); const two = (n) => String(n).padStart(2, '0'); return `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())} ${two(d.getHours())}:${two(d.getMinutes())}`; };
    const main = () => {
      if (link.stopped) {
        return h('div', { class: 'splash' }, h('p', { id: 'stopped', role: 'status' }, [h('code', `${brand.tool} ui`), ' is stopped. You can close this tab.']));
      }
      if (!link.key) {
        return h('div', { class: 'splash' }, [h('h1', 'This browser has no key for the session'), h('p', ['Open the address that ', h('code', `${brand.tool} ui`), ' printed in the terminal. It holds the key. A new start gives a new key.'])]);
      }
      const v = views[state.view];
      const top = [link.lost ? h('div', { class: 'state-note bad top-note', id: 'lost', role: 'alert' }, mark('error', 'No connection to the program. The values on this page are old. Look at its terminal: if it stopped, start it again and open the new address.')) : null];
      if (!state.info) {
        return h('div', top);
      }
      return h('div', { 'data-view': allowed() ? state.view : 'sites', 'data-tab': allowed() ? state.tab || '' : '' }, [...top, ...alarm(), siteError(),
        h('div', { class: 'print-head' }, [name(), h('span', [siteName() ? ['Site ', device(siteName(), 64)] : 'No site', state.device ? [' · ', device(deviceName(state.device), 60)] : null])]),
        allowed() ? h(v.view, { key: `${state.turn} ${state.view} ${v.device ? state.device : ''}` }) : h(Chooser, { key: 'sites' }),
        h('div', { class: 'print-foot muted' }, `${brand.vendor} ${brand.tool} ${state.info.version} · ${brand.licence} · ${stamp()}`)]);
    };
    const acts = { activity: () => { activity.value = true; }, theme: turn, sites: async () => { const r = await run('sites', {}); return ((r.result && r.result.sites) || []).filter((s) => !s.error && s.name !== siteName()); } };
    const quitting = () => h(C.VDialog, { modelValue: ending.open, 'onUpdate:modelValue': (v) => { ending.open = v; }, maxWidth: 460, 'aria-labelledby': 'quit-title' }, () => h(C.VCard, { class: 'dialog', role: 'alertdialog' }, () => [h('h1', { id: 'quit-title' }, `Stop ${brand.tool} ui?`),
      ending.tasks.length ? [h('p', 'These tasks stop too:'), h('ul', { class: 'plain' }, ending.tasks.map((j) => h('li', { key: j.id }, [h('strong', tasks[j.operation] || clean(j.operation)), j.device ? [' · ', device(j.device, 80)] : null])))] : h('p', { class: 'lead' }, 'No task runs. The page has no program behind it after this.'),
      h('div', { class: 'actions' }, [button({ autofocus: true, onClick: () => { ending.open = false; } }, 'Cancel'), button({ id: 'quit-now', variant: 'flat', color: 'primary', onClick: () => end(ending.tasks.length > 0) }, 'Quit')])]));
    return () => h(C.VApp, () => [bar(), state.info && link.key && !link.stopped ? [nav(), drawer(), helper()] : null, h(C.VMain, main), state.info && !link.stopped ? [h(Changes), h(SiteDialogs), quitting()] : null,
      h(C.VSnackbar, { modelValue: said.open, 'onUpdate:modelValue': (v) => { said.open = v; }, timeout: 4000, color: 'surface-variant', location: 'bottom' }, () => h('span', { role: 'status' }, said.text)),
      h(C.VDialog, { modelValue: finding.value, 'onUpdate:modelValue': (v) => { finding.value = v; }, maxWidth: 560, location: 'top', 'aria-label': 'Search' }, () => h(Finder, { act: acts, onClose: () => { finding.value = false; } }))]);
  },
};

createApp(App).use(vuetify).mount('#app');
