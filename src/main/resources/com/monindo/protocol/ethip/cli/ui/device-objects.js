// The objects of any device, as raw data: attributes, assemblies, and one service.
import { Command, Octets, blank, button, clean, device, failure, filled, info, loading, outcomeLine, pane, pick, tabs, text, types } from '/parts.js';
import { about, args, slotWords, state } from '/state.js';
import { locked, outcome, propose, useChange, useRun } from '/work.js';
const { h, reactive, onMounted, watch } = window.Vue;

// The classes that the command knows by name: many devices give no list of their objects.
const usual = [[1, 'identity'], [2, 'message-router'], [4, 'assembly'], [6, 'connection-manager'], [0x6B, 'symbol'], [0x6C, 'template'], [0xF5, 'tcpip'], [0xF6, 'ethernet-link']];
const hexText = (s) => s.replace(/[\s:.-]|0x/gi, '').toLowerCase();
const isHex = (s) => s !== '' && s.length % 2 === 0 && /^[0-9a-f]+$/.test(s);
const size = (hex) => `${(hex || '').length / 2} octets`;

export default {
  setup() {
    const spec = state.device;
    const d = about(spec);
    const list = useRun();
    const got = useRun();
    const assembly = useRun();
    const service = reactive({ busy: false, result: null, error: null });
    const setAttribute = useChange();
    const setAssembly = useChange();
    const form = reactive({ part: 'attributes', cls: 'identity', instance: '1', attribute: '', by: 'type', type: 'UINT', value: '', hex: '', number: '100', data: '', code: '0x0E', path: 'identity/1/7', request: '' });
    const path = () => [form.cls, form.instance, form.attribute].map((x) => String(x).trim()).filter(Boolean).join('/');
    const single = () => String(form.attribute).trim() !== '';

    async function read(e) {
      if (e) {
        e.preventDefault();
      }
      setAttribute.clear();
      await got.go(single() ? 'attr-get' : 'attr-list', args(spec, { path: path() }));
      form.hex = got.result ? got.result.hex : '';
    }
    onMounted(() => { list.go('objects', args(spec)); read(); });
    watch(() => d.again, () => { if (form.part === 'assembly') { readAssembly(); } else if (form.part === 'attributes') { read(); } });
    async function write(e) {
      e.preventDefault();
      const r = await setAttribute.go('attr-set', args(spec, form.by === 'hex' ? { path: path(), hex: hexText(form.hex) } : { path: path(), type: form.type, value: form.value.trim() }));
      if (r.sent) {
        await got.go('attr-get', args(spec, { path: path() }));
      }
    }
    async function readAssembly(e) {
      if (e) {
        e.preventDefault();
      }
      setAssembly.clear();
      await assembly.go('assembly-get', args(spec, { instance: Number(form.number) }));
      form.data = assembly.result ? assembly.result.hex : '';
    }
    async function writeAssembly(e) {
      e.preventDefault();
      const r = await setAssembly.go('assembly-set', args(spec, { instance: Number(form.number), data: hexText(form.data) }));
      if (r.sent) {
        await assembly.go('assembly-get', args(spec, { instance: Number(form.number) }));
      }
    }
    async function call(e) {
      e.preventDefault();
      Object.assign(service, { busy: true, error: null, result: null });
      const r = await propose('service', args(spec, filled({ service: form.code, path: form.path, data: hexText(form.request) })));
      Object.assign(service, { busy: false, result: r.result || null, error: r.cancelled || r.code === 0 ? null : r });
    }

    const classes = () => {
      const own = list.result ? list.result.classes.map((c) => [c.class, c.name]) : usual;
      return h('section', { class: 'pane flush side' }, [h('h2', 'Objects'), list.busy ? loading('Reading the list.') : list.result ? null : h('p', { class: 'hint pad-x' }, 'This device gives no list of its objects. These are the usual ones.'),
        h('ul', { class: 'plain picks' }, own.map(([id, name]) => h('li', { key: id }, h('button', { type: 'button', class: form.cls === String(name) && 'on', onClick: () => { form.cls = String(name); form.attribute = ''; read(); } }, [h('span', clean(name)), h('span', { class: 'muted mono' }, `0x${Number(id).toString(16).toUpperCase().padStart(2, '0')}`)]))))]);
    };
    const setter = () => (single() ? pane('Set this attribute', 'Many attributes are read-only: the device then refuses. The page shows the change first, then asks.', [locked() || h('form', { class: 'stack', onSubmit: write }, [
      h('div', { class: 'form top' }, [pick(form, 'by', 'Give', [{ title: 'A value', value: 'type' }, { title: 'Octets', value: 'hex' }], { class: 'short' }), ...(form.by === 'hex' ? [text(form, 'hex', 'Octets, hexadecimal', { hint: 'Example: 0a 00 or 0a00' })] : [pick(form, 'type', 'Type', types, { class: 'short', term: 'type' }), text(form, 'value', 'New value', { hint: 'As the type needs it.' })])]),
      form.by === 'hex' && isHex(hexText(form.hex)) ? h(Octets, { edit: true, label: 'New octets', modelValue: hexText(form.hex), 'onUpdate:modelValue': (v) => { form.hex = v; } }) : null,
      h('div', button({ id: 'attr-set', type: 'submit', variant: 'outlined', disabled: setAttribute.busy || (form.by === 'hex' ? !isHex(hexText(form.hex)) : !form.value.trim()) }, 'Set…')), outcome(setAttribute, 'attr-set')])]) : null);
    const attributes = () => h('div', { class: 'beside' }, [classes(), h('div', { class: 'stack' }, [
      pane(['Read', info('path')], 'Choose an object at the left, or type its class. Without an attribute, the page reads all attributes of the instance.', [h('form', { class: 'form top', onSubmit: read }, [text(form, 'cls', 'Class', { hint: 'A name or a number. Example: identity or 0x01' }), text(form, 'instance', 'Instance', { hint: 'Often 1', class: 'short' }), text(form, 'attribute', 'Attribute', { hint: 'Empty for all', class: 'short' }), button({ id: 'attr-read', type: 'submit', variant: 'flat', color: 'primary', disabled: got.busy }, 'Run')]),
        got.busy && !got.result ? loading('Reading.') : got.error ? failure(got.error, read, single() ? 'attr-get' : 'attr-list') : got.result ? [h('h3', [h('span', { class: 'mono' }, device(got.result.path)), h('span', { class: 'muted num after' }, size(got.result.hex))]), h(Octets, { modelValue: got.result.hex || '', label: 'Attribute data' })] : blank('No attribute read', 'Choose an object, or give a class, an instance and an attribute.')]),
      setter()])]);
    const assemblies = () => h('div', { class: 'stack' }, [pane(['Read an assembly', info('assembly')], 'An assembly holds the data of an I/O connection. Its instance number is in the documentation of the device.', [h('form', { class: 'form top', onSubmit: readAssembly }, [text(form, 'number', 'Instance', { hint: 'Example: 100', class: 'short' }), button({ id: 'assembly-read', type: 'submit', variant: 'flat', color: 'primary', disabled: assembly.busy || !/^\d+$/.test(form.number) }, 'Run')]),
      assembly.busy && !assembly.result ? loading('Reading.') : assembly.error ? failure(assembly.error, readAssembly, 'assembly-get') : assembly.result ? [h('h3', [`Assembly ${assembly.result.instance}`, h('span', { class: 'muted num after' }, `${assembly.result.size} octets`)]), h(Octets, { modelValue: assembly.result.hex, label: 'Assembly data' })] : null]),
    assembly.result ? pane('Set its data', 'Select an octet and type hexadecimal digits, or press a bit. A device refuses data for an assembly that a connection owns.', [locked() || h('form', { class: 'stack', onSubmit: writeAssembly }, [text(form, 'data', 'Octets, hexadecimal', { class: 'wide-field' }),
      isHex(hexText(form.data)) ? h(Octets, { edit: true, label: 'New assembly data', modelValue: hexText(form.data), 'onUpdate:modelValue': (v) => { form.data = v; } }) : null, h('div', button({ id: 'assembly-set', type: 'submit', variant: 'outlined', disabled: setAssembly.busy || !isHex(hexText(form.data)) }, 'Set…')), outcome(setAssembly, 'assembly-set')])]) : null]);
    const services = () => pane('Send one service', 'For a request that the page has no control for. The page knows the services that only read: 0x01, 0x03, 0x0E and 0x55. Each other one can change the device: the page then asks for the name of the device.', [
      h('form', { class: 'stack', onSubmit: call }, [h('div', { class: 'form top' }, [text(form, 'code', 'Service code', { hint: 'Example: 0x0E', class: 'short' }), text(form, 'path', 'Path', { hint: 'class/instance or class/instance/attribute', term: 'path' })]), text(form, 'request', 'Request data, hexadecimal', { hint: 'Empty when the service takes no data.', class: 'wide-field' }),
        isHex(hexText(form.request)) ? h(Octets, { edit: true, label: 'Request data', modelValue: hexText(form.request), 'onUpdate:modelValue': (v) => { form.request = v; } }) : null,
        h('div', button({ id: 'service-send', type: 'submit', variant: 'outlined', disabled: service.busy || !form.code.trim() || !form.path.trim() || (form.request.trim() !== '' && !isHex(hexText(form.request))) }, 'Send…'))]),
      service.error ? failure(service.error, null, 'service') : service.result ? [outcomeLine('ok', `The device answered with status ${clean(service.result.status)} and ${size(service.result.hex)}.`), h(Octets, { modelValue: service.result.hex || '', label: 'Answer' })] : null]);
    const words = () => (form.part === 'service' ? ['service', ...slotWords(spec), ...(form.request.trim() ? [`--data=${hexText(form.request)}`] : []), spec, form.code, form.path]
      : form.part === 'assembly' ? ['assembly', 'get', ...slotWords(spec), spec, form.number] : ['attr', single() ? 'get' : 'list', ...slotWords(spec), spec, path()]);
    return () => [tabs(form, 'part', [['attributes', 'Attributes'], ['assembly', 'Assemblies'], ['service', 'Service']]),
      form.part === 'attributes' ? attributes() : form.part === 'assembly' ? assemblies() : services(), h(Command, { words: words() })];
  },
};
