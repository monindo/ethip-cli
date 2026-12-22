# Changelog

The changes in each released version of the `ethip` command, the most recent first. Each version also has a release
page on GitHub, with how to get the files and how to verify them.

The CLI has the version number of the EtherNet/IP libraries that it is released with. Until version 1.0, the commands,
their options and their outputs can change between versions.

This file records what each release gives to users, in the words of its release notes. Changes of internal records are
not listed here. For every command and option of the latest version, read the
[command reference](docs/reference/commands.md). To install the command, read the [README](README.md).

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
