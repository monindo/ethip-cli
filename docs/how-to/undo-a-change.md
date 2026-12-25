# Undo a change

`ethip` keeps the value before each change in its audit trail. `ethip undo` writes these values back.

## See what you changed

```bash
ethip audit log
```

The column SESSION identifies the run that made the change. To see the changes of one session, add `--session ID`. The
first characters of the identifier are sufficient.

## Undo the last session

1. See the writes. This command sends no change:

```bash
ethip --dry-run undo
```

2. Write the values back:

```bash
ethip undo
```

`undo` takes the last session that changed something and is not an undo.

## Undo another session

```bash
ethip undo --session 1a2b3c4d
```

## What `undo` does not write

- A value that changed after the session. `undo` does not replace it.
- A `reset`, a `service` or a PCCC string.
- A change that failed.

`undo` lists each change that it skips, with the reason. The exit code is then 6. Use the same `--site` as for the
changes.
