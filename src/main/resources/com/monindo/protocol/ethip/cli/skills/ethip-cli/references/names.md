# Data names, values and exit codes

## Data names

| Form | Example | Meaning |
|---|---|---|
| Tag | `Counter`, `Program:Main.Speed[2]` | A Logix tag, controller or program scope |
| PCCC address | `N7:0`, `F8:1`, `ST9:0` | A data file element of an SLC 500, MicroLogix or PLC-5 controller |
| CIP path | `identity/1/7`, `0x01/1/7` | Class, instance, attribute. Class names: `identity`, `message-router`, `assembly`, `connection-manager`, `symbol`, `template`, `tcpip`, `ethernet-link` |

`read` takes all three forms. `write` takes a tag or a PCCC address. `attr set` takes a CIP path.

## Values

- Booleans: `1`, `0`, `true`, `false`, `on`, `off`.
- Integers: decimal, or `0x` for hexadecimal.
- The data type of a write comes from the value that is read first. `--type DINT` gives it.
- Attributes are raw octets in hexadecimal text. Numbers are little-endian.

## Exit codes

| Code | Meaning |
|---|---|
| 0 | Success |
| 1 | Internal error |
| 2 | Wrong use of the command |
| 3 | No answer from the device |
| 4 | The device refused the request |
| 5 | Refused by the command: read-only, or not confirmed. Nothing was sent |
| 6 | Partial result |
| 130, 143 | Interrupted |
