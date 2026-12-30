# MCP server

`ethip mcp` gives the tools of `ethip` to an AI agent with the Model Context Protocol (MCP). To set it up, see
[Connect an AI agent with MCP](../how-to/connect-an-ai-agent-with-mcp.md).

## Protocol

| Item | Value |
|---|---|
| Transport | Standard input and output: JSON-RPC 2.0, one message on each line, UTF-8, at most 1 MiB |
| Versions | `2026-07-28` and `2025-11-25` |
| Cancellation | `notifications/cancelled` stops the tool call that it names |
| End | The server stops when standard input closes |
| Messages for you | Standard error only |

The tools use the options `--site`, `--broadcast`, `--originator`, `--timeout` and `--anomaly-reports` of the server.
The agent cannot change them.

The server keeps the site that it has at its start: the site of `--site`, of `ETHIP_SITE`, or the default site. A later
`ethip site use` does not change the site of a server that runs. Start the server again to use another site.

## Read tools

| Tool | Command | Arguments |
|---|---|---|
| `discover` | `discover` | `wait` |
| `identify` | `identify` | `device`, `slot` |
| `list_tags` | `tags list` | `device`, `slot` |
| `read` | `read` | `device`, `names` (1 to 100), `slot`, `count` (1 to 1000) |
| `get_attribute` | `attr get` | `device`, `path`, `slot` |
| `watch` | `watch` | `device`, `names` (1 to 16), `duration` (1s to 300s), `count` (1 to 1000), `slot`, `poll` |
| `survey` | `survey` | `devices` (1 to 256). Without them, the server does a discovery |
| `snapshot` | `snapshot` | `device`, `slot` |
| `audit_health` | `audit health` | `device`, `slot` |

`watch` needs `duration` and `count`. These tools change no device.

## The write tool

| Tool | Command | Arguments |
|---|---|---|
| `write` | `write` | `device`, `name`, `values` (1 to 100) |

The server gives this tool only with `--allow-write`. The site profile must have an `mcp.writable` list. The server does
not start with a read-only setting, `--yes` or `--dry-run`.

An entry of the list is `DEVICE NAME`. The agent must give the device as the list writes it. The server refuses any
other write and sends nothing. Each write goes to the [audit trail](output.md#audit-trail).

With `--validate-each-write`, the person confirms each write in the agent application. An application that cannot ask
cannot write.

| Version | Time for the answer |
|---|---|
| `2025-11-25` | 5 minutes |
| `2026-07-28` | 10 minutes, for at most 16 questions at the same time |

## Results

| Case | Result |
|---|---|
| Exit code 0 | The JSON document of the command |
| Exit code 6 with a document | The document, and a text with the messages |
| Another exit code | An error with the exit code and the messages |
| A result of more than 256 KiB | A document `ethip-cli/mcp-file/1` with the path of a file that holds the result |
| `watch` | A document `ethip-cli/mcp-watch/1` with the values |

The server keeps the 20 newest files. It runs one tool call at a time. At most 16 calls run or wait.
