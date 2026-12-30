// The help of the page, in one file: the terms, the text of the help panel for each view and tab, and the advice for
// an error. No view writes its own help text. The texts are fixed: nothing of a device comes in here.
import { memory } from '/api.js';
const { reactive } = window.Vue;

/** Whether the help panel is open, and the term that the person asked for. */
export const help = reactive({ open: false, term: null });

export function showHelp(open, term = null) {
  if (help.open !== open) {
    memory({ key: 'help', value: open });
  }
  help.open = open;
  help.term = term;
}

/** The terms: a title, a short text, and an example when one helps. */
export const terms = {
  broadcast: { title: 'Broadcast address', text: ['The address that every device of a subnet listens to. "Find devices" sends one request to it, and each device answers with its identity.',
    'It is the last address of the subnet. Your computer needs an address in the same subnet.'], example: 'Devices at 192.168.1.x with the mask 255.255.255.0: 192.168.1.255' },
  originator: { title: 'Originator identity', text: ['The originator is the side that opens connections and sends requests: here, this computer. Data file requests and I/O connections carry its identity, so that the device knows who talks to it.',
    'Give your ODVA vendor id and a serial number that is unique for it. There is no default, because the numbers must be yours.'], example: '1234:1' },
  slot: { title: 'Slot', text: ['A controller in a chassis is behind its communication module. The slot is the place of the controller in the chassis, counted from 0.',
    'To find it, open the communication module by its address and read the modules of the chassis in Overview.'], example: '0' },
  route: { title: 'Route', text: ['The way to a device behind another one: pairs of a port and a link after the address. A slot is the short form for port 1, the backplane.'], example: '192.0.2.10/1,0' },
  alias: { title: 'Device name', text: ['A site profile gives names to the addresses of a site. Use the name in place of the address.'], example: 'line1' },
  tag: { title: 'Tag', text: ['A named variable of a Logix controller. A controller tag has a plain name. A tag of a program starts with "Program:" and the name of the program.',
    'One element of an array has its number in brackets. One member of a structure has its name after a point.'], example: 'Counter, Program:Main.Speed, Recipe[3], Pump.Speed' },
  live: { title: 'Live', text: ['With Live on, the page reads the values on the screen again and again and marks each change. You choose the interval, and the page remembers it. Without it, the page reads each value one time; after 30 seconds the value is marked old.'] },
  structure: { title: 'Structure', text: ['A tag that groups members under one name. Open it to read the value of each member. To change one member, select it: the page writes it by its full name.'] },
  type: { title: 'Data type', text: ['BOOL is 0 or 1. SINT, INT, DINT and LINT are whole numbers of 8, 16, 32 and 64 bits; with a U in front they have no sign. REAL and LREAL are numbers with a fraction.',
    'The page takes the type of the device. Give another type only when the device does not tell it.'] },
  elements: { title: 'Elements', text: ['The number of elements of an array to read or write in one request, from the element that the name gives.'], example: 'Recipe[2] with 3 elements: Recipe[2], Recipe[3], Recipe[4]' },
  dataFile: { title: 'Data file address', text: ['A data file is a numbered table of values in an SLC 500, a MicroLogix or a PLC-5. The address gives the type and the number of the file, then the element.',
    'N is an integer file, F a floating point file, B a bit file, L a long integer file, ST a string file. A bit of an N, B or L element comes after a slash. Timer, counter, control and status files are not read.'], example: 'N7:0, F8:3, B3:0/5, L19:0, ST9:0' },
  path: { title: 'Object path', text: ['A device holds objects. A class is a kind of object, an instance is one object of that kind, an attribute is one value of the object.',
    'A path names them in this order, with numbers or with the names that the command knows. Without an attribute, a read gives all attributes of the instance.'], example: 'identity/1/7 is the product name; 0xF5/1/5 is the address setting' },
  assembly: { title: 'Assembly', text: ['A block of octets that groups the data of an I/O connection. Each assembly has an instance number: in a connection, this number is the connection point.'], example: '100' },
  point: { title: 'Connection point and size', text: ['The connection point is the instance number of one assembly. The size is the number of octets of its data. The two must agree with the device, or it refuses the connection.',
    'Take them from the documentation of the device or from its EDS file.'], example: 'Point 100, 32 octets' },
  heartbeat: { title: 'Heartbeat point', text: ['A connection that sends no outputs still sends datagrams without data, so that the device knows that the scanner is alive. They go to the heartbeat connection point of the device.'], example: '152' },
  configuration: { title: 'Configuration assembly', text: ['Some devices want the instance number of a configuration assembly in the request that opens the connection. Leave it empty when the documentation names none.'], example: '151' },
  interval: { title: 'Packet interval', text: ['How often each side sends its data on an I/O connection. A device has a shortest interval; a longer one is always safe for a test.'], example: '100ms' },
  inputOnly: { title: 'Input only', text: ['This computer receives the data that the device sends, and sends heartbeats only. It uses one connection of the device and changes no output.'] },
  listenOnly: { title: 'Listen only', text: ['This computer joins a connection that another scanner owns, and receives the same data. That connection must be open and must use multicast.',
    'Some devices stop the data of the owner when the listener closes. Use it only where nothing can move.'] },
  owner: { title: 'Owner of the outputs', text: ['The one connection that writes the outputs of the device. In idle, the device receives the data and does not apply it. In run mode, it applies the outputs: equipment can move.',
    'When the connection closes, the device goes to its safe state.'] },
  snapshot: { title: 'Snapshot', text: ['A file with the identity of a device and the values of its tags at one moment. A structure has the values of its members; an array is listed without values.',
    'Take one before you change values. Compare it later with the device to see what changed.'] },
  tagList: { title: 'Tag list', text: ['A CSV file with the columns name, type and count, or a JSON file. It names the tags of a controller, without values.'] },
  record: { title: 'Record of changes', text: ['Each change that this computer sends adds one line to a file of your user: the time, the device, the target, the value before and the value sent. If the line cannot be written, nothing is sent.'] },
  session: { title: 'Session', text: ['One run of the command. All changes that this page sends until the command stops are one session. Undo works on one session.'] },
  restore: { title: 'Write a snapshot back', text: ['Writes the values of a snapshot to the device that it came from, for the tags that you select. A snapshot also holds counters and values of the process, so there is no button for all of them. The program of the controller can overwrite a value.'] },
  undo: { title: 'Undo', text: ['Writes back the values before the changes of one session. It shows every write first and asks.',
    'It leaves a value that changed after the session, a reset, a service, a string of a data file and a change that failed. It lists what it leaves, with the reason.'] },
  checkoutPlan: { title: 'Checkout plan', text: ['A YAML file with steps. A step reads a tag and compares it with the value that you expect. A step can also write a tag, check the effect and write the value before back.'] },
  deviceCheck: { title: 'Device check', text: ['Reads one device in many ways and writes a report of what works. It changes no value and no configuration. It opens connections for a short time.'] },
  writeCheck: { title: 'Write check', text: ['Writes the data that you name, reads it, and puts the value before back, also after a failure. Between the write and the restore, the program of the controller sees the test value.',
    'It refuses module data and the objects that hold the network settings or the safety functions.'] },
  allowWrite: { title: 'Clients that may write', text: ['A device that this computer runs refuses every write, unless the address of the client is in this list. Give an address or a network. A listed client can write every tag.'], example: '127.0.0.1, 192.0.2.0/24' },
  listenAddress: { title: 'Address to listen on', text: ['An address of this computer and a port. With 127.0.0.1, only programs of this computer can connect. With another address, other computers can connect.'], example: '127.0.0.1:44818' },
  serveConfiguration: { title: 'Serve configuration', text: ['A YAML file that describes a device: its identity, its address, its tags and assemblies, where each value comes from, and who may write.',
    'A configuration can start programs of this computer. For this reason the page runs only the files that were named when the command started.'] },
  metrics: { title: 'Metrics address', text: ['An address of this computer where the device gives its counters as text for a monitoring system. The metrics have no authentication: name the clients that may read them.'], example: '127.0.0.1:9100' },
  siteProfile: { title: 'Site profile', text: ['A file of your user with the settings of one site: the broadcast address, the originator identity, the timeout and the names of the devices. The command line and the page use the same file.'] },
  lock: { title: 'Read-only lock', text: ['With the lock, the command refuses every change of a device. A lock from the start of the program is for every site. A lock in a site profile is for that site. The page can never remove it.'] },
  asks: { title: 'Changes ask first', text: ['The page can change a device. Each change shows the value now and the new value, and the page sends it only after you press "Send". No answer means no.'] },
  timeout: { title: 'Timeout', text: ['The time to wait for an answer of a device, from 100ms to 60s. Give a longer time for a slow link.'], example: '5s' },
  anomaly: { title: 'Protocol anomaly report', text: ['One line that describes an answer of a device that does not follow the protocol. It holds no address, tag name or value. It names the product and its revision.'] },
  mcp: { title: 'MCP', text: ['The Model Context Protocol lets an AI agent use the command as a set of tools. The agent starts the command itself. It can read; it can write only the tags that the site profile lists.'] },
  skills: { title: 'Agent skills', text: ['Instruction files that teach an AI agent to use the command safely. They are installed into the directory of the agent, for one project or for your user.'] },
  status: { title: 'CIP general status', text: ['The code of the answer when a device refuses a request. 0x05: the object, instance or tag does not exist. 0x08: the object does not offer this service. 0x0E: the attribute is read-only. 0x0F: the device does not allow the request. 0x14: the object has no such attribute.'] },
};

