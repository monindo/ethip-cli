# Report a protocol anomaly

1. Run the command that fails with `--anomaly-reports`. Keep the line that starts with `EtherNet/IP anomaly report`.
2. Read the line. It holds no address, tag name or value. It names the product and its revision.
3. Open an issue and paste the line. A line that says `possible security issue` must go by e-mail instead, as the
   security policy tells.

A complete check of the device helps too: see [Check a real device](check-a-real-device.md). Its report holds the address,
the names and the values of the device. Send it by e-mail to `dev@monindo.com`. Never attach it to an issue.
