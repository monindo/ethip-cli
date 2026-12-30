// What the views share: the place in the page, the site and its settings, the devices, and what is known of each one.
import { info as readInfo, link, memory, news, run, settings as change } from '/api.js';
const { reactive, watch } = window.Vue;

export const state = reactive({
  info: null, view: 'site', tab: 'devices', item: null, device: null, devices: [], discovery: { state: 'none', error: null, count: 0 }, wanted: null,
  // The count of the changes of site, the last place of the site, and a line about an address that the site does not know.
  turn: 0, last: null, unknown: null, only: null,
});

const words = (all) => all.filter((x) => x !== null && x !== undefined && x !== '').map(encodeURIComponent).join('/');

/** The address of a view, a tab, and an item of it. A device is in it by its name or its address. */
export const place = (view, tab, item) => `#/${words([view, view === 'device' ? state.device : null, tab, item])}`;
export const deviceAt = (spec, tab = 'overview') => `#/${words(['device', spec, tab])}`;

/** Goes to a view, and to one of its tabs. */
export function go(view, tab, item) {
  window.location.hash = place(view, tab, item);
}

/** Notes the item that is open, without a new step of "Back". */
export function hold(item) {
  state.item = item;
  window.history.replaceState(null, '', place(state.view, state.tab, item));
}

const known = reactive({});

const empty = () => ({ identity: null, health: null, healthError: null, tags: null, error: null, tagError: null, tagLoading: false, loading: false, loaded: null, live: false, again: 0, values: {} });

/** What is known of a device. */
export function about(spec) {
  if (!known[spec]) {
    known[spec] = empty();
  }
  return known[spec];
}

export const current = () => (state.device ? about(state.device) : null);
export const args = (spec, more = {}) => ({ device: spec, ...more });

export function addDevice(spec, identity) {
  const d = state.devices.find((x) => x.spec === spec);
  if (!d) {
    state.devices.push({ spec, identity: identity || null });
  } else if (identity) {
    d.identity = identity;
  }
}

/** Reads the identity and the health of a device. */
export async function load(spec) {
  const d = about(spec);
  if (d.loading) {
    return;
  }
  d.loading = true;
  d.error = null;
  const [identity, health] = await Promise.all([run('identify', args(spec)), run('health', args(spec))]);
  d.loading = false;
  d.identity = identity.result || d.identity;
  d.health = health.result || null;
  d.healthError = health.result ? null : health.error;
  d.error = identity.code === 0 ? null : identity;
  d.loaded = identity.code === 0 ? Date.now() : d.loaded;
  // The site can change while the device answers.
  if (d.identity && known[spec] === d) {
    addDevice(spec, d.identity);
  }
}

export async function loadTags(spec) {
  const d = about(spec);
  d.tagLoading = true;
  d.tagError = null;
  const r = await run('tags', args(spec));
  d.tagLoading = false;
  if (r.result) {
    d.tags = r.result.tags;
  } else {
    d.tagError = r;
  }
}

/** Takes a device as the open one and reads it. */
export function choose(spec) {
  addDevice(spec);
  state.device = spec;
  const d = about(spec);
  if (!d.loaded && !d.error) {
    load(spec);
  }
}

/** A module in a chassis has the route to its slot after the address: port 1 is the backplane. */
export const routed = (spec, slot) => (slot === null ? spec : `${spec}${spec.includes('/') ? ',' : '/'}1,${slot}`);

/** Opens a device and shows its page. */
export function open(spec, slot = null, tab = 'overview') {
  const name = routed(spec, slot);
  addDevice(name);
  window.location.hash = deviceAt(name, tab);
}

/** Takes a device out of the list. Nothing is sent to it. */
export function close(spec) {
  const i = state.devices.findIndex((x) => x.spec === spec);
  if (i >= 0) {
    state.devices.splice(i, 1);
  }
  delete known[spec];
  if (state.device === spec) {
    state.device = null;
  }
}

/** Notes a reading, and keeps the recent ones for the trend. */
export function reading(spec, name, value, error, time) {
  const values = about(spec).values;
  const at = time ? Date.parse(time) : Date.now();
  const old = values[name];
  const changed = old && old.error === error && JSON.stringify(old.value) !== JSON.stringify(value);
  const trend = old ? old.trend : [];
  if (typeof value === 'number') {
    trend.push([at, value]);
    if (trend.length > 7200) {
      trend.shift();
    }
  }
  values[name] = { value, error, at, hits: (old ? old.hits : 0) + (changed ? 1 : 0), trend };
}

// ---- the site

/** The name of the open site, or an empty text. */
export const siteName = () => (state.info && state.info.site) || '';
/** Whether the person chose a site, or to work without one. Before that, nothing goes to a device. */
export const chosen = () => !!state.info && state.info.chosen;
/** What the other parts of the page forget when the site changes. */
export const forgets = [];

// The devices of this tab stay after the page loads again, for the same site only. Their values would be old.
const kept = JSON.parse(window.sessionStorage.getItem('devices') || '{"list":[]}');
let named = [];

