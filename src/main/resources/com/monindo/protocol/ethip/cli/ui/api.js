// The way to the server. Each call starts a job; one request at a time waits for the events of every job.
const { reactive } = window.Vue;

const key = window.sessionStorage.getItem('key') || '';
export const link = reactive({ key: key !== '', lost: false, stopped: false, revision: 0, attention: [], jobs: [], ready: false, verbose: false });

/** What the page does when the site, its settings or a value to write back changed: `state.js` sets it. */
export const news = { changed: async () => {} };

const waiting = new Map();
const early = new Map();
let starting = 0;
let after = 0;

async function request(path, body) {
  // The revision says which site this page shows: the server refuses a request that was made for another one.
  const headers = { 'X-Ethip-Key': key, 'X-Ethip-Revision': String(link.revision) };
  const init = { credentials: 'same-origin', headers };
  if (body !== undefined) {
    init.method = 'POST';
    headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(body);
  }
  const r = await fetch(path, init);
  let data;
  try {
    data = await r.json();
  } catch (e) {
    data = { error: `the server answered HTTP ${r.status}` };
  }
  if (r.status === 401 || r.status === 403) {
    // Another start has other keys.
    link.key = false;
  }
  if (!r.ok && !data.error) {
    data.error = `the server answered HTTP ${r.status}`;
  }
  return data;
}

async function safe(path, body) {
  try {
    return await request(path, body);
  } catch (e) {
    link.lost = true;
    return { error: 'No connection to the program. It has stopped, or this computer blocks the connection.' };
  }
}

// Several parts of the page can follow one job. While `held` is a list, the events wait in it.
const watcher = (on, done) => ({ on, done, notes: [], seen: 0, held: null });

function listener(job, w) {
  waiting.set(job, [...(waiting.get(job) || []), w]);
}

function forgetListener(job, w) {
  const left = (waiting.get(job) || []).filter((x) => x !== w);
  if (left.length) {
    waiting.set(job, left);
  } else {
    waiting.delete(job);
  }
}

function hand(w, event) {
  if (w.held) {
    w.held.push(event);
    return;
  }
  if (event.n <= w.seen) {
    return;
  }
  w.seen = event.n;
  if (event.type === 'data' && w.on.data) {
    w.on.data(event.data, event.time);
  } else if (event.type === 'step' && w.on.step) {
    w.on.step(event);
  } else if (event.type === 'note') {
    w.notes.push(event.text);
    if (w.on.note) {
      w.on.note(event.text);
    }
  } else if (event.type === 'end') {
    forgetListener(event.job, w);
    w.done({ ...event, notes: w.notes });
  }
}

function deliver(event) {
  const all = waiting.get(event.job);
  if (all) {
    all.forEach((w) => hand(w, event));
  } else if (starting > 0) {
    early.set(event.job, [...(early.get(event.job) || []), event]);
  }
}

// No job starts before the page knows which event is the last one: the end of a fast job would be lost.
let begun;
const ready = new Promise((done) => { begun = done; });

async function follow(path, body, on) {
  await ready;
  starting++;
  let answer;
  try {
    answer = await safe(path, body);
    if (answer.error) {
      return { code: 2, error: answer.error, notes: [] };
    }
    if (on.started) {
      on.started(answer.job);
    }
    const end = new Promise((done) => { listener(answer.job, watcher(on, done)); });
    const missed = early.get(answer.job) || [];
    early.delete(answer.job);
    missed.forEach(deliver);
    return end;
  } finally {
    starting--;
    if (starting === 0) {
      early.clear();
    }
  }
}

