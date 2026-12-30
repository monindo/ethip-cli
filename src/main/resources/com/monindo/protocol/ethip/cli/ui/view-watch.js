// Values of one or more devices, read at an interval, with their trend. The watch goes on while another view is open.
import { attach, link, run, stop } from '/api.js';
import { Command, age, blank, button, chip, clean, csv, device, failure, fold, head, heads, pane, pick, round, shown, text, trend, useNow } from '/parts.js';
import { deviceLabel, deviceName, forgets, go, siteName, state } from '/state.js';
import { save } from '/work.js';
const { h, reactive, ref, watch, onBeforeUnmount } = window.Vue;

// The list stays for the whole session of the tab, and the jobs go on while another view is open.
const MOST = 7200;
const stored = JSON.parse(window.sessionStorage.getItem('watch') || '{"list":[],"jobs":{}}');
const list = reactive([]);
const jobs = reactive({});
const readings = reactive({});
const errors = reactive({});
const form = reactive({ device: null, name: '', poll: '1s', duration: '', count: '' });
const keyOf = (x) => `${x.device}|${x.name}`;
const group = (x) => x.device;
const keep = () => window.sessionStorage.setItem('watch', JSON.stringify({ site: siteName(), list, jobs }));
watch([list, jobs], keep, { deep: true });
forgets.push(() => {
  list.splice(0);
  [jobs, readings, errors].forEach((x) => Object.keys(x).forEach((k) => { delete x[k]; }));
  form.device = null;
});

function take(g, v, time) {
  const key = `${g}|${v.name}`;
  const at = Date.parse(time);
  const old = readings[key];
  const points = old ? old.points : [];
  points.push([at, v.value, v.error]);
  if (points.length > MOST) {
    points.splice(0, points.length - MOST);
  }
  readings[key] = { value: v.value, error: v.error, at, hits: (old ? old.hits : 0) + 1, points };
}
const on = (g) => ({ started: (id) => { jobs[g] = id; }, data: (v, time) => take(g, v, time) });
function ended(g, r) {
  delete jobs[g];
  errors[g] = r.code === 0 ? null : r;
}

// After the page loads again: the jobs of before go on, with the readings that they kept.
const offReady = watch(() => link.ready, (ready) => {
  if (ready) {
    // The list is for the site that it was made for.
    if (state.info && state.info.chosen && stored.site === siteName()) {
      list.push(...stored.list);
    }
    for (const [g, id] of Object.entries(stored.jobs)) {
      if (link.jobs.some((j) => j.id === id)) {
        jobs[g] = id;
        attach(id, on(g)).then((r) => ended(g, r));
      }
    }
    Promise.resolve().then(() => offReady());
  }
}, { immediate: false });

const groups = () => [...new Set(list.map(group))];
const duration = /^\d{1,9}(ms|s|m|h)$/;
function begin(g) {
  const all = list.filter((x) => group(x) === g);
  errors[g] = null;
  run('watch', { device: g, names: all.map((x) => x.name), poll: form.poll, ...(duration.test(form.duration) ? { duration: form.duration } : {}), ...(/^\d+$/.test(form.count) && Number(form.count) ? { count: Number(form.count) } : {}) }, on(g)).then((r) => ended(g, r));
}
const halt = () => Object.values(jobs).forEach((id) => stop(id));

/** Adds a name to the watch list. Another view can call it. */
export function add(spec, name) {
  const x = { device: spec, name };
  if (!list.some((y) => keyOf(y) === keyOf(x))) {
    list.push(x);
  }
}