function names() {
  const all = Object.keys((state.info.profile && state.info.profile.devices) || {});
  named.filter((x) => !all.includes(x)).forEach(close);
  all.forEach((x) => addDevice(x));
  named = all;
}

function lastPlace() {
  const all = state.info.memory.recent;
  const r = siteName() ? all.find((x) => x.site === siteName()) : null;
  state.last = r && r.device ? { device: r.device, place: r.place } : null;
}

/** Takes the state of the server: the settings, and another site when it changed here, in another tab or in a terminal. */
export function adopt(i) {
  const before = state.info;
  const other = !before || before.site !== i.site || before.chosen !== i.chosen;
  link.revision = i.revision;
  link.attention = i.attention.map((x) => x.id);
  state.info = i;
  if (other) {
    if (before) {
      state.devices.splice(0);
      Object.keys(known).forEach((k) => { delete known[k]; });
      named = [];
      forgets.forEach((f) => f());
    } else if (i.chosen && kept.site === siteName()) {
      kept.list.forEach((x) => addDevice(x.spec, x.identity));
    }
    Object.assign(state, { device: null, discovery: { state: 'none', error: null, count: 0 }, only: null });
    lastPlace();
  }
  names();
  if (other) {
    state.turn++;
  }
}

watch(() => [state.turn, state.devices.map((x) => [x.spec, x.identity])], () => {
  if (chosen()) {
    window.sessionStorage.setItem('devices', JSON.stringify({ site: siteName(), list: state.devices.map((x) => ({ spec: x.spec, identity: x.identity })) }));
  }
}, { deep: true });

export async function refreshInfo() {
  const i = await readInfo();
  if (!i.error) {
    adopt(i);
  }
}
news.changed = refreshInfo;

/** Changes settings of the session, for example the one that a view misses. The answer has `error` when it is refused. */
export async function useSettings(some) {
  const { broadcast, originator, timeout, anomalyReports } = { ...state.info.settings, ...some };
  const r = await change({ broadcast, originator, timeout, anomalyReports });
  if (!r.error) {
    adopt(r);
    state.discovery.error = null;
  }
  return r;
}

/** The settings of the session that the profile of the site has in another form, or not at all. */
export const unsaved = () => ['broadcast', 'originator', 'timeout'].filter((k) => { const v = state.info.settings[k]; return v && v !== (state.info.profile && state.info.profile[k]); });

// ---- the memory of the page

/** The intervals of Live. A shorter one would only fill the network of the device. */
export const intervals = [['500ms', '500 ms'], ['1s', '1 s'], ['2s', '2 s'], ['5s', '5 s'], ['10s', '10 s'], ['30s', '30 s'], ['1m', '1 min']];
export const interval = () => (state.info && state.info.memory.live) || '1s';
export async function remember(key, value) {
  state.info.memory[key] = value;
  await memory({ key, value });
}

let noting;
/** Notes where the person is, a moment after they came there. */
export function visit() {
  window.clearTimeout(noting);
  if (chosen()) {
    noting = window.setTimeout(async () => {
      const at = state.view === 'device' && state.device ? { device: state.device, place: `device/${state.tab}` } : state.last || { place: state.tab ? `${state.view}/${state.tab}` : state.view };
      const r = await memory(at);
      if (r.memory && state.info) {
        state.info.memory = r.memory;
      }
    }, 600);
  }
}

// ---- the words of a device

export const deviceName = (spec) => {
  const d = about(spec);
  const found = state.devices.find((x) => x.spec === spec);
  const identity = d.identity || (found && found.identity);
  // A name that a person gave says more than the name of the product.
  return named.includes(spec) ? spec : identity && identity.productName ? identity.productName : spec;
};

/** A device for a list: its name, then its address. */
export const deviceLabel = (spec) => (deviceName(spec) === spec ? spec : `${deviceName(spec)}, ${spec}`);

/** The address of a device that the site gives a name. */
export function addressOf(spec) {
  const [name, ...way] = spec.split('/');
  const at = state.info && state.info.profile && state.info.profile.devices[name];
  return at ? [at, ...way].join('/') : spec;
}
/** The name that the site gives to an address, or nothing. */
export const nameFor = (address) => named.find((x) => x !== address && addressOf(x) === address) || null;

export const problems = (health) => (health ? health.findings.filter((f) => f.severity !== 'info') : []);

/** The link to a device, as a state and a word, for a chip. */
function linkOf(spec) {
  const d = about(spec);
  if (d.error) {
    return d.error.code === 4 ? ['error', 'refused'] : d.error.code === 3 ? ['error', 'no answer'] : ['quiet', 'not read'];
  }
  if (d.loading && !d.loaded) {
    return ['busy', 'reading'];
  }
  return !d.loaded ? ['quiet', 'not read'] : Object.values(d.values).some((v) => v.error) ? ['warning', 'some values fail'] : ['ok', 'answers'];
}

/** The chips of a device: the link, then what the device says about itself when that needs a look. */
export function chipsOf(spec) {
  const bad = problems(about(spec).health).length;
  return bad ? [linkOf(spec), ['warning', `${bad} problem${bad > 1 ? 's' : ''}`]] : [linkOf(spec)];
}
