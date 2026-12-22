# Give the tools to an AI agent with MCP

`ethip mcp` is a Model Context Protocol server on standard input and output. Configure your agent to start it:

```json
{ "mcpServers": { "ethip": { "command": "ethip", "args": ["--site", "lab", "mcp"] } } }
```

The tools only read: `discover`, `identify`, `list_tags`, `read`, `get_attribute`, `watch`, `survey`, `snapshot` and
`audit_health`.

## Let the agent write some tags

1. List the tags in the site profile, each as `DEVICE NAME`:

```yaml
devices: { plc: "192.0.2.10/1,0" }
mcp:
  writable: ["plc Setpoint", "plc FanBoost"]
```

2. Start the server with `--allow-write`. Add `--validate-each-write` so that the person confirms each write in the
   agent application.

```bash
ethip --site lab mcp --allow-write --validate-each-write
```

A write to a tag that is not in the list is refused and nothing is sent. Each write goes to the audit trail. Without
`--validate-each-write`, the list is the only check: keep it short.
