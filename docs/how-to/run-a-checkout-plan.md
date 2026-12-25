# Run a checkout plan

A checkout plan reads tags and compares them with the values that you expect. It can also write a tag, check the result
and write the value before back.

## Write the plan

Save this text as `plan.yaml`:

```yaml
steps:
  - { name: idle, device: plc, read: Motor.Running, equals: false }
  - name: start command
    device: plc
    write: Motor.Start
    value: true
    expect: { tag: Motor.Running, equals: true, within: 5s }
```

The [plan format](../reference/checkout-plan.md) gives all the keys.

## Run the plan

**Warning:** a write can move equipment. Tell the operator before you run the plan.

1. See the writes. This command sends no change:

```bash
ethip --dry-run checkout plan.yaml
```

2. Run the plan:

```bash
ethip checkout plan.yaml --report report.md --junit report.xml
```

3. Answer `yes` to the question. The command asks one time for all the writes of the plan.
4. Read the report. Exit code 6 means that a step failed.

If the process stops before it writes a value back, [undo the changes](undo-a-change.md).