// Frequent general status values of a refused request, and what they usually mean.
const statuses = {
  0x01: 'a connection did not open', 0x02: 'the device has no memory or connection left', 0x04: 'a part of the path is wrong or names nothing',
  0x05: 'the object, instance or tag does not exist', 0x08: 'the object does not offer this service', 0x0E: 'the attribute is read-only',
  0x0F: 'the device does not allow the request', 0x14: 'the object has no such attribute', 0x1F: 'an error of this vendor: read the documentation of the device',
};
const absent = new Set([0x05, 0x08, 0x14]);

// What to do when the device refuses, for each kind of request.
const refused = {
  tags: 'Only a Logix controller has a tag list. For a controller in a chassis, open the device with the slot of the controller. For an SLC 500, a MicroLogix or a PLC-5, use Data files.',
  programs: 'Only a Logix controller has programs.',
  read: 'Check the name. A member of a structure needs its full name, for example Pump.Speed.',
  watch: 'Check each name: one name that the device does not have stops the watch.',
  write: 'Check the value and its type. A controller can also protect a tag against writes from outside.',
  'template': 'Only a structure tag of a Logix controller has members.',
  'pccc-read': 'Check that the file and the element exist in the controller. Only an SLC 500, a MicroLogix or a PLC-5 has data files.',
  'pccc-write': 'Check that the file and the element exist, and that the value fits the type of the file.',
  'attr-get': 'Check the class, the instance and the attribute with the documentation of the device.',
  'attr-list': 'Check the class and the instance. Some devices do not give all attributes in one request: read one attribute.',
  'attr-set': 'Many attributes are read-only. Check with the documentation of the device that this one can be set, and the type of its value.',
  'assembly-get': 'Check the instance number of the assembly with the documentation of the device.',
  'assembly-set': 'A device refuses a write to an assembly that a connection owns, and a size that is not the size of the assembly.',
  service: 'Check the service code and the path with the documentation of the device.',
  'io-listen': 'Check the connection points and the sizes with the documentation of the device. For listen only, the connection of the owner must be open and use multicast.',
  'io-run': 'Check the connection points and the sizes. A device accepts only one owner of its outputs: close the connection of the other scanner first.',
  reset: 'The device does not allow this reset type, or it refuses a reset in its present mode.',
  chassis: 'A device without a backplane has no slots.',
  network: 'This device does not give its network settings.',
  restore: 'The device can have another program now, or it is not the device of the snapshot. Take a new snapshot and compare again.',
  undo: 'Read each line: a device can refuse a value that it accepted before.',
};
// What to do in a situation that is not the failure of one request.
const cases = {
  'missing-device': 'Some devices do not answer broadcast requests, and routers stop them. Open the device by its address.',
  'not-read': 'Point at the value to see the reason. The name can be wrong, or the controller does not give this tag to the outside.',
  'no-effect': 'The program of the controller writes the tag at each scan. Change the value that the program uses as its input.',
  'no-data': 'A firewall of this computer stops the datagrams of the device (UDP port 2222).',
  'not-run': 'The checks of connections and of data files need your originator identity. Give it and run the check again.',
  'not-restored': 'Write the value back yourself now: the page shows the target and the value before.',
  'not-in-site': 'The address of the page or a bookmark names a device of another site. Change the site, or press "Open it" to read it here.',
  'site-tasks': 'A task still works on a device of the open site. Press "Stop them and change", or wait for its end.',
  'step-failed': 'The report gives the value that was read and the value that the plan expects. The other steps still run.',
  'not-compared': 'One of the two sides has no tag list: the device is not a Logix controller. The identities are still compared.',
  'port-in-use': 'Another program uses the port. Give another port after the address, for example 127.0.0.1:44819.',
  'no-configuration': 'Stop the command and start it again with the file: ethip ui --serve-config FILE.',
  'undo-left': 'The page lists each change that it left, with the reason. Write those values by hand if you still want them.',
  'no-agent': 'Choose the agent in the list "Agent".',
  'one-silent': 'The report goes on with the others and marks this one. Check its address and its power.',
  'watch-stops': 'One name that the device does not have stops the watch of this device. Remove the name and run again.',
};
const silent = {
  discover: 'Check that the broadcast address is the one of the subnet of the devices, that this computer has an address in that subnet, and that its firewall allows UDP port 44818.',
  chassis: 'The device did not answer for its slots. Check that it is a communication module of a chassis.',
};

