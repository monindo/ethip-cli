# Documentation

## Tutorial

| Page | Content |
|---|---|
| [Read your first value](tutorials/first-value.md) | Start a simulated controller, find it, read a tag and write it |
| [Publish the value of a script](tutorials/publish-a-script-value.md) | Make a device whose tag comes from a script |

## How-to guides

| Page | Content |
|---|---|
| [Find devices](how-to/find-devices.md) | Discovery, identity, and the slot of a controller |
| [Read and write data](how-to/read-and-write.md) | Tags, PCCC addresses, attributes, and safe changes |
| [Work with tag lists](how-to/tag-lists.md) | Export, check, compare and simulate a tag list |
| [Serve your values as a device](how-to/serve-values.md) | Writes, reload, metrics and containers |
| [Survey a network and find changes](how-to/survey-and-compare.md) | Survey, snapshot, compare, simulate and check health |
| [Undo a change and run a checkout plan](how-to/change-and-undo.md) | Audit trail, undo and commissioning checks |
| [Receive and send I/O data](how-to/io-connections.md) | Class 1 connections |
| [Give the tools to an AI agent with MCP](how-to/use-mcp.md) | The MCP server and its write list |
| [Explore devices in a web browser](how-to/explore-in-a-browser.md) | The local web explorer |
| [Report a problem with a device](how-to/report-a-problem.md) | Probe and anomaly reports |
| [Use site profiles](how-to/site-profiles.md) | Keep the settings of a site in one file |
| [Give the skills to an AI agent](how-to/agent-skills.md) | Install the agent skills |

## Reference

| Page | Content |
|---|---|
| [Command reference](reference/commands.md) | Every command, its options and outputs, and the exit codes |
| [The configuration of `serve`](reference/serve-configuration.md) | Every key of the configuration file |

## Explanation

| Page | Content |
|---|---|
| [How `ethip` guards changes](explanation/safety-model.md) | The steps that every change passes |

## Security

EtherNet/IP has no authentication and no encryption. Use `ethip` on a network that only trusted devices can reach.
A change command asks for confirmation before it sends. That protects you from a mistake, not from another computer
on the network.
