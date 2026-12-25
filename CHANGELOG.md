# Changelog

The changes in each released version of the `ethip` command, the most recent first. Each version also has a release
page on GitHub, with how to get the files and how to verify them.

The CLI has the version number of the EtherNet/IP libraries that it is released with. Until version 1.0, the commands,
their options and their outputs can change between versions.

This file records what each release gives to users, in the words of its release notes. Changes of internal records are
not listed here. For every command and option of the latest version, read the
[command reference](docs/reference/commands.md). To install the command, read the [README](README.md).

## 0.2.0 - 2026-12-25

- Security: `sim` refuses every write by default. To accept writes, name each client or network with `--allow-write`.
  Scripts that write to `sim` need this option.
- Security: `serve --metrics` on an address that is not loopback now needs `--metrics-allow-from`. Other clients get the
  status 403. This computer can always read the metrics.
- Security: a client that resets its connection at once no longer stops `serve` or `sim`.
- Security: in CSV output, a text that a spreadsheet could run as a formula gets a `'` in front. Numbers do not change.
- Security: the metrics address and `ui` disconnect a client that does not send its request in 10 seconds.
- Security: the command refuses JSON input that has a number with a very large exponent.
- Changed behaviour: `undo` writes back the last session, not only the last change. `--session` selects another session.
  A second `undo` does not go further back.
- Changed behaviour: `undo` skips a value that changed since, lists it and ends with exit code 6. Its JSON schema is now
  `ethip-cli/undo/2`.
- New: `checkout --junit` writes a JUnit XML report.
- New: `audit log` shows the session of each change, and `--session` selects one. `--last` is the new name of `--limit`,
  which still works.
- New: `describe` also gives the limits of the command. `--page limits` writes them as a Markdown page.
- Fix: a reload of `serve` loses no line of standard input. The last accepted writes are saved when the device stops.
- Fix: the timeout of a program of `serve` also applies when the program does not read its input. A program that writes
  many warnings no longer blocks.
- Fix: with a damaged state file, `serve` starts with the configured values.
- Fix: `mcp` answers when a command fails with an internal error, and `ui` shows the error.
- Container: the recipe pins its base image, and `container/smoke.sh` tests an image. The guide gives the options that
  restrict the container.
- Security: the container recipe uses Ubuntu 22.04, which CVE-2026-150246 does not affect. If you built an image with
  the recipe of 0.1.3, build it again.
- Documentation: new reference pages for the configuration, the output, the MCP server, the checkout plan and the
  limits. Some guides have a new file name.

## 0.1.3 - 2026-12-22

- First release of the `ethip` command.
- Devices: discovery, identity, chassis slots, network settings, attributes, assemblies, any CIP service and reset.
- Data: list, export and compare tags. Read, watch and write tags and PCCC addresses. Structures show their members by
  name.
- `serve` makes a device from a configuration file, with values from scripts, files, HTTP, standard input or
  generators. `sim` simulates a device from a tag list or a snapshot.
- Commissioning: survey a network, save and compare snapshots, check device health, run checkout plans and undo
  writes.
- `io` opens class 1 connections to receive input data or send output data.
- `mcp` gives the tools to an AI agent. It only reads, unless you allow writes to listed tags.
- `ui` is a web explorer that listens on this computer only. It writes a tag after you confirm.
- `probe` makes a read-only report of a device, to attach to an issue.
- Site profiles, shell completion, JSON output, fixed exit codes and agent skills.
- Security: a change to a device asks for confirmation and goes to an audit trail. `--read-only` refuses every change,
  and `--dry-run` sends none.
- Security: `serve` refuses a write unless the item is writable and the client address is allowed.
- Security: `serve` runs the programs that its configuration file names, without a shell. Protect this file.
- Security: `sim` lets any client write every tag. Use it on a test network only.
