// What the views share: the place in the page, the settings of the run, the devices, and what is known of each device.
import { info as readInfo, run, settings as change } from '/api.js';
const { reactive, watch } = window.Vue;

export const state = reactive({
  info: null, view: 'site', tab: 'devices', device: null, devices: [], discovery: { state: 'none', error: null, count: 0 }, filter: 0, wanted: null,
});

/** Goes to a view, and to one of its tabs. */
export function go(view, tab) {
  window.location.hash = tab ? `${view}/${tab}` : view;
}

const known = reactive({});

const empty = () => ({ identity: null, health: null, healthError: null, tags: null, error: null, tagError: null, tagLoading: false, loading: false, loaded: null, slot: null, live: false, again: 0, values: {} });

/** What is known of a device. */
export function about(spec) {
  if (!known[spec]) {
    known[spec] = empty();
  }
  return known[spec];
}

export const current = () => (state.device ? about(state.device) : null);

/** The slot of a device, as the words of a command line. */
export const slotWords = (spec) => (about(spec).slot === null ? [] : [`--slot=${about(spec).slot}`]);

export const args = (spec, more = {}) => {
  const slot = about(spec).slot;
  return slot === null ? { device: spec, ...more } : { device: spec, slot, ...more };
};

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
  if (d.identity) {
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
export function choose(spec, slot = null) {
  const d = about(spec);
  if (d.slot !== slot) {
    known[spec] = empty();
    known[spec].slot = slot;
  }
  addDevice(spec);
  state.device = spec;
  if (!about(spec).loaded) {
    load(spec);
  }
}

/** Opens a device and shows its page. */
export function open(spec, slot = null, tab = 'overview') {
  choose(spec, slot);
  go('device', tab);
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

// The devices and the open one stay after the page loads again. The values do not: they would be old.
const kept = JSON.parse(window.sessionStorage.getItem('devices') || '{"list":[],"device":null}');
kept.list.forEach((x) => { about(x.spec).slot = x.slot; state.devices.push({ spec: x.spec, identity: x.identity }); });
watch(() => [state.device, state.devices.map((x) => [x.spec, x.identity, known[x.spec] && known[x.spec].slot])], () => {
  window.sessionStorage.setItem('devices', JSON.stringify({ device: state.device, list: state.devices.map((x) => ({ spec: x.spec, identity: x.identity, slot: known[x.spec] ? known[x.spec].slot : null })) }));
}, { deep: true });

/** Opens the device that was open before the page loaded again. */
export function restore() {
  if (kept.device && !state.device) {
    choose(kept.device, about(kept.device).slot);
  }
}

// The devices that the site profile names are in the list from the start. Nothing is sent to them.
let listed = null;
async function profile() {
  const site = state.info && state.info.site;
  if (site && site !== listed) {
    listed = site;
    const r = await run('site-show', { name: site });
    Object.keys((r.result && r.result.devices) || {}).forEach((alias) => addDevice(alias));
  }
}
watch(() => state.info, profile);

export async function refreshInfo() {
  const i = await readInfo();
  if (!i.error) {
    state.info = i;
  }
}

/** Changes settings of the session, for example the one that a view misses. The answer has `error` when it is refused. */
export async function useSettings(some) {
  const r = await change({ ...(state.info ? state.info.settings : {}), ...some });
  if (!r.error) {
    state.info = r;
    state.discovery.error = null;
  }
  return r;
}

export const deviceName = (spec) => {
  const d = about(spec);
  const found = state.devices.find((x) => x.spec === spec);
  const identity = d.identity || (found && found.identity);
  return identity && identity.productName ? identity.productName : spec;
};

/** A device for a list: its product name, then its address. */
export const deviceLabel = (spec) => (deviceName(spec) === spec ? spec : `${deviceName(spec)}, ${spec}`);

export const problems = (health) => (health ? health.findings.filter((f) => f.severity !== 'info') : []);

/** The health of a device as a state and a word, for a chip. */
export function healthOf(spec) {
  const d = about(spec);
  if (d.error) {
    return ['error', d.error.code === 3 ? 'no answer' : 'not read'];
  }
  if (d.loading && !d.health) {
    return ['busy', 'reading'];
  }
  if (!d.health) {
    return d.identity ? ['quiet', 'health not read'] : ['quiet', 'not read'];
  }
  const bad = problems(d.health).length;
  return bad ? ['warning', `${bad} problem${bad > 1 ? 's' : ''}`] : ['ok', 'healthy'];
}
