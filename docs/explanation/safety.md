# Safety rules

EtherNet/IP has no authentication and no encryption. Any computer on the network can change a device. The guards of
`ethip` protect you from your own mistakes and from an agent that goes too far. They do not protect the device.

Each change passes these steps in order:

1. The read-only lock: `--read-only`, `ETHIP_READ_ONLY=1` or `read-only: true` in the site profile refuses it.
   In the page of `ui`, the lock of a profile is for that site only. `--read-only` and the variable lock each site.
2. For an AI agent, only the writes that `mcp.writable` lists.
3. `--dry-run` shows the change and sends nothing.
4. The confirmation. Without a terminal, `--yes` is needed.
5. The request, then one line in the audit trail with the value before and the value sent.

An I/O connection and a `reset` pass the same steps. `serve` has its own guard: it refuses every write unless the item
is writable and the address of the client is in `writes.allow-from`. `sim` refuses every write unless `--allow-write`
names the address of the client. A gateway or a proxy can put its own address in place of the client address: one entry with that
address then allows every client behind it. Name such addresses in `ETHIP_SHARED_ADDRESSES`, and `ethip` refuses them in
an allow-list. The container image does this for its own networks. Because an address can be forged, keep `serve` and `sim` on a network that only
trusted devices can reach.

## The page of `ui`

A computer that moves between sites can send the requests of one site to the network of another one, because two sites can
use the same addresses. For this reason, the page sends nothing before you choose a site, also when it remembers the last
one. The bar and each question before a change show the open site. A change that you prepared for one site is never sent
after a change of site.

The page cannot remove a lock. But a lock of a profile protects only the work with that profile: the same device, opened by
its address without a site, has no lock. Use `--read-only` when the page must not change any device.

## `probe`

`probe` works with the read-only lock on, because it changes no value and no configuration. It can open connections,
which the device holds for a short time. The command closes them at the end and on Ctrl+C. It receives I/O data only
from the connection points that you name. It sends no output data and no configuration data.

A `listen-only` connection can still disturb some devices: OpENer, for example, stops the data of the owner when the
listener closes. The command cannot prevent this. For this reason, `probe` opens such a connection only when you name it,
and the connection passes the steps above: the read-only lock refuses it, and it needs a confirmation.

## `probe-write`

A check of the writes must change something. `probe-write` limits what can go wrong:

- It writes only the data that you name. It refuses module data and the objects that hold the network settings or the
  safety functions.
- It passes the steps above, with one confirmation for the complete list of changes. The list includes the writes that put
  the values back.
- An AI agent cannot run it.
- It reads each value several times first. It leaves out a value that changes, because a program or another client
  controls it.
- After each write it reads the value, then puts the earlier value back and reads again. It does this also after a
  failure and on Ctrl+C.
- It does not replace a value that it did not write: another client put it there. The test of a wrong type is the one
  exception. A device can then store a value that the command cannot predict, so the command always puts the earlier
  value back.

It cannot put a value back when the network is lost. It then lists the value as `NOT RESTORED`. If the computer stops
during the run, the report has the earlier values: the command writes the file before the first change. Between the write
and the restore, the program of the controller sees the test value.

Two options do what nobody can put back: `--outputs` takes the outputs of the device, and `--reset` restarts it. Each one
runs only when you name it, and the confirmation includes it. `--outputs` sends zeros in idle; the device applies outputs
only when you also give `--data`. `--reset` asks for a restart, never for the factory defaults.
