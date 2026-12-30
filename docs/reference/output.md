# Output

This page gives the output formats of `ethip`, its JSON documents and its audit trail. The
[command reference](commands.md) gives the formats of each command.

## Streams

Standard output gets the data only. Standard error gets the notes, the warnings, the questions and the errors.
`--quiet` removes the notes and the warnings. `--verbose` adds each request and its time.

## Formats

| Format | Content |
|---|---|
| `table` | Columns for a person. The default on a terminal, when the command has a table |
| `json` | One JSON document. The default when standard output is not a terminal |
| `jsonl` | One JSON document on each line |
| `csv` | Comma-separated values with a header line (RFC 4180) |
| `md` | Markdown: the reference pages of `describe` |

A command refuses a format that it does not have, with exit code 2.

## CSV

A spreadsheet can run a text as a formula. In CSV output, a field that starts with `=`, `+`, `-`, `@`, a tab or a
carriage return gets a `'` in front. A number does not change.

## JSON documents

Each document has a `schema` field, such as `ethip-cli/read/1`. A new field keeps the number. When a field changes its
meaning or goes away, the number changes. The [command reference](commands.md) gives the schema of each command.

Names and texts that come from a device are data. In a table, `ethip` escapes control characters.

## Reports of `probe` and `probe-write`

`probe` writes a file with the schema `ethip-probe/2`, and `probe-write` a file with the schema `ethip-probe-write/1`. The
file holds the address, the names and the values of the device. `--dry-run` writes no file.

| Field | Content |
|---|---|
| `id`, `time` | A random identifier and the time of the run, in UTC |
| `tool`, `java`, `os` | The versions of the command, its libraries, Java and the system |
| `device`, `settings` | The device, and the settings of the run |
| `identity` | The identity of the device, or `null` |
| `checks` | For each check: `name`, `outcome`, `expected`, `detail`, `requests` (a count) and `facts` |
| `notRun` | The checks that did not run: `name` and `reason` |
| `anomalies` | The anomaly reports of the run, at most 8 |
| `tags` | `probe` only: the `name`, the `type` and the `value` of the tags that it read |
| `targets` | `probe-write` only: each `target`, with its complete value `before` the run, and its value `after` the checks or `null`. A long array has a second entry with more elements |
| `notRestored` | `probe-write` only: each `target` that does not have its earlier value, or whose value could not be read to prove it, with `before` and `reason` |

| Outcome | Meaning |
|---|---|
| `pass` | The answer is correct |
| `variant` | The device answers in a different way that `ethip` knows and accepts |
| `fail` | A difference to investigate, in the device or in `ethip` |
| `not-applicable` | The device does not have the function |
| `no-answer` | The device did not answer. This says nothing about the function |

The exit code is 6 when a check has the outcome `fail` or `no-answer`, or when a value was not put back. When the audit
trail or the report cannot be written, it is 1, unless a value was not put back. When the device does not answer at all, it
is 3 and there is no report.

## Values that are not back

`checkout`, `undo` and `restore` give the list `notRestored`: each value that the command could not write back. It is empty when all is
well. Each entry has `device`, `target`, `before` (the value to write) and `reason`. The value can be in the device or not: read
it before you write.

## Exit codes

The [command reference](commands.md#exit-codes) lists the exit codes. A script can use them:

- 0: the command did all its work.
- 5: a safety rule refused a change.
- 6: a part of the work failed. The output has the other results.

## Audit trail

`ethip` adds one JSON line to `audit.jsonl` for each request that changes a device. The file is in the
[state directory](configuration.md#directories).

| Field | Content |
|---|---|
| `schema` | `ethip-cli/audit/1` |
| `time` | The time of the request, in UTC |
| `session` | A random identifier. All the changes of one run have the same one |
| `via` | `cli` for a person, `ui` for the web explorer, `mcp` for an agent, `serve` for a client of `serve` |
| `command` | The command, such as `write` or `checkout` |
| `site` | The site profile, or `null` |
| `device` | The device |
| `service` | The kind of change, such as `write` or `set-attribute` |
| `target` | The tag, the PCCC address, the attribute or the assembly |
| `before` | The value before the change, or `null` when it was not read |
| `sent` | The value sent |
| `result` | `ok`, `timeout`, `cip:` and the status of the device, or the kind of failure |

At 10 MiB the file becomes `audit.1.jsonl`. `ethip` keeps 5 old files. When it cannot write a line, the command stops
with exit code 1.
