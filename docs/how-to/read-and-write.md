# Read and write data

## Read

```bash
ethip read 192.0.2.10 Counter Program:Main.Speed --slot 0
ethip read 192.0.2.10 Buffer --count 10 --slot 0
ethip read 192.0.2.10 identity/1/7
ethip --originator 1234:1 pccc read 192.0.2.20 N7:0
```

PCCC needs your originator identity: your ODVA vendor id and a serial number.

To follow values, use `watch`. It writes one line for each change:

```bash
ethip watch 192.0.2.10 Counter --poll 500ms --slot 0
```

## Write

1. Check the change with `--dry-run`:

```bash
ethip --dry-run write 192.0.2.10 Setpoint 21.5 --slot 0
```

2. Send it:

```bash
ethip write 192.0.2.10 Setpoint 21.5 --slot 0
```

3. Answer `yes` to the question.

The controller program can overwrite the value at its next scan.

In a script, no person can answer. Add `--yes` to confirm the change.

## Refuse every change

Add `--read-only`, or set `ETHIP_READ_ONLY=1`. Then each change command stops with exit code 5.

## Find what was changed

`ethip` adds one line to `audit.jsonl` for each change that it sends. The file is in the state directory of
`ethip`. Run `ethip doctor` to see the directory. If the line cannot be written, the command stops.

## Read a structure

Name the tag, for example `ethip read 192.0.2.10 Pump --slot 0`. The output shows each member by name. With
`--output json`, the value has a list `members` of `name` and `value`, or `text` for a string. To change one member,
write it by its name, for example `Pump.Speed`.