/**
 * The advice for a failure: its kind, one sentence "What to do", and the meaning of the status when the device gave one.
 * The kinds: input, silent, refused, absent, locked, busy, lost, partial, failed. The line under an error and the part
 * "When it fails" of the help panel both come from here.
 */
export function advice(result, operation) {
  if (result.situation) {
    return { kind: 'situation', todo: cases[result.situation] };
  }
  // The likely causes that the server names come first.
  if (Array.isArray(result.hints) && result.hints.length) {
    return { kind: 'failed', todo: result.hints.map(String).join(' ') };
  }
  const text = String(result.error || '');
  const code = result.code;
  const found = /general status 0x([0-9a-f]{1,2})/i.exec(text);
  const status = found ? parseInt(found[1], 16) : null;
  const meaning = status !== null && statuses[status] ? `Status 0x${status.toString(16).toUpperCase().padStart(2, '0')}: ${statuses[status]}.` : null;
  if (/changed in another tab|site changes now|choose a site first/.test(text)) {
    return { kind: 'busy', todo: 'Look at the site in the bar, then do it again.' };
  }
  if (/a (job|task) runs/.test(text)) {
    return { kind: 'busy', todo: 'A task of this page still runs. Stop it in Activity, or wait for its end, then try again.' };
  }
  if (/onnection to the program/.test(text)) {
    return { kind: 'lost', todo: 'The command has stopped. Start "ethip ui" again in a terminal and open its new address.' };
  }
  if (code === 5) {
    return { kind: 'locked', todo: /read-only/i.test(text) ? 'This session is read-only. To change a device, start the command without the lock, or use a site profile without it.' : 'A safety rule of the command refused it. The message says which one.' };
  }
  if (code === 3) {
    return { kind: 'silent', todo: silent[operation] || 'Check the address, the cable and the power of the device. A firewall must allow TCP port 44818. For a slow link, give a longer timeout in Settings.' };
  }
  if (code === 4) {
    return { kind: status !== null && absent.has(status) ? 'absent' : 'refused', todo: refused[operation] || 'The device answered, but it refused the request or does not have this data.', meaning };
  }
  if (code === 2) {
    return { kind: 'input', todo: 'Nothing was sent. Correct the value that the message names.' };
  }
  if (code === 6) {
    return { kind: 'partial', todo: 'A part is done. Read the result to see what is missing.' };
  }
  return { kind: 'failed', todo: 'Try again. If it fails again, open Activity and read the log of the task.', meaning };
}

