# Safety rules

EtherNet/IP has no authentication and no encryption. Any computer on the network can change a device. The guards of
`ethip` protect you from your own mistakes and from an agent that goes too far. They do not protect the device.

Each change passes these steps in order:

1. The read-only lock: `--read-only`, `ETHIP_READ_ONLY=1` or `read-only: true` in the site profile refuses it.
2. For an AI agent, only the writes that `mcp.writable` lists.
3. `--dry-run` shows the change and sends nothing.
4. The confirmation. Without a terminal, `--yes` is needed.
5. The request, then one line in the audit trail with the value before and the value sent.

An I/O connection and a `reset` pass the same steps. `serve` has its own guard: it refuses every write unless the item
is writable and the address of the client is in `writes.allow-from`. `sim` refuses every write unless `--allow-write`
names the address of the client. Because an address can be forged, keep `serve` and `sim` on a network that only
trusted devices can reach.
