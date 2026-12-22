# Undo a change and run a checkout plan

## See what you changed

```bash
ethip audit log --limit 20
```

## Undo the last change

```bash
ethip --dry-run undo
ethip undo
```

`undo` writes back the value that the change replaced. It refuses when the device no longer holds the value sent. Run
it again to go one change further back. It covers `write`, `attr set` and `assembly set`, not `reset`, `service` or
PCCC strings.

## Run a checkout plan

```yaml
steps:
  - { name: idle, device: plc, read: Motor.Running, equals: false }
  - name: start command
    device: plc
    write: Motor.Start
    value: true
    expect: { tag: Motor.Running, equals: true, within: 5s }
```

```bash
ethip --dry-run checkout plan.yaml
ethip checkout plan.yaml --report report.md
```

A step has `read`, or `write` with `value`. A check has `equals`, or `min` and `max`. `within` waits up to 60s. A
write step writes the earlier value back after its check, unless it says `restore: false`. The command asks one time
for all the writes of the plan.