export default {
  setup() {
    const now = useNow();
    const selected = ref(null);
    form.device = state.device || form.device || (state.devices[0] && state.devices[0].spec) || null;
    onBeforeUnmount(keep);
    const active = () => Object.keys(jobs).length > 0;
    function put(e) {
      e.preventDefault();
      form.name.trim().split(/\s+/).filter(Boolean).forEach((n) => add(form.device || state.device, n));
      form.name = '';
    }
    function remove(x) {
      const i = list.findIndex((y) => keyOf(y) === keyOf(x));
      list.splice(i, 1);
      delete readings[keyOf(x)];
      if (selected.value === keyOf(x)) {
        selected.value = null;
      }
    }
    function file() {
      const rows = list.flatMap((x) => (readings[keyOf(x)] ? readings[keyOf(x)].points.map((p) => [p[0], x, p]) : [])).sort((a, b) => a[0] - b[0]);
      save([csv(['time', 'device', 'name', 'value', 'error']), ...rows.map(([at, x, p]) => csv([new Date(at).toISOString(), x.device, x.name, p[1], p[2]]))].join(''), 'watch.csv');
    }
    // The value holds between two changes, so the line goes on to now.
    const points = (r, live) => { const p = r.points.filter((q) => typeof q[1] === 'number' || typeof q[1] === 'boolean').map((q) => [q[0], Number(q[1])]); return live && p.length ? [...p, [now.value, p[p.length - 1][1]]] : p; };
    const row = (x) => {
      const key = keyOf(x);
      const r = readings[key];
      const live = !!jobs[group(x)];
      return h('tr', { key, class: ['pickable', selected.value === key && 'on'], onClick: () => { selected.value = key; } }, [
        h('td', h('button', { type: 'button', class: 'link', onClick: () => { selected.value = key; } }, device(x.name, 200))), h('td', { class: 'muted' }, device(deviceName(x.device), 40)),
        h('td', { class: 'num right' }, !r ? h('span', { class: 'muted' }, live ? '…' : 'not read') : r.error ? h('span', { class: 'mark error', title: clean(r.error) }, 'not read') : h('span', { key: r.hits, class: ['value num', r.hits > 1 && 'hit', !live && 'old'] }, [typeof r.value === 'boolean' ? h('span', { class: ['lamp', r.value && 'on'] }) : null, shown(r.value)])),
        h('td', { class: 'spark' }, r ? [trend(points(r, live), 160, 26)] : ''), h('td', { class: 'muted num nowrap' }, r ? `changed ${age(r.at, now.value)}` : ''), h('td', { class: 'row-actions' }, round('close', `Remove ${clean(x.name, 60)}`, { size: 'x-small', disabled: live, onClick: (e) => { e.stopPropagation(); remove(x); } }))]);
    };
    const chosen = () => {
      const x = list.find((y) => keyOf(y) === selected.value);
      if (!x) {
        return null;
      }
      const r = readings[selected.value];
      return h('aside', { class: 'pane detail', 'data-detail': '', 'aria-label': 'Selected value' }, [h('div', { class: 'detail-top' }, [h('h2', { class: 'wrap' }, device(x.name, 300)), round('close', 'Close', { size: 'x-small', onClick: () => { selected.value = null; } })]), h('div', { class: 'muted' }, device(deviceLabel(x.device), 120)),
        !r ? h('p', { class: 'muted' }, 'No reading yet. Press Run.') : r.error ? failure({ error: r.error, code: 4 }, null, 'read') : [h('div', { class: 'big num wrap' }, [typeof r.value === 'boolean' ? h('span', { class: ['lamp large', r.value && 'on'] }) : null, shown(r.value)]), trend(points(r, !!jobs[group(x)]), 420, 160),
          h('p', { class: 'hint num' }, `${r.points.length} readings kept, ${MOST} at most. A reading comes when the value changes.`)]]);
    };
    const shut = (e) => { if (e.key === 'Escape') { selected.value = null; } };
    return () => h('div', { class: 'view', onKeydown: shut }, [
      head('Watch', 'Follows values of one or more devices and keeps their trend, also while you use other views. Reads only.', [active() ? chip('ok', 'runs') : null, button({ variant: 'outlined', disabled: !Object.keys(readings).length, onClick: file, id: 'watch-csv' }, 'Save CSV'),
        active() ? button({ id: 'watch-stop', variant: 'flat', color: 'primary', onClick: halt }, 'Stop') : button({ id: 'watch-start', variant: 'flat', color: 'primary', disabled: !list.length || !duration.test(form.poll), onClick: () => groups().forEach(begin) }, 'Run')]),
      pane('Add a value', active() ? 'Stop the watch to change the list.' : 'Choose the device, then name what to follow. In the Tags tab of a device, the button Watch does the same for the selected tag.', [
        state.devices.length ? h('form', { class: 'form top', onSubmit: put }, [pick(form, 'device', 'Device', state.devices.map((d) => ({ title: clean(deviceLabel(d.spec)), value: d.spec })), { disabled: active() }), text(form, 'name', 'Tag, data file address or object path', { id: 'watch-name', disabled: active(), hint: 'Examples: Counter, N7:0, identity/1/7. Separate several with spaces.', term: 'tag' }), button({ id: 'watch-add', type: 'submit', variant: 'outlined', disabled: !form.name.trim() || !form.device || active() }, 'Add')])
          : h('div', { class: 'form' }, [h('span', { class: 'muted' }, 'This needs a device, and none is in the list.'), button({ class: 'to-site', variant: 'outlined', onClick: () => go('site', 'devices') }, 'Go to Site')]),
        fold([h('div', { class: 'form top' }, [text(form, 'poll', 'Read every', { disabled: active(), hint: 'Example: 1s or 500ms', class: 'short' }), text(form, 'duration', 'Stop after', { disabled: active(), hint: 'Example: 30m. Empty: until you stop it, 12 hours at most', class: 'short' }), text(form, 'count', 'Or after this number of reads', { disabled: active(), hint: 'Empty for no limit', class: 'short' })])])]),
      ...groups().filter((g) => errors[g]).map((g) => h('section', { class: 'pane', key: g }, failure({ ...errors[g], error: `${g}: ${errors[g].error}` }, null, 'watch'))),
      h('div', { class: ['list-detail', selected.value && list.some((y) => keyOf(y) === selected.value) && 'open'] }, [pane(null, null, list.length ? h('div', { class: 'wide-table', tabindex: -1 }, h('table', { class: 'list watch', 'data-list': '', 'aria-label': 'Watched values' }, [h('thead', h('tr', heads(['Name', 'Device', 'Value', 'Trend', 'Last change', '']))), h('tbody', list.map(row))]))
        : blank('Nothing to watch yet', 'Add a tag, a data file address or an object path of one or more devices.'), { class: 'flush' }), chosen()]),
      h(Command, { words: ['watch', `--poll=${form.poll}`, ...(duration.test(form.duration) ? [`--duration=${form.duration}`] : []), ...(/^\d+$/.test(form.count) ? [`--count=${form.count}`] : []), form.device || 'DEVICE', ...(list.filter((x) => x.device === form.device).map((x) => x.name).slice(0, 10).concat(list.length ? [] : ['NAME']))] })]);
  },
};