/** Runs an operation that only reads. `on.data` gets each document, `on.started` the job. */
export const run = (operation, args, on = {}) => follow('/api/jobs', { operation, arguments: args, verbose: link.verbose }, on);
/** Plans a change: the answer has `plan` and `changes`, or an error. */
export const plan = (operation, args, on = {}) => follow('/api/plan', { operation, arguments: args, verbose: link.verbose }, on);
/** Sends a plan that the person confirmed, with the text that they typed. */
export const send = (id, name, on = {}) => follow('/api/send', { plan: id, name }, on);
/** Answers the question of a job. */
export const answer = (job, question, yes, name) => safe('/api/answer', { job, question, yes, name });
export const forget = (id) => safe('/api/forget', { plan: id });
export const stop = (job) => safe('/api/stop', { job });
export const info = () => safe('/api/info');
export const settings = (s) => safe('/api/settings', s);
/** Changes the site. The answer names the tasks that work on a device, unless `stop` is true. */
export const site = (name, stop) => safe('/api/site', { site: name, stop });
/** Notes a choice or a place in the memory of the page, which stays from one start to the next. */
export const memory = (what) => safe('/api/memory', what);
/** The person read which values are not back. */
export const read = (id) => safe('/api/read', { id });
export const quit = (stopTasks) => safe('/api/quit', { stop: stopTasks });
/** Every kept event of one job. */
export const history = (job) => safe(`/api/events?job=${encodeURIComponent(job)}`);

/** Follows a job that runs already, or that ended: every event that is kept, then the next ones. */
export async function attach(job, on) {
  let w;
  const end = new Promise((done) => { w = watcher(on, done); });
  w.held = [];
  listener(job, w);
  const past = await history(job);
  const next = w.held;
  w.held = null;
  (past.events || []).forEach((e) => hand(w, e));
  next.forEach((e) => hand(w, e));
  if (!(past.jobs || []).some((j) => j.id === job)) {
    forgetListener(job, w);
    w.done({ code: 1, error: 'This job is not kept any more.', notes: [] });
  }
  return end;
}

/** Sends a file to the private directory of the session. The answer has its id, or an error. */
export async function upload(file) {
  const name = file.name.replace(/[^A-Za-z0-9._ -]/g, '_').replace(/^[^A-Za-z0-9]+/, '').slice(-100) || 'file';
  try {
    const r = await fetch(`/api/upload?name=${encodeURIComponent(name)}`, { method: 'POST', credentials: 'same-origin', headers: { 'X-Ethip-Key': key, 'Content-Type': 'application/octet-stream' }, body: file });
    return await r.json();
  } catch (e) {
    return { error: 'The file was not sent. The largest size is 4 MiB.' };
  }
}

/** The content of a file of the session, or of all files of a job, or null when it is gone. */
export async function content(path) {
  try {
    const r = await fetch(path, { credentials: 'same-origin', headers: { 'X-Ethip-Key': key } });
    return r.ok ? await r.blob() : null;
  } catch (e) {
    return null;
  }
}

const pause = (ms) => new Promise((r) => { setTimeout(r, ms); });

/** Follows the events for as long as the page is open. */
export async function listen() {
  const first = await safe('/api/jobs');
  link.jobs = first.jobs || [];
  after = first.last || 0;
  link.ready = true;
  begun();
  let failed = 0;
  while (link.key && !link.stopped) {
    try {
      const batch = await request(`/api/events?after=${after}`);
      if (batch.error) {
        await pause(link.key ? 2000 : 0);
        continue;
      }
      failed = 0;
      link.lost = false;
      if (batch.revision !== link.revision || JSON.stringify(batch.attention) !== JSON.stringify(link.attention)) {
        link.attention = batch.attention;
        await news.changed();
      }
      link.jobs = batch.jobs;
      batch.events.forEach(deliver);
      after = batch.next;
    } catch (e) {
      // One failure is not the end: a page that loads again also stops its request.
      failed++;
      if (failed < 2) {
        await pause(1000);
        continue;
      }
      link.lost = true;
      for (const [id, all] of [...waiting]) {
        waiting.delete(id);
        all.forEach((w) => w.done({ code: 1, error: 'The connection to the program is lost.', notes: w.notes }));
      }
      await pause(2000);
    }
  }
}
