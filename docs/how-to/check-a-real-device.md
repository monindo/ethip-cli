# Check a real device

`ethip probe` and `ethip probe-write` check how the command works with your device. Each one writes a report on your
computer. Use a device on a test bench, not an installation in production.

## Check the reads

1. Run the check:

```bash
ethip --read-only probe 192.0.2.10 --slot 0
```

It changes no value and no configuration. Leave `--slot` out when the device is not in a chassis.

2. If the device gives no tag list, name some tags: `--tag Counter --tag Speed`.
3. For an SLC 500, a MicroLogix or a PLC-5, name some addresses: `--pccc N7:0 --pccc ST9:0`.

The checks of connections and of PCCC data need your originator identity: `--originator vendor:serial`. Without it, the
report lists them as not run. With it, `probe` opens connections for a short time and closes them. To leave the
connections out, add `--no-connections`.

## Check the I/O data

`probe` tries no I/O connection by itself. Take the connection points and the size from the documentation of the device:

```bash
ethip --read-only --originator 1234:1 probe 192.0.2.10 --io input-only:152:100:32
```

If the documentation names a configuration assembly, add its instance: `input-only:152:100:32:151`.

The command receives data for 3 seconds. It sends a heartbeat, no output data and no configuration data.

To receive the data of a connection that another originator owns, use `listen-only`. That connection must be open, and it
must use multicast. Give its packet interval with `--rpi`:

```bash
ethip --originator 1234:1 probe 192.0.2.10 --io listen-only:153:100:32 --rpi 50ms
```

**Warning:** some devices stop the data of the owner when the `listen-only` connection closes. We saw this with OpENer.
The owner then has a timeout. For this reason, the command asks for confirmation, and `--read-only` refuses it. Use `listen-only` only on a bench where nothing can move.

## Compare ten values

A check that passes does not prove that a value is correct. Read ten values with `ethip read` and with a tool that you
trust, and compare them. Include a text, a decimal number and a negative number. For an SLC 500 or a MicroLogix, a text
(`ST`) is the most useful value.

## Send the report

Send the file to `dev@monindo.com`, also when every check passes. The command does not send it.

The report holds the address, the names and the values of the device. Do not attach it to a public issue. In the e-mail,
write:

- The catalog number and the firmware revision of the device.
- The result of the comparison of the ten values.
- What the device does wrong with `ethip`, if you know it.

If the end of the run speaks of a possible security issue, follow the [security policy](../../SECURITY.md).

## Check the writes

**Warning:** `probe-write` changes the values that you name for a moment. Name only data that moves no equipment and that
no program writes.

1. List the tags that you can name. This run writes nothing:

```bash
ethip probe-write 192.0.2.10 --slot 0
```

2. See the changes. This run sends none:

```bash
ethip --dry-run probe-write 192.0.2.10 --slot 0 --tag TestCounter
```

3. Run the check, and confirm:

```bash
ethip probe-write 192.0.2.10 --slot 0 --tag TestCounter
```

4. Read the end of the output. A line that starts with `NOT RESTORED` gives a value to check, and to put back by hand.
5. Send the report, as above.

For PCCC data, use `--pccc` for an SLC 500 or a MicroLogix, and `--plc5` for a PLC-5. If the PLC-5 has only the typed
commands or only the word commands, the report lists the others as not run. `--attribute` writes the octets that
an attribute already has.

If the computer stops during the run, open the report: `targets` has the value of each target before the run. The command
writes the file before the first change. `ethip undo` can put back a simple tag when `ethip audit log`
shows its last write. It cannot put back a structure, a PCCC text or a PLC-5 address: do that by hand.

`probe-write` puts back the characters of a PCCC text. If the element holds old characters after the end of its text, the
write erases them.

## Check the outputs and a restart

**Warning:** these two checks disturb the device, and `probe-write` cannot take them back. Do them only on a bench where
nothing can move.

To check the outputs of an adapter, take the connection points and the sizes from its documentation:

```bash
ethip --originator 1234:1 probe-write 192.0.2.10 --outputs 150:32 --input 100:32 --config 151
```

The command owns the outputs for 2 seconds and sends zeros in idle. To check the run mode too, add `--data` with the octets
to send: the device applies them. After the connection closes, the outputs go to the state that the device is configured
for. Leave `--config` out when the documentation names no configuration assembly.

To check a restart, use `--reset`. The command restarts the device and waits until it answers again. If
it does not come back, the wait ends after one to four minutes with the default timeout:

```bash
ethip probe-write 192.0.2.10 --reset
```

With other checks in the same command, the restart comes last. It does not run when a value was not put back.

The [report reference](../reference/output.md#reports-of-probe-and-probe-write) gives the fields and the outcomes. The
[safety rules](../explanation/safety.md#probe-write) explain how `probe-write` puts the values back.
