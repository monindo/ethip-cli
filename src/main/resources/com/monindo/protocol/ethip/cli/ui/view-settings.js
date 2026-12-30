// The settings of the session, the site profiles, what an AI agent and a terminal need, and what the tool is.
import { memory } from '/api.js';
import { C, Command, button, chip, clean, device, failure, head, info, outcomeLine, pane, places, text } from '/parts.js';
import { unsavedLine } from '/sites.js';
import { siteName, state, useSettings } from '/state.js';
import AboutView from '/view-about.js';
import AgentsView from '/settings-agents.js';
import ProfilesView from '/settings-profiles.js';
import { Completion, Reference } from '/settings-reference.js';
const { h, reactive, ref, watch } = window.Vue;

// Where a value comes from: the command line of the start, this session, or the profile of the site.
const origin = (k) => {
  const v = state.info.settings[k];
  return v ? (v === state.info.start[k] ? 'From the start of the program' : 'From this session') : state.info.profile && state.info.profile[k] ? 'From the profile of the site' : 'Not set';
};
const now = (k) => state.info.settings[k] || (state.info.profile && state.info.profile[k]) || '';

const Memory = {
  setup() {
    const done = ref(null);
    async function forgetAll() {
      const r = await memory({ forget: true });
      done.value = r.error || null;
      if (r.memory) {
        state.info.memory = r.memory;
      }
    }
    return () => {
      const m = state.info.memory;
      return pane('What the page remembers', 'The theme, the help panel, the interval of Live, and the last sites and devices. No key, no password and no value of a device. The file stays on this computer.', [
        h('p', { class: 'mono wrap', id: 'memory-file' }, device(m.file, 1000)), m.problem ? outcomeLine('warning', `The file is not used: ${clean(m.problem, 200)}.`) : null,
        m.recent.length ? h('p', ['It names: ', m.recent.map((r, i) => [i ? ', ' : '', device(r.site || r.device, 80)])]) : h('p', { class: 'muted' }, 'It names no site and no device now.'),
        h('div', button({ id: 'forget-last', variant: 'outlined', disabled: !m.recent.length, onClick: forgetAll }, 'Forget the last sites and devices')), done.value ? failure({ error: done.value, code: 1 }) : null]);
    };
  },
};

const Session = {
  setup() {
    const read = () => ({ broadcast: now('broadcast'), originator: now('originator'), timeout: now('timeout'), anomalyReports: state.info.settings.anomalyReports });
    const form = reactive(read());
    const result = ref(null);
    watch(() => state.info.revision, () => { Object.assign(form, read()); });
    // A value that the profile has too is not a value of the session.
    async function save(e) {
      e.preventDefault();
      const own = (k) => { const v = form[k].trim(); return v && v !== (state.info.profile && state.info.profile[k]) ? v : null; };
      result.value = await useSettings({ broadcast: own('broadcast'), originator: own('originator'), timeout: own('timeout'), anomalyReports: !!form.anomalyReports });
    }
    const back = async () => { result.value = await useSettings({ broadcast: null, originator: null, timeout: null }); };
    const field = (name, label, hint, term) => h('div', [text(form, name, label, { id: `set-${name}`, hint, term, maxlength: 256 }), h('div', { class: 'origin', 'data-origin': name }, origin(name))]);
    const words = () => ['doctor', ...(siteName() ? [`--site=${siteName()}`] : []), ...['broadcast', 'originator', 'timeout'].filter((k) => state.info.settings[k]).map((k) => `--${k}=${state.info.settings[k]}`), ...(form.anomalyReports ? ['--anomaly-reports'] : [])];
    return () => [h('div', { class: 'columns-2' }, [h('div', { class: 'stack' }, [
      unsavedLine(siteName() ? button({ id: 'profile-again', variant: 'outlined', onClick: back }, 'Use the profile again') : null),
      pane(siteName() ? ['This session, at the site ', device(siteName(), 64)] : 'This session, without a site', 'These settings apply until the program stops or the site changes. They change no file.', [h('form', { class: 'stack', onSubmit: save }, [
        field('broadcast', 'Broadcast address', 'For "Find devices". Example: 192.168.1.255', 'broadcast'),
        field('originator', 'Originator identity', 'For data files and I/O connections. Example: 1234:1', 'originator'),
        field('timeout', 'Timeout', 'The time to wait for an answer of a device. Example: 5s', 'timeout'),
        h('div', { class: 'with-info' }, [h(C.VCheckbox, { label: 'Report each protocol anomaly of a device in the log of the task', modelValue: !!form.anomalyReports, 'onUpdate:modelValue': (v) => { form.anomalyReports = v; }, hideDetails: true, density: 'compact', color: 'primary' }), info('anomaly')]),
        h('div', button({ id: 'save', type: 'submit', variant: 'flat', color: 'primary' }, 'Use these settings')),
        result.value && result.value.error ? failure({ error: result.value.error, code: 2 }, null, 'settings') : result.value ? outcomeLine('ok', 'The page uses these settings now.') : null])])]),
    h('div', { class: 'stack' }, [pane(['Changes of a device', info('lock')], null, state.info.readOnly ? [chip('lock', 'read-only'), h('p', `Every change is refused, because ${clean(state.info.readOnly)}. The page cannot remove this lock.`)]
      : [chip('quiet', 'changes ask first'), h('p', 'Each change shows the value now and the new value, then asks. To refuse every change, start the command with the read-only lock: ethip ui --read-only.')]), h(Memory)])]),
    h(Command, { words: words() })];
  },
};

const Terminal = { setup: () => () => [h(Completion), h(Reference)] };
const parts = { session: Session, profiles: ProfilesView, agents: AgentsView, terminal: Terminal, about: AboutView };
const commands = { profiles: ['site', 'list'], agents: ['skills', 'list'], terminal: ['describe', '--output=json'], about: ['version'] };

export default {
  setup() {
    return () => h('div', { class: 'view' }, [head('Settings', 'How the page works on this computer. Nothing here changes a device.'),
      places('settings', state.tab, [['session', 'This session'], ['profiles', 'Site profiles'], ['agents', 'AI agents'], ['terminal', 'Command line'], ['about', 'About']]),
      h(parts[state.tab] || Session, { key: state.tab }), commands[state.tab] ? h(Command, { words: commands[state.tab] }) : null]);
  },
};
