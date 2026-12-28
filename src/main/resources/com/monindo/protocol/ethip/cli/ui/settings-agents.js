import { C, button, clean, device, failure, flag, loading, mark, pick, table } from '/parts.js';
import { state } from '/state.js';
import { save, useRun } from '/work.js';
const { h, reactive, onMounted } = window.Vue;

const verbs = { 'skills-install': 'Install', 'skills-update': 'Update', 'skills-remove': 'Remove' };

export default {
  setup() {
    const list = useRun();
    const shown = useRun();
    const dry = useRun();
    const done = useRun();
    const form = reactive({ chosen: [], agent: 'auto', scope: 'project', force: false, open: null, file: null, action: null, write: false, ask: true });
    onMounted(() => list.go('skills', {}));
    const files = (s) => s.files.map((f) => f.slice(s.name.length + 1));
    const show = (s, file) => { Object.assign(form, { open: s.name, file }); shown.go('skill-show', { name: s.name, file }); };
    const call = (agent) => ({ agent, scope: form.scope, force: form.force, ...(form.chosen.length ? { skills: [...form.chosen] } : {}) });
    async function look(action) {
      form.action = action;
      done.result = null;
      await dry.go(action, { ...call(form.agent), dry: true });
    }
    // One run for each agent of the list that the person saw: the command asks nothing then.
    async function apply() {
      const agents = [...new Set(dry.result.targets.map((t) => t.agent))];
      for (const a of agents) {
        await done.go(form.action, call(a));
        if (done.error) {
          break;
        }
      }
      dry.result = null;
      list.go('skills', {});
    }
    const result = (r) => r.targets.map((t) => h('div', { key: t.directory }, [h('p', { class: 'wrap' }, [h('strong', clean(t.agent)), `, ${clean(t.scope)}: `, h('span', { class: 'num' }, device(t.directory, 400))]), table(['Result', 'File'], t.files.map((f) => [f.result, f.path]), 'Files')]));
    const skills = () => h('section', { class: 'panel pad stack' }, [h('h2', 'Skills for AI agents'), h('p', { class: 'lead' }, 'Instruction files that teach an AI agent to use the command safely. Installing them writes into the directory of the agent, never to a device.'), list.error ? failure(list.error) : !list.result ? loading('Reading the skills.') : [
      table(['', 'Skill', 'What it is for', ''], list.result.skills.map((s) => [h(C.VCheckbox, { 'aria-label': `Choose ${s.name}`, modelValue: form.chosen.includes(s.name), 'onUpdate:modelValue': (v) => { form.chosen = v ? [...form.chosen, s.name] : form.chosen.filter((x) => x !== s.name); }, hideDetails: true, density: 'compact' }), h('strong', { class: 'nowrap' }, s.name), s.description, button({ onClick: () => show(s, 'SKILL.md') }, 'Show')]), 'Skills'),
      form.open ? h('div', { class: 'stack' }, [h('div', { class: 'form' }, [h('h2', { class: 'grow' }, form.open), pick(form, 'file', 'File', files(list.result.skills.find((s) => s.name === form.open)), { style: { maxWidth: '280px' }, 'onUpdate:modelValue': (f) => show(list.result.skills.find((s) => s.name === form.open), f) }), button({ onClick: () => { form.open = null; } }, 'Close')]), shown.error ? failure(shown.error) : h('pre', { class: 'text', tabindex: 0 }, clean2(shown.result || ''))]) : null,
      h('div', { class: 'form wraps' }, [pick(form, 'agent', 'Agent', [{ title: 'The agents in use', value: 'auto' }, ...list.result.agents.map((a) => ({ title: `${a.agent}, ${a.directory}`, value: a.agent }))], { style: { maxWidth: '280px' } }), pick(form, 'scope', 'Where', [{ title: 'The project', value: 'project' }, { title: 'Your home directory', value: 'user' }], { style: { maxWidth: '220px' } }), flag(form, 'force', 'Also files that you changed')]),
      h('div', { class: 'form' }, [...Object.entries(verbs).map(([k, v]) => button({ id: k, variant: 'outlined', disabled: dry.busy || done.busy, onClick: () => look(k) }, `${v}…`)), h('span', { class: 'muted small' }, form.chosen.length ? `${form.chosen.length} chosen` : 'None chosen: all skills')]),
      dry.error ? (/no agent found/.test(dry.error.error || '') ? h('p', mark('info', 'No agent is in use here. Choose one in the list "Agent".')) : failure(dry.error)) : null, dry.result ? h('div', { class: 'stack inset' }, [h('h2', `${verbs[form.action]}: these files`), ...result(dry.result), h('div', { class: 'actions' }, [button({ onClick: () => { dry.result = null; } }, 'Cancel'), button({ id: 'skills-apply', variant: 'flat', color: 'primary', onClick: apply }, verbs[form.action])])]) : null,
      done.error ? failure(done.error) : done.result ? h('p', { role: 'status' }, mark(done.code === 6 ? 'warning' : 'ok', done.code === 6 ? 'Done, but some files that you changed were kept' : 'Done')) : null,
      list.result.installed.length ? h('div', [h('h2', 'Installed'), table(['Agent', 'Where', 'Directory', 'Version'], list.result.installed.map((i) => [i.agent, i.scope, i.directory, i.error || i.version]), 'Installed skills')]) : null]]);
    const words = () => [...(state.info && state.info.site ? ['--site', state.info.site] : []), 'mcp', ...(form.write ? ['--allow-write', ...(form.ask ? ['--validate-each-write'] : [])] : [])];
    const config = () => JSON.stringify({ mcpServers: { ethip: { command: 'ethip', args: words() } } }, null, 2);
    const connect = () => h('section', { class: 'panel pad stack gap' }, [h('h2', 'Connect an AI agent'), h('p', { class: 'lead' }, 'The agent starts the command itself and uses it as a set of tools; the page does not run it. Put this text into the configuration of the agent:'), h('pre', { class: 'text pick', tabindex: 0 }, config()),
      flag(form, 'write', 'Let the agent write the tags of the profile list'), form.write ? h('div', { class: 'inset stack' }, [flag(form, 'ask', 'A person confirms each write in the agent application'), h('p', { class: 'muted small' }, 'The agent can write only the tags of the list "mcp.writable" in the site profile. You edit that list in the file.'), state.info && state.info.site ? null : h('p', mark('warning', 'This needs a site profile. No profile is in use.'))]) : null,
      h('div', button({ variant: 'outlined', onClick: () => save(`${config()}\n`, 'mcp.json') }, 'Save JSON'))]);
    return () => [skills(), connect()];
  },
};
const clean2 = (t) => String(t).replace(/[\u0000-\u0008\u000b-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g, '\ufffd');
