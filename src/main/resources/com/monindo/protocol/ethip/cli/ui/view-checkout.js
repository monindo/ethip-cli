// A checkout plan: steps that read and write tags of several devices, with one report.
import { Command, blank, button, chip, failure, head, info, outcomeLine, pane, table } from '/parts.js';
import { FileField, downloads, locked, notes, progress, running, start, track } from '/work.js';
const { h, reactive } = window.Vue;

export default {
  setup() {
    const form = reactive({ plan: null });
    const checkout = track('checkout');
    const run = () => start(checkout, { first: form.plan.id });
    const results = () => {
      const r = checkout.result;
      const steps = r && r.steps ? r.steps : [];
      if (running(checkout)) {
        return pane('Progress', null, [progress(checkout, 'Reading the values before'), checkout.steps.length ? table(['Step', 'Result'], checkout.steps.map((s) => [s.step, s.outcome === 'pass' ? chip('ok', 'pass') : chip('error', 'fail')]), 'Steps') : null]);
      }
      if (checkout.state !== 'end') {
        return pane(null, null, blank('No plan ran yet', 'The result of each step shows here, then the report.'));
      }
      return !r ? pane('Result', null, failure(checkout.end, null, 'checkout')) : pane('Result', null, [outcomeLine(r.failed ? 'error' : 'ok', r.failed ? `${r.failed} of ${r.passed + r.failed} steps failed.` : `All ${r.passed} steps passed.`),
        table(['Step', 'Result', 'Detail'], steps.map((s) => [s.step, s.passed ? chip('ok', 'pass') : chip('error', 'fail'), s.detail]), 'Steps'), downloads(checkout, 'checkout.zip')], { class: 'flush-table' });
    };
    return () => h('div', { class: 'view' }, [
      head('Checkout', 'Runs the steps of a plan on the devices that it names, and gives a report. A plan can change values: the page shows every write first.'),
      pane(['Run a plan', info('checkoutPlan')], 'A plan is a YAML file. A step reads a tag and compares it with the value that you expect, or writes a tag and checks the effect. Tell the operator before you run a plan that writes.', [
        h(FileField, { id: 'plan', label: 'The plan', accept: '.yaml,.yml', kinds: /\.ya?ml$/i, modelValue: form.plan, 'onUpdate:modelValue': (v) => { form.plan = v; } }),
        locked(), h('div', { class: 'form' }, [button({ id: 'checkout', variant: 'outlined', disabled: !form.plan || running(checkout), onClick: run }, 'Run the plan…'), h('span', { class: 'hint' }, 'Reads every value that the plan writes, then asks one time for all writes.')]),
        running(checkout) ? null : notes(checkout.notes)]), results(),
      h(Command, { words: ['checkout', '--report=report.md', '--junit=junit.xml', form.plan ? form.plan.name : 'PLAN'] })]);
  },
};
