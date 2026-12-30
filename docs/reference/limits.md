# Limits

This page lists the limits of `ethip` and their defaults. A command that reaches a limit says so: it
does not cut a result without a message. Where a range is given, an option can change the limit.
`ethip describe` gives the same table in JSON. `ethip describe --output md --page limits` writes this
page.

| Item | Default | Range |
|---|---|---|
| `--timeout` (time to wait for an answer) | 3s | 100ms to 60s |
| `discover --wait` | 3s | up to 60s |
| slots of one `chassis` | 17 | 1 to 256 |
| names of one `read` or `watch` | 200 | fixed |
| `watch --poll` | 1s | 100ms or more |
| values of one `write` | 500 | fixed |
| `io --rpi` | 100ms | 1ms to 10s |
| `io --duration` | 10s | up to 1h |
| steps of one checkout plan | 500 | fixed |
| `within` of a checkout step | 0s | up to 60s |
| elements of one tag of `sim` | 10000 | fixed |
| size of a site profile, a tag list or a snapshot | 4 MiB | fixed |
| tasks that wait or run at the same time in the page of `ui` | 32 | fixed |
| tasks of the page of `ui` that run until they are stopped | 8 | 12h each, 24h for `sim` and `serve` |
| time to confirm a change in the page of `ui` | 5m | fixed |
| time without an open page before `ui --idle` stops it | no limit | 10s to 30d |
| time that a change of site waits for the tasks that it stops | 10s | fixed |
| last sites and devices that the page of `ui` remembers | 8 | fixed |
| size of the memory of the page, `ui.json` | 1 MiB | fixed |
| description of a site profile |  | 1 to 200 characters |
| files that one session of `ui` takes from the browser | 32 | fixed |
| size of one of these files | 4 MiB | fixed |
| size of a checkout plan or a `serve` configuration | 1 MiB | fixed |
| names of each option of one `probe` | 20 | fixed |
| names of one `probe-write` | 20 | fixed |
| text of a value that `probe-write` changes | 20000 characters | fixed |
| audit trail | 10 MiB, 5 old files | fixed |
| tags and assemblies of one `serve` configuration | 1000 | fixed |
| `serve` source `every` | 10s | 1s or more |
| `serve` `exec`, `http` and `on-write` timeout | 5s | up to 50s |
| programs of `serve` for writes at the same time | 4 | fixed |
| output of a `serve` source | 64 KiB | fixed |
| addresses of one `--allow-write` or `--metrics-allow-from` | 32 | fixed |
| `mcp`: names of one `read`, seconds and polls of one `watch` | 100, 300 and 1000 | fixed |
| `mcp`: size of a result before it goes to a file | 256 KiB | fixed |
