# Checkout plan

This page gives the keys of the file of `ethip checkout`. To run a plan, see
[Run a checkout plan](../how-to/run-a-checkout-plan.md).

The file is YAML, at most 1 MiB. An unknown key is an error. The key `steps` has 1 to 500 steps. They run in the order
of the file.

```yaml
steps:
  - { name: idle, device: plc, read: Motor.Running, equals: false }
  - name: start command
    device: plc
    write: Motor.Start
    value: true
    expect: { tag: Motor.Running, equals: true, within: 5s }
```

## A step that reads

| Key | Value |
|---|---|
| `name` | The name in the reports. Default: `step` and its number |
| `device` | Required. The device: an address, a route or an alias of the site profile |
| `read` | Required. The tag to read |
| `equals` | The value that the tag must have |
| `min`, `max` | The smallest and the largest number |
| `within` | The longest time to wait for the value, at most 60s. Default 0s |

Give `equals`, or one or both of `min` and `max`.

## A step that writes

| Key | Value |
|---|---|
| `name` | The name in the reports. Default: `step` and its number |
| `device` | Required. The device |
| `write` | Required. The tag to write. It is not a structure |
| `value` | Required. The value to write |
| `expect` | The check after the write: `tag`, then `equals`, `min`, `max` and `within` as above |
| `restore` | `true`: write the value before back after the check. Default `true` |

Without `expect`, the step passes when the device accepts the write.

## Result

| Exit code | Meaning |
|---|---|
| 0 | Each step passed |
| 6 | One or more steps failed |

`--report FILE` writes the results in Markdown. `--junit FILE` writes them in JUnit XML. In the JUnit file, a step with
a wrong value is a failure, and a step that stopped on an error is an error.
