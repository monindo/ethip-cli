import brand from '/brand.js';
import { run } from '/api.js';
import { clean } from '/parts.js';
const { h, ref, onMounted } = window.Vue;

export default {
  setup() {
    const v = ref(null);
    onMounted(async () => { v.value = (await run('version', {})).result || {}; });
    return () => h('div', { class: 'stack about' }, [h('p', { class: 'large' }, [h('span', { class: 'brand' }, brand.maker), ` ${brand.tool}`]), h('p', { class: 'lead' }, `Tools for ${brand.protocol} devices.`),
      h('section', { class: 'pane' }, [h('h2', 'Versions'), h('dl', { class: 'facts' }, Object.entries(v.value || {}).filter(([k]) => k !== 'schema').flatMap(([k, x]) => (x && typeof x === 'object' ? Object.entries(x) : [[k, x]])).flatMap(([k, x]) => [h('dt', clean(k)), h('dd', { class: 'num' }, clean(x))]))]),
      h('section', { class: 'pane' }, [h('h2', 'Licence'), h('p', `${brand.copyright}. ${brand.licence}.`), h('p', ['Web address: ', h('span', { class: 'pick mono' }, brand.site)]), h('p', { class: 'muted' }, brand.notice)]),
      h('section', { class: 'pane' }, [h('h2', 'Third-party software of this page'), h('ul', { class: 'plain' }, ['Vue 3.5.48, MIT, Copyright (c) 2018-present, Yuxi (Evan) You', 'Vuetify 4.4.2, MIT, Copyright (c) 2016-now Vuetify, LLC', 'Material Design Icons 7.4.47, Apache-2.0, Pictogrammers'].map((t) => h('li', { key: t }, t))), h('p', { class: 'muted' }, 'The licence texts are in the jar of the command, in META-INF/licenses.')])]);
  },
};
