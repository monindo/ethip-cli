# Explore devices in a web browser

```bash
ethip ui --broadcast 192.0.2.255
```

The command prints an address that holds the key of the session. Open it in a browser of the same computer. Press
Ctrl+C to stop.

## What the page does

1. Press **Discover**, or type an address or an alias and press **Add**.
2. Select a device. The page shows its identity, its health findings and its tags.
3. Select **Live** to read the values again every 5 seconds. The page reads at most 100 values.
4. To write a tag, select it, type the value and press **Plan…**. Check the question, then press **Send**.

A plan is valid for 5 minutes, one time. When the value changes before you press **Send**, nothing is sent. Each write
goes to the audit trail, and `ethip undo` covers it.

To get a page that cannot write, add `--read-only`.

## Security

The page listens on a loopback address only. Do not share the address: it holds the key of the session.
