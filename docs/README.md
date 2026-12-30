# Documentation of ethip-cli

Start with [Read your first value](tutorials/read-your-first-value.md). Then use the how-to guides for a task, the
reference for exact names and defaults, and the explanation to understand the design.

## Tutorials

| Page | Content |
|---|---|
| [Read your first value](tutorials/read-your-first-value.md) | Start a simulated controller, find it, read a tag and write it |
| [Publish the value of a script](tutorials/publish-a-script-value.md) | Make a device whose tag comes from a script |

## How-to guides

| Page | Content |
|---|---|
| [Find devices](how-to/find-devices.md) | Discovery, identity, and the slot of a controller |
| [Read and write data](how-to/read-and-write.md) | Tags, PCCC addresses, attributes, and safe changes |
| [Work with tag lists](how-to/tag-lists.md) | Export, check, compare and simulate a tag list |
| [Run serve as a service](how-to/run-serve-as-a-service.md) | Writes, reload, metrics and containers |
| [Survey a site](how-to/survey-a-site.md) | Survey, snapshot, compare, simulate and check health |
| [Write a snapshot back](how-to/write-a-snapshot-back.md) | Give a device the earlier values of the tags that you name |
| [Undo a change](how-to/undo-a-change.md) | Audit trail and undo |
| [Receive and send I/O data](how-to/io-connections.md) | Class 1 connections |
| [Connect an AI agent with MCP](how-to/connect-an-ai-agent-with-mcp.md) | The MCP server and its write list |
| [Explore devices in a browser](how-to/explore-devices-in-a-browser.md) | Find devices, follow and write values, compare, check and simulate, on a page of this computer |
| [Check a real device](how-to/check-a-real-device.md) | `probe`, `probe-write` and their reports |
| [Report a protocol anomaly](how-to/report-a-protocol-anomaly.md) | Anomaly reports |
| [Open the page from the menu](how-to/open-the-page-from-the-menu.md) | Start the page without a terminal, on Windows, macOS and Linux |
| [Use a site profile](how-to/use-a-site-profile.md) | Keep the settings of a site in one file |
| [Install agent skills](how-to/install-agent-skills.md) | Install the agent skills |
| [Run a checkout plan](how-to/run-a-checkout-plan.md) | Check tags against expected values, with a report |

## Reference

| Page | Content |
|---|---|
| [Command reference](reference/commands.md) | Every command, its options and outputs, and the exit codes |
| [Configuration of serve](reference/serve-configuration.md) | Every key of the configuration file |
| [Checkout plan](reference/checkout-plan.md) | Every key of the file of `checkout` |
| [Configuration](reference/configuration.md) | Settings, environment variables, directories and site profiles |
| [Limits](reference/limits.md) | The limits of the commands and their defaults |
| [MCP server](reference/mcp.md) | The tools of the MCP server, their arguments and results |
| [Output](reference/output.md) | Formats, JSON documents, exit codes and the audit trail |

## Explanation

| Page | Content |
|---|---|
| [Safety rules](explanation/safety.md) | The steps that every change passes |

## Security

EtherNet/IP has no authentication and no encryption. Use `ethip` on a network that only trusted devices can reach.
A change command asks for confirmation before it sends. That protects you from a mistake, not from another computer
on the network.

## Maintenance

`reference/commands.md` and `reference/limits.md` are the output of `ethip describe --output md --page
commands|limits`. Do not edit them. The other pages describe the current code: update a page when a command, a default
or a behaviour that it describes changes. `DocsConsistencyTest` checks that every page is in this index and that its
links resolve.
