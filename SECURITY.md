# Security policy

## Report a vulnerability

Send an e-mail to [dev@monindo.com](mailto:dev@monindo.com). Do not open a public issue for a vulnerability
that has no fix yet.

Include in your report:

1. The repository and the version (`ethip version`).
2. What an attacker can do, and what access the attacker needs.
3. The steps, a packet capture or a test that shows the problem.
4. The name to credit, if you want one.

Do not test on equipment or an installation that you do not own. Remove site data, such as addresses and tag names,
from captures.

One report is enough for ethip-cli and the EtherNet/IP libraries: the same team maintains them.

## What happens next

The maintainers reproduce the problem and find the affected versions. They publish a new version with the fix, and
describe the vulnerability in its release notes. Please keep the details private until then.

## Supported versions

The latest release receives security fixes.

## What is a vulnerability

Examples:

- A message from a device, or a file that the command reads, stops it, or uses memory, threads or time without a
  limit.
- A change reaches a device without the confirmation, or in read-only mode.
- A server of the command (`sim`, `serve` or `ui`) admits a client or accepts a write that it must refuse.
- The web explorer (`ui`) listens on an address that is not loopback, or answers a request for data or a change
  without the key of the session.
- Text from a device or a file controls the terminal, or runs in the shell.
- A change is not in the audit trail.
- An agent writes a tag that the `mcp.writable` list does not name.

EtherNet/IP has no authentication, no integrity protection and no encryption, and this command does not implement CIP
Security. Any host that reaches a device on port 44818 can talk to it. That a host on the network can read the
traffic, send a CIP service or forge an I/O datagram is a limit of the protocol, not a vulnerability of this program.
Put your devices in a separate network zone, with a firewall and no route from the office network or the Internet.

This program has no certification and claims no conformity to a security standard.

EtherNet/IP and CIP are trademarks of ODVA, Inc. This project is not affiliated with ODVA and claims no conformance.
