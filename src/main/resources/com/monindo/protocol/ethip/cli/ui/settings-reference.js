import { button, clean, failure, loading, pick, table, tabs, text } from '/parts.js';
import { save, useRun } from '/work.js';
const { h, reactive, computed, onMounted } = window.Vue;

export const Reference = {
  setup() {
    const got = useRun();
    const page = useRun();
    const form = reactive({ page: 'commands', filter: '', open: null });
    onMounted(() => got.go('describe', {}));
    const flat = (c, out = []) => { (c.commands || []).forEach((x) => { out.push(x); flat(x, out); }); return out; };
    const all = computed(() => (got.result ? flat(got.result) : []));
    const found = computed(() => { const q = form.filter.trim().toLowerCase(); return all.value.filter((c) => !q || `${c.path} ${c.description} ${(c.options || []).map((o) => o.names.join(' ')).join(' ')}`.toLowerCase().includes(q)); });
    async function markdown() {
      await page.go('reference', { page: form.page });
      if (page.result) {
        save(page.result, `${form.page}.md`);
      }
    }
    const row = (o) => [h('code', o.names ? `${o.names.join(', ')}${o.type === 'flag' ? '' : ` ${o.label}`}` : o.label), clean(o.description, 1000)];
    const command = (c) => h('li', { key: c.path }, [h('button', { type: 'button', class: 'command-name', 'aria-expanded': form.open === c.path, onClick: () => { form.open = form.open === c.path ? null : c.path; } }, [h('strong', c.path), h('span', { class: 'muted' }, clean(c.description, 160))]),
      form.open === c.path ? h('div', { class: 'inset stack' }, [h('code', c.usage), h('p', c.description), (c.parameters || []).length ? table(['Parameter', ''], c.parameters.map(row), 'Parameters') : null, (c.options || []).filter((o) => !o.global).length ? table(['Option', ''], c.options.filter((o) => !o.global).map(row), 'Options') : null]) : null]);
    const plain = (t) => clean(t, 400).replace(/`/g, '');
    return () => h('section', { class: 'panel pad stack' }, [h('div', { class: 'form' }, [tabs(form, 'page', [['commands', 'Commands'], ['limits', 'Limits']]), h('span', { class: 'grow' }), button({ id: 'markdown', variant: 'outlined', disabled: page.busy, onClick: markdown }, 'Save as Markdown')]), page.error ? failure(page.error) : null,
      got.error ? failure(got.error) : !got.result ? loading('Reading the reference.') : form.page === 'limits' ? table(['What', 'Default or limit', 'Range'], got.result.limits.map((l) => [plain(l.item), plain(l.default), plain(l.range)]), 'Limits')
        : [text(form, 'filter', 'Filter the commands', { id: 'reference-filter' }), h('ul', { class: 'plain reference' }, found.value.map(command)), found.value.length ? null : h('p', { class: 'muted' }, 'No command has this text.')]]);
  },
};

export const Completion = {
  setup() {
    const got = useRun();
    const form = reactive({ shell: 'bash' });
    const make = () => got.go('completion', { shell: form.shell });
    onMounted(make);
    return () => h('section', { class: 'panel pad stack' }, [h('h2', 'Completion of the shell'), h('p', { class: 'muted' }, 'This script completes the commands, the options, the profiles and the device names of ethip. It never reads the network.'), h('div', { class: 'form' }, [pick(form, 'shell', 'Shell', ['bash', 'zsh', 'fish', 'powershell'], { style: { maxWidth: '180px' }, 'onUpdate:modelValue': (v) => { form.shell = v; make(); } }), button({ id: 'completion-save', variant: 'flat', color: 'primary', disabled: !got.result, onClick: () => save(got.result, `ethip-completion.${{ bash: 'bash', zsh: 'zsh', fish: 'fish', powershell: 'ps1' }[form.shell]}`) }, 'Save the script')]),
      form.shell === 'bash' ? h('p', ['To load it in bash now: ', h('code', { class: 'pick' }, 'source <(ethip completion bash)')]) : null, got.error ? failure(got.error) : got.result ? h('pre', { class: 'text', tabindex: 0 }, got.result) : loading('Making the script.')]);
  },
};
