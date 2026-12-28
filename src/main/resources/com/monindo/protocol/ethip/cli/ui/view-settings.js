// The settings of the session, the site profiles, what an AI agent and a terminal need, and what the tool is.
import { run } from '/api.js';
import { C, Command, button, chip, clean, failure, head, info, loading, outcomeLine, pane, places, table } from '/parts.js';
import { state, useSettings } from '/state.js';
import { useRun } from '/work.js';
import AboutView from '/view-about.js';
import AgentsView from '/settings-agents.js';
import ProfilesView from '/settings-profiles.js';
import { Completion, Reference } from '/settings-reference.js';
const { h, reactive, ref, watch, onMounted } = window.Vue;

const Session = {
  setup() {
    const form = reactive({ ...(state.info ? state.info.settings : {}) });
    const sites = ref([]);
    const result = ref(null);
    const doctor = useRun();
    const list = async () => {
      const r = await run('sites', {});
      sites.value = ((r.result && r.result.sites) || []).map((s) => (typeof s === 'string' ? s : s.name));
    };
    onMounted(list);
    watch(() => state.info, (i) => { if (i) { Object.assign(form, i.settings); } });
    async function save(e) {
      e.preventDefault();
      result.value = await useSettings({ ...form });
    }
    const field = (name, label, hint, term) => h('div', { class: 'with-info field' }, [h(C.VTextField, { id: `set-${name}`, label, hint, persistentHint: true, modelValue: form[name] || '', 'onUpdate:modelValue': (v) => { form[name] = v; }, maxlength: 256 }), info(term)]);
    const words = () => ['doctor', ...[['site', 'site'], ['broadcast', 'broadcast'], ['originator', 'originator'], ['timeout', 'timeout']].filter(([k]) => form[k]).map(([k, o]) => `--${o}=${form[k]}`), ...(form.anomalyReports ? ['--anomaly-reports'] : [])];
    return () => [h('div', { class: 'columns-2' }, [pane('This session', 'These settings apply until the command stops. They change no file. To keep them, save a site profile.', [h('form', { class: 'stack', onSubmit: save }, [
      h('div', { class: 'with-info field' }, [h(C.VSelect, { label: 'Site profile', items: [{ title: 'The default profile, or none', value: null }, ...sites.value.map((s) => ({ title: clean(s), value: s }))], modelValue: form.site || null, 'onUpdate:modelValue': (v) => { form.site = v; }, hint: 'Gives the settings below and the names of the devices.', persistentHint: true }), info('siteProfile')]),
      field('broadcast', 'Broadcast address', 'For "Find devices". Example: 192.168.1.255', 'broadcast'),
      field('originator', 'Originator identity', 'For data files and I/O connections. Example: 1234:1', 'originator'),
      field('timeout', 'Timeout', 'The time to wait for an answer of a device. Example: 5s', 'timeout'),
      h('div', { class: 'with-info' }, [h(C.VCheckbox, { label: 'Report each protocol anomaly of a device in the log of the task', modelValue: !!form.anomalyReports, 'onUpdate:modelValue': (v) => { form.anomalyReports = v; }, hideDetails: true, density: 'compact', color: 'primary' }), info('anomaly')]),
      h('div', button({ id: 'save', type: 'submit', variant: 'flat', color: 'primary' }, 'Use these settings')),
      result.value && result.value.error ? failure({ error: result.value.error, code: 2 }, null, 'settings') : result.value ? outcomeLine('ok', 'The page uses these settings now.') : null])]),
    h('div', { class: 'stack' }, [pane(['Changes of a device', info('lock')], null, state.info && state.info.readOnly ? [chip('lock', 'read-only'), h('p', `Every change is refused, because ${clean(state.info.readOnly)}. The page cannot remove this lock.`)]
      : [chip('quiet', 'changes ask first'), h('p', 'Each change shows the value now and the new value, then asks. To refuse every change, start the command with the read-only lock: ethip ui --read-only.')]),
    pane('Check this computer', 'Tests the directories of the command, the site profile and the way to the network. Nothing is sent to a device.', [h('div', button({ id: 'doctor', variant: 'outlined', disabled: doctor.busy, onClick: () => doctor.go('doctor', {}) }, 'Run')),
      doctor.busy ? loading('Checking.') : doctor.error && !doctor.result ? failure(doctor.error, null, 'doctor') : doctor.result ? table(['Check', 'Result', 'Detail'], doctor.result.checks.map((c) => [c.check, c.ok ? chip('ok', 'good') : chip('warning', 'look'), c.detail]), 'Setup of this computer') : null], { class: 'flush-table' })])]),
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
