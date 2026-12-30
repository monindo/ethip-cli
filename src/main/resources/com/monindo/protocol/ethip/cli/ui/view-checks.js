// The checks for the site and for several devices: the setup of this computer, and a checkout plan.
import { Command, blank, button, chip, failure, head, info, loading, outcomeLine, pane, places, table } from '/parts.js';
import { state } from '/state.js';
import { FileField, downloads, locked, marks, notes, progress, running, start, track, useRun } from '/work.js';
const { h, reactive } = window.Vue;

const Setup = {
  setup() {
    const doctor = useRun();
    const all = () => doctor.result.checks;
    const bad = () => all().filter((c) => !c.ok).length;
    return () => [pane('Check the setup', 'Tests this computer: the directories of the command, the site profile and the way to the network. Reads only.', [h('div', button({ id: 'doctor', variant: 'flat', color: 'primary', disabled: doctor.busy, onClick: () => doctor.go('doctor', {}) }, 'Run')),
      doctor.busy ? loading('Checking the setup.') : doctor.error && !doctor.result ? failure(doctor.error, null, 'doctor') : doctor.result ? [outcomeLine(bad() ? 'warning' : 'ok', bad() ? `${bad()} of ${all().length} checks need a look.` : `All ${all().length} checks are good.`),
        table(['Check', 'Result', 'Detail'], all().map((c) => [c.check, c.ok ? chip('ok', 'good') : chip('warning', 'look'), c.detail]), 'Setup of this computer')] : null], { class: 'flush-table', ...marks(doctor) }), h(Command, { words: ['doctor'] })];
  },
};

const Plan = {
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
        table(['Step', 'Result', 'Detail'], steps.map((s) => [s.step, s.passed ? chip('ok', 'pass') : chip('error', 'fail'), s.detail]), 'Steps'), downloads(checkout, 'checkout.zip')], { class: 'flush-table', ...marks(checkout) });
    };
    return () => [
      pane(['Run a plan', info('checkoutPlan')], 'Runs the steps of a YAML file on the devices that it names, and gives a report. A step reads a tag and compares it with the value that you expect, or writes a tag and checks the effect. Tell the operator before you run a plan that writes.', [
        h(FileField, { id: 'plan', label: 'The plan', accept: '.yaml,.yml', kinds: /\.ya?ml$/i, modelValue: form.plan, 'onUpdate:modelValue': (v) => { form.plan = v; } }),
        locked(), h('div', { class: 'form' }, [button({ id: 'checkout', variant: 'outlined', disabled: !form.plan || running(checkout), onClick: run }, 'Run the plan…'), h('span', { class: 'hint' }, 'Reads every value that the plan writes, then asks one time for all writes.')]),
        running(checkout) ? null : notes(checkout.notes)]), results(),
      h(Command, { words: ['checkout', '--report=report.md', '--junit=junit.xml', form.plan ? form.plan.name : 'PLAN'] })];
  },
};

export default {
  setup: () => () => h('div', { class: 'view' }, [head('Checks', 'The setup of this computer, and the checkout of the devices of a site. The setup reads only; a checkout plan can change values and shows every write first.'),
    places('checks', state.tab, [['setup', 'Setup'], ['plan', 'Checkout plan']]), state.tab === 'plan' ? h(Plan) : h(Setup)]),
};