const R = 'reads';
const W = 'changes';
const L = 'this computer';
// An action that changes no value but uses a resource of the device: the page asks before it.
const A = 'asks';

/**
 * The help panel of each view and tab. Fixed parts, in this order: `see` (what you see), `can` (what you can do: the
 * action, whether it reads or changes, and how), `know` (good to know) and `fails` (when it fails).
 */
export const pages = {
  sites: {
    see: ['The sites that you saved on this computer, the last ones first.', 'The page sends nothing to a device before you choose.'],
    can: [['Open a site', L, 'Press its name. The page then has its settings and the names of its devices. No device is read before you open one.'], ['Add a site', L, 'Writes a new site profile, a file of this computer.'], ['Work without a site', L, 'You then open devices by their addresses.'], ['Open this site at each start', L, 'The page and the terminal then use this site by themselves. "Ask at each start" removes that.']],
    know: ['Two customers can use the same addresses. The choice of the site at the start keeps the requests of one away from the other.', 'The lock of a read-only site is only for that site.'],
    fails: [['A site says "cannot be read"', 'site-add', 2]],
    terms: ['siteProfile', 'lock'],
  },
  'site/devices': {
    see: ['The devices that the page knows: those that answered "Find devices", those that you opened by address, and the names of the site profile.', 'A device stays in the list until you change the site or close the tab.'],
    can: [['Find devices', R, 'Sends one request to the broadcast address and lists each device that answers.'], ['Open a device', R, 'Type its address or its name and press Open. The page reads its identity and its health.'],
      ['Open a module in a chassis', R, 'Under "More options", give the slot. The request goes through the communication module to that slot.']],
    know: ['To find these devices at the next start, press "Save as a site…", or "Add to the site…" under More of a device.', 'The page never guesses a network: it asks for the broadcast address once.', 'A controller in a chassis is behind its communication module. Open the module first, read its modules in Overview, then open the controller from there.', 'EtherNet/IP has no authentication. Every computer of the network can read these devices, and change them.'],
    fails: [['No device answers', 'discover', 3], ['A device is missing from the list', 'missing-device'], ['A device that you open does not answer', 'identify', 3], ['The page says that the site does not know a device', 'not-in-site'], ['The site does not change', 'site-tasks']],
    terms: ['broadcast', 'slot', 'route', 'alias'],
  },
  'site/report': {
    see: ['One task that reads many devices: the identity, the network settings and the tags of each one.'],
    can: [['Run', R, 'Choose the devices and press Run. Each device gives a snapshot file.'], ['Save the snapshots', L, 'Save one file or all in one archive. They are the input of Compare.']],
    know: ['A device without Logix tags gives its identity only. Compare then compares the identity only.', 'A snapshot holds values of the site. Keep it as you keep the project files.'],
    fails: [['One device does not answer', 'one-silent']],
    terms: ['snapshot', 'restore'],
  },
  'device/overview': {
    see: ['What the device is and how it is: its identity, the findings of the health check, its network settings and, for a chassis, its modules.'],
    can: [['Read again', R, 'Reads the identity, the health and the network settings again.'], ['Response time', R, 'Sends some requests and gives the shortest and the longest time.'], ['Modules of the chassis', R, 'Asks each slot of the chassis for its identity. Open a module to work with it.'],
      ['Restart the device', W, 'Asks the device to restart. The process that it controls stops. Nothing can take this back.']],
    know: ['The health check reads the status word, the link and the network settings. A finding marked "info" is no problem.', 'Many devices do not give all network attributes. "cannot be read" then means only that the device does not have this value.', 'Reset type 0 restarts the device. Types 1 and 2 also put the factory defaults back: the configuration is lost.'],
    fails: [['The device does not answer', 'identify', 3], ['No slot answers', 'chassis', 4], ['The device refuses the restart', 'reset', 4]],
    terms: ['slot', 'status'],
  },
  'device/tags': {
    see: ['The tags of a Logix controller: the controller tags first, then one group for each program.', 'The value of each tag on the screen is read one time; Live reads it again and again.'],
    can: [['Live', R, 'Turn Live on, and choose the interval beside it. Select a tag to see the trend of its recent readings.'], ['Open a structure or an array', R, 'Press the arrow before the name. An array gives 10 elements at a time.'], ['Write…', W, 'Select the tag, type the new value and press "Write…". The page shows the value now and the new value, then asks. Undo in Changes writes the value before back.'],
      ['Watch', R, 'Press Watch: the tag goes to the Watch view, which keeps the trend while you work elsewhere.']],
    know: ['The program of the controller can overwrite a value at its next scan. A write that seems to have no effect is often this.', 'You have 5 minutes to confirm a write. If the value in the device changes before you confirm, nothing is sent.', 'For a name that is not in the list, use "Read another name".'],
    fails: [['The device gives no tag list', 'tags', 4], ['A value says "not read"', 'not-read'], ['The device refuses a write', 'write', 4], ['A write has no effect', 'no-effect']],
    terms: ['tag', 'live', 'structure', 'type', 'elements'],
  },
  'device/files': {
    see: ['The data files of an SLC 500, a MicroLogix or a PLC-5.', 'You name the addresses to read; the controller gives no list of them.'],
    can: [['Live', R, 'Reads the addresses of the result again and again.'], ['Read addresses', R, 'Type an address, press Add, then Run. Several addresses are read in one task.'], ['Write…', W, 'Select a row of the result, type the values and press "Write…". The page shows the value now and the new value, then asks.']],
    know: ['The requests carry your originator identity. The page asks for it once.', 'Timer, counter, control and status files are not read.', 'Undo cannot write back a string of a data file.'],
    fails: [['The device refuses a read', 'pccc-read', 4], ['The device refuses a write', 'pccc-write', 4]],
    terms: ['dataFile', 'originator', 'elements'],
  },
  'device/objects': {
    see: ['The objects of the device, as raw data: the attributes of an object, the data of an assembly, and one service of your choice.', 'Use it when the device has no tags, or to see what a tag does not show.'],
    can: [['Read an attribute', R, 'Choose an object in the list, or type a class, an instance and an attribute. Without an attribute, the page reads all of them.'], ['Set…', W, 'Give a typed value, or octets. The page shows the change and asks. Undo in Changes writes the data before back.'],
      ['Send a service', W, 'For a service that the page does not know, it asks for the name of the device, because the service can change it.']],
    know: ['The octets are shown as the device sent them. Select an octet to see its bits and the numbers that start there.', 'The numbers of the classes, instances and attributes are in the documentation of the device or in its EDS file.', 'Undo cannot take a service back.'],
    fails: [['The device refuses a read', 'attr-get', 4], ['The device refuses a new value', 'attr-set', 4], ['The device refuses the data of an assembly', 'assembly-set', 4]],
    terms: ['path', 'assembly', 'status'],
  },
  'device/io': {
    see: ['One I/O connection to the device, as a scanner opens it: the data that the device sends, as octets, and the state of the connection.'],
    can: [['Receive the inputs', A, 'Input only: uses one connection of the device and changes no output.'], ['Join the connection of another scanner', A, 'Listen only: receives the same data as the owner. It can disturb the owner when it closes.'],
      ['Drive the outputs', W, 'Owner: sends the output data. In run mode, the device applies it: equipment can move. Nothing can take this back.']],
    know: ['The connection points and the sizes come from the documentation of the device or from its EDS file. The device refuses a connection when one of them is wrong.', 'The connection closes at the end of the duration, or when you press Stop. The device then goes to its safe state.', 'Every I/O connection asks for a confirmation, also with input only, because it uses a connection of the device.'],
    fails: [['The device refuses the connection', 'io-listen', 4], ['The device refuses the outputs', 'io-run', 4], ['The connection opens, but no data comes', 'no-data']],
    terms: ['point', 'heartbeat', 'configuration', 'interval', 'inputOnly', 'listenOnly', 'owner', 'originator'],
  },
  watch: {
    see: ['A list of values of one or more devices, read at a fixed interval.', 'Each value has the trend of its recent readings.', 'The watch goes on while you use other views.'],
    can: [['Add a value', R, 'Choose the device and type a tag, a data file address or an object path. In Tags, the button Watch adds the selected tag.'], ['Run, then Stop', R, 'Run starts one task for each device. Stop ends them; the readings stay.'], ['Save CSV', L, 'Save CSV gives every reading that the page keeps, with its time.']],
    know: ['The command reports a value when it changes. A flat trend means that the value did not change.', 'The page keeps the last 7,200 readings of each value.', 'Without a limit, a watch stops after 12 hours.'],
    fails: [['A device stops with an error', 'watch-stops'], ['A device does not answer', 'watch', 3]],
    terms: ['tag', 'dataFile', 'path'],
  },
  'checks/setup': {
    see: ['One check of this computer: the directories of the command, the site profile, and the way to the network.'],
    can: [['Run', R, 'It sends nothing to a device. Each line that needs a look says what is wrong.']],
    know: ['Run it when no device answers.', 'The broadcast address and the originator identity come from the site, or from Settings.'],
    fails: [],
    terms: ['broadcast', 'originator', 'siteProfile'],
  },
  'checks/plan': {
    see: ['A checkout plan: steps that read tags and compare them with the values that you expect, and steps that write a tag and check the effect.'],
    can: [['Run the plan…', W, 'Upload the plan and press "Run the plan…". The page reads every value that the plan writes, shows all writes in one list and asks one time.'], ['Save the report', L, 'The report as text, and a JUnit file for a build server.']],
    know: ['A write can move equipment. Tell the operator before you run a plan.', 'A step with "restore" writes the value before back. If the run stops before that, use Undo in Changes. A value that did not go back shows at the top of each view.', 'A plan names devices by address or by the names of the site profile.'],
    fails: [['A step fails', 'step-failed'], ['A device of the plan does not answer', 'read', 3]],
    terms: ['checkoutPlan', 'undo', 'alias'],
  },
  'device/checks': {
    see: ['Two checks of how the command works with this device.', 'The device check reads it in many ways.', 'The write check changes the values that you name for a moment and puts them back.', 'Each one gives a verdict for each way, and a report.'],
    can: [['Run the device check', R, 'It changes no value and no configuration. It opens connections for a short time and closes them.'], ['Add what the device needs', R, 'Name some tags when the device gives no tag list, data file addresses for an SLC 500, a MicroLogix or a PLC-5, and I/O connections to receive data for 3 seconds.'],
      ['Run the write check…', W, 'Name the data, then press "Run the write check…". The page lists every write, also those that put the values back, and asks for the name of the device.'], ['Save the report', L, 'The report holds the address, the names and the values of the device. The page sends it to nobody.']],
    know: ['Use a device on a test bench, not an installation in production.', 'The device check also works in a read-only session, except a listen-only connection: that one asks first.', '"variant" means that the device answers in another way that is also correct. "not applicable" means that the device does not have this function.',
      'In a write check, the program of the controller sees the test value between the write and the restore. Taking the outputs and restarting the device cannot be taken back.'],
    fails: [['Checks are listed as "not run"', 'not-run'], ['A value is "not restored"', 'not-restored'], ['The device does not answer', 'identify', 3]],
    terms: ['deviceCheck', 'writeCheck', 'originator', 'point', 'listenOnly', 'owner'],
  },
  'compare/snapshots': {
    see: ['Snapshots of devices, and the differences between two of them or between one and the device now.'],
    can: [['Take a snapshot', R, 'Reads the identity and the tag values of the device and gives a file.'], ['Compare', R, 'Choose the first file, then a second file or a device. The result lists each tag that was added, removed or changed.'], ['Write back…', W, 'After a comparison with the device, select the values that you want back. The page shows each change, then asks. Undo in Changes takes them back.'], ['Save JSON', L, 'As a JSON file.']],
    know: ['Take a snapshot before you change values on a site. It is the answer to "what was it before?".', 'Arrays are listed without values, so a change inside an array is not found.', 'A file that the page made in this session is in the list of each file field.'],
    fails: [['"The tags were not compared"', 'not-compared'], ['The device does not answer', 'identify', 3]],
    terms: ['snapshot'],
  },
  'compare/lists': {
    see: ['Tag lists: the names and the types of the tags of a controller, without values.'],
    can: [['Export the tag list of a device', R, 'As CSV or JSON.'], ['Check a tag list', L, 'Finds lines that are not valid, before you use the file.'], ['Compare', R, 'Two files, or a file with the device now: the tags that were added or removed, and those whose type changed.']],
    know: ['A tag list is also the input of Simulate: the simulated device has these tags.', 'Compare a list with the device after a download of the program, to see whether a tag that your software uses is gone.'],
    fails: [['The device gives no tag list', 'tags', 4]],
    terms: ['tagList'],
  },
  'simulate/sim': {
    see: ['A simulated device that this computer runs: it has the tags of a tag list, or the tags and the values of a snapshot.', 'Use it to test a client without a controller.'],
    can: [['Start', L, 'Upload a tag list or a snapshot, give an address of this computer and press Start.'], ['Open this device', R, 'When it listens, "Open this device" opens it in the page like any other device.'], ['Allow writes', L, 'Under "More options", name the clients that may write.']],
    know: ['Never start a simulated device on the network of a real site.', 'With a tag list, each value starts at 0. Structure tags and program tags are not simulated.', 'With 127.0.0.1, only programs of this computer can connect.'],
    fails: [['The device does not start', 'port-in-use']],
    terms: ['listenAddress', 'allowWrite', 'tagList', 'snapshot', 'originator'],
  },
  'simulate/serve': {
    see: ['A device that this computer runs from a configuration file: its values come from programs, files or generators that the file names.'],
    can: [['Check the file', L, 'Reads the file and tries each source one time. It starts no device.'], ['Start', L, 'It listens on the address of the file until you stop it.']],
    know: ['A configuration can start programs. For this reason the page runs only the files that were named when the command started.', 'The file says who may write. Without that, the device refuses every write.'],
    fails: [['No configuration is in the list', 'no-configuration'], ['The device does not start', 'port-in-use']],
    terms: ['serveConfiguration', 'metrics', 'allowWrite'],
  },
  changes: {
    see: ['Every change that this computer sent to a device, the newest first, in groups of one session: the value before, the value sent and the result.'],
    can: [['Device', L, 'Shows the changes of one device only.'], ['Undo…', W, 'Press "Undo…" on the session. The page reads the values now, shows every write and asks.'], ['More options', L, 'Choose how many lines to read.']],
    know: ['Undo leaves a value that changed after the session: someone else set it.', 'Undo cannot take back a reset, a service or a string of a data file.', 'The record is a file of your user on this computer. Changes that another computer sent are not in it.'],
    fails: [['Undo leaves some changes', 'undo-left'], ['A device refuses a value', 'undo', 4]],
    terms: ['record', 'session', 'undo'],
  },
  'settings/session': {
    see: ['The settings of this session, and under each one where its value comes from: the start of the program, the profile of the site, or this session.', 'What the page remembers from one start to the next, and in which file.'],
    can: [['Use these settings', L, 'They apply until the program stops or the site changes. No task may run at that moment.'], ['Save to the site', L, 'Writes the settings of the session into the profile of the open site.'], ['Use the profile again', L, 'Forgets the settings of the session.'], ['Forget the last sites and devices', L, 'Empties the list. The theme, the help panel and the interval of Live stay.']],
    know: ['Nothing goes into a site profile without a button.', 'The memory names sites and addresses, but never a password, a key or a value of a device.', 'The page cannot remove a read-only lock.'],
    fails: [['"A task runs: stop it first"', 'settings', 0, 'a task runs']],
    terms: ['broadcast', 'originator', 'timeout', 'anomaly', 'siteProfile', 'lock'],
  },
  'settings/profiles': {
    see: ['The site profiles of your user: one file for each site, with its settings and the names of its devices.'],
    can: [['Add a site', L, 'Writes a new file, and opens the site.'], ['Change', L, 'Writes only what you changed. The rest of the file stays, also the list of the tags that an agent may write.'], ['Open this site at each start', L, 'The command line then uses it too, when you name no other site.'], ['Remove…', L, 'Deletes its file.']],
    know: ['The page does not change a read-only profile. Use "ethip site set" in a terminal.', 'With device names, you type "line1" in place of an address, in the page and in a terminal.'],
    fails: [['A profile is not saved', 'site-add', 2]],
    terms: ['siteProfile', 'alias', 'lock', 'broadcast', 'originator'],
  },
  'settings/agents': {
    see: ['What an AI agent needs to use the command: the skills, and the text that connects the agent to the command.'],
    can: [['Install, update or remove the skills', L, 'The page lists the files first, then asks. It writes into the directory of the agent.'], ['Connect an agent', L, 'Copy the text into the configuration of the agent. The agent starts the command itself.']],
    know: ['An agent can read. It can write only the tags that the site profile lists, and a person can confirm each write.', 'An agent cannot run a write check.'],
    fails: [['"No agent is in use here"', 'no-agent']],
    terms: ['mcp', 'skills', 'siteProfile'],
  },
  'settings/terminal': {
    see: ['What helps in a terminal: the completion of the shell, and the reference of every command, option and limit.'],
    can: [['Save the completion script', L, 'For bash, zsh, fish or PowerShell.'], ['Read the reference', L, 'Filter by a word. "Save as Markdown" gives the whole page.']],
    know: ['Each view of the page has a folded line "Command line" with the same action for a terminal.'],
    fails: [],
    terms: [],
  },
  'settings/about': {
    see: ['The versions, the licence and the third-party software of the page.'],
    can: [],
    know: [],
    fails: [],
    terms: [],
  },
};

// The keys of the page, and those of one view.
const everywhere = [['?', 'Open or close this help.'], ['Ctrl+K, or Cmd+K', 'Find a view, a device, a tag or a word of the help.'], ['Esc', 'Close a pane, a dialog or the activity.']];
const local = {
  'device/tags': [['/', 'Go to the filter of the tags.'], ['Arrows, Page Up, Page Down, Home, End', 'Move in the list of tags.'], ['Enter', 'Open or close a group, a structure or an array.']],
  'device/objects': [['Arrows', 'Move in the octets, when the octets have the focus.']],
};
export const keysOf = (where) => [...(local[where] || []), ...everywhere];
