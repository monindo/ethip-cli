# Report a problem with a device

1. Run `ethip probe DEVICE --file probe.json`. It only reads.
2. Run the command that fails with `--anomaly-reports`. Keep the line that starts with `EtherNet/IP anomaly report`.
3. Read the file and the line. They hold no address, tag name or value. They name the product and its revision.
4. Open an issue and attach them. A line that says `possible security issue` must go by e-mail instead, as the
   security policy tells.
