# Configuration

This page gives the settings, the environment variables and the files of `ethip`. The file of `serve` has its own page:
[The configuration of `serve`](serve-configuration.md).

## Order of the settings

For the site, `ethip` uses the first of these that is given:

1. the option `--site`;
2. the variable `ETHIP_SITE`;
3. the default site, which `ethip site use` sets and `ethip site use --none` removes.

An empty name, `--site=`, uses no site. With none of these, the page of `ethip ui` asks for the site.

For the broadcast address, the originator and the timeout, `ethip` uses the option, then the site profile, then the
default. The broadcast address and the originator have no default.

One read-only setting is sufficient to refuse each change: the option `--read-only`, the variable `ETHIP_READ_ONLY`,
or the key `read-only` of the site profile.

## Environment variables

| Variable | Effect |
|---|---|
| `ETHIP_SITE` | The site profile when `--site` is not given |
| `ETHIP_READ_ONLY` | `1`: refuse every change, with exit code 5 |
| `ETHIP_CONFIG_DIR` | The configuration directory, in place of the default |
| `ETHIP_STATE_DIR` | The state directory, in place of the default. The cache is then its subdirectory `cache` |
| `ETHIP_SHARED_ADDRESSES` | Addresses and networks, with commas between them, that more than one client can have, such as the address of a gateway or a proxy. An entry of `writes.allow-from`, `--metrics-allow-from` or `--allow-write` that holds one of them is an error. Not set or empty: no check. The container image [sets it](../how-to/run-serve-as-a-service.md#accept-writes-in-a-container) |
| `XDG_CONFIG_HOME`, `XDG_STATE_HOME`, `XDG_CACHE_HOME` | Linux only: the base directories. `ethip` ignores a relative path |

## Directories

| Directory | Linux | macOS | Windows |
|---|---|---|---|
| Configuration | `~/.config/ethip` | `~/Library/Application Support/ethip` | `%APPDATA%\ethip` |
| State | `~/.local/state/ethip` | `~/Library/Application Support/ethip/state` | `%LOCALAPPDATA%\ethip\state` |
| Cache | `~/.cache/ethip` | `~/Library/Caches/ethip` | `%LOCALAPPDATA%\ethip\cache` |

| File | Directory | Content |
|---|---|---|
| `sites/<name>.yaml` | Configuration | A site profile |
| `default-site` | Configuration | The name of the default site |
| `audit.jsonl`, `audit.1.jsonl` to `audit.5.jsonl` | State | The [audit trail](output.md#audit-trail) |
| `ui.json` | State | What the [page of `ui`](#memory-of-the-page) remembers |
| `mcp/` | State | The large results of the [MCP server](mcp.md) |

`ethip doctor` shows the directories of your computer.

## Site profile

`ethip site add` writes the profile, and `ethip site set` changes it. You can also edit the file. Each key is optional. An unknown key is an error.

```yaml
description: "Bottling hall, line 1 to 4"
broadcast: "192.0.2.255"
originator: "1234:1"
timeout: "2s"
read-only: false
devices:
  plc: "192.0.2.10/1,0"
mcp:
  writable:
    - "plc Setpoint"
```

| Key | Value |
|---|---|
| `description` | One line for you, 1 to 200 characters |
| `broadcast` | The broadcast address of the subnet, `ADDRESS` or `ADDRESS:PORT` |
| `originator` | Your ODVA vendor id and a serial number, `VENDOR:SERIAL` |
| `timeout` | The time to wait for an answer, 100ms to 60s |
| `read-only` | `true`: refuse every change. Default `false` |
| `devices.<alias>` | A device: `HOST`, `HOST:PORT` or a route such as `192.0.2.10/1,0` |
| `mcp.writable` | The tags that an agent can write, each as `DEVICE NAME`. See [MCP server](mcp.md#the-write-tool) |

The name of a site has 1 to 64 letters, digits, `.`, `_` or `-`. The first character is a letter or a digit.

A duration is a number and a unit: `ms`, `s`, `m`, `h` or `d`. A number without a unit is seconds.

## Memory of the page

The page of `ethip ui` writes `ui.json`. Only your user can read the file. You can delete it: the page then starts without
a memory.

| Key | Content |
|---|---|
| `schema` | `ethip-ui-memory/1` |
| `theme` | `light` or `dark` |
| `help` | `true` when the help panel is open |
| `live` | The interval of **Live**: `500ms`, `1s`, `2s`, `5s`, `10s`, `30s` or `1m` |
| `lastSite` | The site that was open last |
| `recent` | The last 8 sites, and devices without a site. Each one has `site`, `device`, `place` (the view and the tab) and `time` |

The file never holds a key, a password or a value of a device. A file that is not valid counts as empty, and the page says
so. The page uses `recent` only for the order of its list and for a button: it opens no device by itself.
