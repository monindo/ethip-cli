# Command reference

This page lists every command of `ethip`, its options and its output formats, and the exit codes.
`ethip describe` gives the same content in JSON, for programs and agents.
`ethip describe --output md` writes this page.

## `ethip`

Find, read and write EtherNet/IP devices and tags, be a device, simulate a controller, and work with AI agents.

```text
ethip [--help] [--version] [GLOBAL OPTIONS] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-o`, `--output` | `FORMAT`: `table`, `json`, `jsonl`, `csv`, `md` | Output format: table, json, jsonl, csv or md, as the command allows. Default: table on a terminal when the command has a table, else json. Global: it applies to every command. |
| `--site` | `NAME` | The site profile to use. Default: the ETHIP_SITE environment variable, else the site of 'ethip site use'. An empty value, --site=, uses no site. Global: it applies to every command. |
| `--broadcast` | `ADDRESS[:PORT]` | The broadcast address of the subnet, for discovery. No default: without it and without a site profile, discovery stops with exit code 2. Global: it applies to every command. |
| `--originator` | `VENDOR:SERIAL` | Your ODVA vendor id and a serial number unique for it. Needed for PCCC, class 3 and I/O connections. No default. Global: it applies to every command. |
| `--timeout` | `DURATION` | The time to wait for an answer, 100ms to 60s. Default: the library default, or the timeout of the site profile. Global: it applies to every command. |
| `--yes` |  | Confirm the change without a question. Needed to change a device when no terminal can ask. Global: it applies to every command. |
| `--dry-run` |  | Show the requests that would change a device and the values before; send no change. Global: it applies to every command. |
| `--read-only` |  | Refuse every change, with exit code 5. Also ETHIP_READ_ONLY=1, or read-only: true in the site profile. Global: it applies to every command. |
| `--anomaly-reports` |  | Write a report of each protocol anomaly of a device on standard error, as one line. Global: it applies to every command. |
| `--verbose` |  | Write each request and its time on standard error. Global: it applies to every command. |
| `--quiet` |  | Write the data only: no notes and no warnings on standard error. Errors stay. Global: it applies to every command. |
| `-h`, `--help` |  | Show this help message and exit. |
| `-V`, `--version` |  | Print version information and exit. |

## `ethip assembly`

Get and set the data of an assembly instance.

```text
ethip assembly [--help] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip assembly get`

Get the data of an assembly instance.

```text
ethip assembly get [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE INSTANCE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/assembly-get/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `INSTANCE` | The instance number. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip assembly set`

Set the data of an assembly instance. It asks for confirmation.

```text
ethip assembly set [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE INSTANCE OCTETS
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/assembly-set/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `INSTANCE` | The instance number. |
| `OCTETS` | Hexadecimal text. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip attr`

Get and set the attributes of CIP objects.

```text
ethip attr [--help] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip attr get`

Get one attribute, for example identity/1/7.

```text
ethip attr get [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE PATH
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/attr-get/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `PATH` | class/instance/attribute; a class is a name or a number. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip attr list`

Get all attributes of an instance (Get_Attributes_All), as octets.

```text
ethip attr list [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE PATH
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/attr-list/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `PATH` | class/instance. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip attr set`

Set one attribute. It asks for confirmation.

```text
ethip attr set [--help] [--slot=N] [--hex=OCTETS] [--type=TYPE] [GLOBAL OPTIONS] DEVICE PATH [VALUE]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/attr-set/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `PATH` | class/instance/attribute. |
| `VALUE` (optional) | A value of --type. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--hex` | `OCTETS` | The octets to set, in place of VALUE. |
| `--type` | `TYPE` | The data type of VALUE, for example UINT. |

## `ethip audit`

Show the record of changes, or check the health of a device.

```text
ethip audit [--help] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip audit health`

Check the status word, the link and the network settings of a device. It only reads.

```text
ethip audit health [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/audit-health/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip audit log`

Show the changes that ethip sent or accepted on this computer.

```text
ethip audit log [--help] [--session=ID] [--limit=N] [GLOBAL OPTIONS]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/audit-log/1`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--session` | `ID` | The changes of one session. |
| `--last`, `--limit` | `N` | The last N lines. Default: 20. --limit is the earlier name. Default: `20`. |

## `ethip chassis`

Read the identity of the module in each slot of a chassis, through its communication module.

```text
ethip chassis [--help] [--slots=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/chassis/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | The communication module: host[:port] or an alias. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slots` | `N` | The number of slots to try, from slot 0. Default: `17`. |

## `ethip checkout`

Run the steps of a checkout plan: read and compare, or write, check and write the earlier value back.

```text
ethip checkout [--help] [--report=FILE] [--junit=FILE] [GLOBAL OPTIONS] PLAN
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/checkout/1`.

| Parameter | Description |
|---|---|
| `PLAN` | The plan file, YAML. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--report` | `FILE` | Also write a Markdown report. |
| `--junit` | `FILE` | Write a JUnit XML report to this file. |

## `ethip completion`

Print the completion script of a shell: bash, zsh, fish or powershell. The script completes the commands, the options, the site names and the device aliases of the site; it never reads the network. Load it in bash with: source <(ethip completion bash).

```text
ethip completion [--help] [GLOBAL OPTIONS] SHELL
```

Output formats: `table`.

| Parameter | Description |
|---|---|
| `SHELL` | The shell: bash, zsh, fish or powershell. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip describe`

Describe every command, its options and outputs, the exit codes and the limits: in JSON for programs and agents, or as the Markdown reference pages.

```text
ethip describe [--help] [--page=PAGE] [GLOBAL OPTIONS]
```

Output formats: `json`, `md`. JSON schema: `ethip-cli/describe/1`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--page` | `PAGE` | With --output md: the page to write: commands (the command reference) or limits. Default: commands. Default: `commands`. |

## `ethip diff`

Compare two snapshots, or a snapshot with a device.

```text
ethip diff [--help] [--live] [--slot=N] [GLOBAL OPTIONS] SNAPSHOT OTHER
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/diff/1`.

| Parameter | Description |
|---|---|
| `SNAPSHOT` | The first snapshot file. |
| `OTHER` | The second file, or a device with --live. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--live` |  | The second argument is a device. |
| `--slot` | `N` | With --live: the slot of the controller. |

## `ethip discover`

Find the devices of a subnet with ListIdentity. Needs --broadcast or a site profile.

```text
ethip discover [--help] [--wait=DURATION] [GLOBAL OPTIONS]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/discover/1`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--wait` | `DURATION` | How long to collect answers, at most 60s. Default: 3s. |

## `ethip doctor`

Check the settings of this computer: the directories, the site profile, the originator, the broadcast address and discovery.

```text
ethip doctor [--help] [GLOBAL OPTIONS]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/doctor/1`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip identify`

Show the identity of a device: vendor, type, product code, revision, serial number and name.

```text
ethip identify [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/identify/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip io`

Open a class 1 I/O connection: receive the input data, or also send output data.

```text
ethip io [--help] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip io listen`

Receive the input data of a device. It sends heartbeats only, but it uses a connection of the device, so it asks for confirmation.

```text
ethip io listen [--help] [--slot=N] --input=POINT:SIZE [--rpi=DURATION] [--duration=DURATION] [--config=N] --heartbeat=POINT [--listen-only] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/io-listen/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--input` | `POINT:SIZE` | The connection point and the octets of the data that the device sends, for example 100:32. |
| `--rpi` | `DURATION` | The packet interval, 1ms to 10s. Default: 100ms. Default: `100ms`. |
| `--duration` | `DURATION` | How long, at most 1h. Default: 10s. Default: `10s`. |
| `--config` | `N` | The configuration assembly instance. |
| `--heartbeat` | `POINT` | The heartbeat connection point of the device, for input only connections. |
| `--listen-only` |  | Join a multicast connection that another originator owns. |

## `ethip io run`

Own the outputs of a device: send output data and receive input data. Without --run the device gets the data in idle and does not apply it.

```text
ethip io run [--help] [--slot=N] --input=POINT:SIZE [--rpi=DURATION] [--duration=DURATION] [--config=N] --outputs=POINT:SIZE [--data=OCTETS] [--run] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/io-run/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--input` | `POINT:SIZE` | The connection point and the octets of the data that the device sends, for example 100:32. |
| `--rpi` | `DURATION` | The packet interval, 1ms to 10s. Default: 100ms. Default: `100ms`. |
| `--duration` | `DURATION` | How long, at most 1h. Default: 10s. Default: `10s`. |
| `--config` | `N` | The configuration assembly instance. |
| `--outputs` | `POINT:SIZE` | The connection point and the octets of the data to send. |
| `--data` | `OCTETS` | The output data, hexadecimal. Default: zeros. |
| `--run` |  | Send in run mode: the device applies the outputs. |

## `ethip mcp`

Serve the tools of the CLI to an AI agent with the Model Context Protocol (MCP), on standard input and output. The tools are read-only, unless --allow-write is given. Stops when standard input closes.

```text
ethip mcp [--help] [--allow-write] [--validate-each-write] [GLOBAL OPTIONS]
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--allow-write` |  | Also serve the tool write. It changes only the tags that the mcp.writable list of the site profile names. Needs a site profile that is not read-only. |
| `--validate-each-write` |  | With --allow-write: the person confirms each write in the agent's application (MCP elicitation) before it is sent. A client that cannot ask cannot write. |

## `ethip network`

Show the network settings of a device, from its TCP/IP Interface and Ethernet Link objects.

```text
ethip network [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/network/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip objects`

List the object classes of a device, from its Message Router. Many devices do not give this list.

```text
ethip objects [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/objects/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip pccc`

Read and write the data files of SLC 500, MicroLogix and PLC-5 controllers. Needs your originator identity.

```text
ethip pccc [--help] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip pccc read`

Read tags (Counter, Program:Main.Speed[2]), PCCC addresses (N7:0) or CIP paths (identity/1/7). Without an attribute, a path gives all attributes.

```text
ethip pccc read [--help] [--slot=N] [--count=N] [GLOBAL OPTIONS] DEVICE NAME...
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/pccc-read/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `NAME` | The data names. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--count` | `N` | The number of elements of each tag or PCCC address. Default: `1`. |

## `ethip pccc write`

Write a tag or a PCCC address. The data type comes from the value read before; --type gives it. It asks for confirmation.

```text
ethip pccc write [--help] [--slot=N] [--type=TYPE] [GLOBAL OPTIONS] DEVICE NAME VALUE...
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/pccc-write/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `NAME` | A tag or a PCCC address. |
| `VALUE` | The values, one for each element. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--type` | `TYPE` | The data type, for example DINT or REAL. |

## `ethip ping`

Measure the time of an identity read of a device.

```text
ethip ping [--help] [--slot=N] [--count=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/ping/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--count` | `N` | The number of reads, 1 to 100. Default: `4`. |

## `ethip probe`

Check one device and write a report. It changes no value and no configuration. It opens connections for a short time and closes them. Use it on a test bench, not on an installation in production. The report holds the address, the names and the values of the device. The command sends it to nobody.

```text
ethip probe [--help] [--slot=N] [--tag=NAME] [--pccc=ADDRESS] [--io=TYPE:HEARTBEAT:INPUT:SIZE[:CONFIG]] [--rpi=DURATION] [--no-connections] [--file=FILE] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/probe/2`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--tag` | `NAME` | A tag to read, also when the device gives no tag list. Can be repeated. |
| `--pccc` | `ADDRESS` | A data file address of an SLC 500, MicroLogix or PLC-5 to read, for example N7:0 or ST9:0. Needs --originator. Can be repeated. |
| `--io` | `TYPE:HEARTBEAT:INPUT:SIZE[:CONFIG]` | Receive I/O data for 3 seconds. TYPE is input-only or listen-only; then the heartbeat point, the input point and its octets, for example input-only:152:100:32. Some devices also need the configuration assembly instance, as a fifth part. It sends no output data and no configuration data. Some devices stop the data of the owner when a listen-only connection closes: do not use listen-only on a device that controls equipment. It asks for confirmation, and --read-only refuses it. Needs --originator. Can be repeated. |
| `--rpi` | `DURATION` | With --io: the packet interval, 1ms to 10s. For listen-only, give the interval of the connection that owns the data. Default: 100ms. Default: `100ms`. |
| `--no-connections` |  | Open no connection: leave out the class 3 and I/O checks. |
| `--file` | `FILE` | The file of the report. Default: probe-<date>-<id>.json in the working directory. |

## `ethip probe-write`

Check the writes of one device and write a report. For a test bench only: each value that you name changes for a moment, then the command puts the earlier value back. Choose data that moves no equipment. Without a name, it lists tags and writes nothing. --outputs and --reset disturb the device, and the command cannot take them back. The report holds the address, the names and the values of the device. The command sends it to nobody.

```text
ethip probe-write [--help] [--slot=N] [--tag=NAME] [--pccc=ADDRESS] [--plc5=ADDRESS] [--attribute=PATH] [--file=FILE] [--outputs=POINT:SIZE] [--input=POINT:SIZE] [--config=N] [--data=OCTETS] [--reset] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/probe-write/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--tag` | `NAME` | A tag to write. Can be repeated. |
| `--pccc` | `ADDRESS` | A data file address of an SLC 500 or MicroLogix to write, for example N7:0. Needs --originator. Can be repeated. |
| `--plc5` | `ADDRESS` | A data file address of a PLC-5 to write. Needs --originator. Can be repeated. |
| `--attribute` | `PATH` | An attribute, class/instance/attribute. The command writes the octets that it has now: the value does not change. Can be repeated. |
| `--file` | `FILE` | The file of the report. Default: probe-write-<date>-<id>.json in the working directory. |
| `--outputs` | `POINT:SIZE` | Own the outputs of the device for some seconds: the connection point and the octets of the outputs, for example 150:32. The device gets zeros in idle. Needs --input and --originator. |
| `--input` | `POINT:SIZE` | With --outputs: the connection point and the octets of the data that the device sends, for example 100:32. |
| `--config` | `N` | With --outputs: the configuration assembly instance. The command sends no configuration data. |
| `--data` | `OCTETS` | With --outputs: also send these octets in run, hexadecimal. The device applies them: equipment can move. |
| `--reset` |  | Restart the device at the end (Reset service, type 0), and wait until it answers again. The process that it controls stops. |

## `ethip programs`

List the programs of a Logix controller.

```text
ethip programs [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/programs/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip read`

Read tags (Counter, Program:Main.Speed[2]), PCCC addresses (N7:0) or CIP paths (identity/1/7). Without an attribute, a path gives all attributes.

```text
ethip read [--help] [--slot=N] [--count=N] [GLOBAL OPTIONS] DEVICE NAME...
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/read/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `NAME` | The data names. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--count` | `N` | The number of elements of each tag or PCCC address. Default: `1`. |

## `ethip reset`

Reset a device (Reset service of its Identity object). The device can stop controlling its process. It asks for confirmation.

```text
ethip reset [--help] [--slot=N] [--type=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/reset/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--type` | `N` | 0: power cycle; 1: factory defaults; 2: factory defaults, keep the network settings. |

## `ethip restore`

Write values of a snapshot back to the device that it was taken from: only the tags that you name, and only those with another value now. It asks for confirmation.

```text
ethip restore [--help] [--slot=N] [--other-device] [GLOBAL OPTIONS] DEVICE SNAPSHOT NAME...
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/restore/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `SNAPSHOT` | The snapshot file. |
| `NAME` | The tags to write back, at most 200. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--other-device` |  | Also write to a device with another identity, for example after the replacement of a controller. |

## `ethip serve`

Be a device with the tags and assemblies of a configuration file, their values from scripts, files, HTTP, standard input or generators.

```text
ethip serve [--help] [--check] [--watch-config] [--metrics=ADDRESS:PORT] [--metrics-allow-from=ADDRESS] [--duration=DURATION] [GLOBAL OPTIONS] FILE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/serve/1`.

| Parameter | Description |
|---|---|
| `FILE` | The configuration file, YAML. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--check` |  | Check the file and run each source once; open no socket. |
| `--watch-config` |  | Reload the file when it changes. SIGHUP also reloads. |
| `--metrics` | `ADDRESS:PORT` | Serve metrics on this address, without authentication. |
| `--metrics-allow-from` | `ADDRESS` | A client address or network, such as 192.0.2.0/24, that may read the metrics; repeat it, at most 32 times. Needed when --metrics is not a loopback address. This computer may always read them. |
| `--duration` | `DURATION` | Stop after this time. Without it: until Ctrl+C. |

## `ethip service`

Send any CIP service to a path. A service that is not a known read asks for confirmation.

```text
ethip service [--help] [--slot=N] [--data=OCTETS] [GLOBAL OPTIONS] DEVICE SERVICE PATH
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/service/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `SERVICE` | The service code, 0 to 0x7F. |
| `PATH` | class/instance[/attribute]. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--data` | `OCTETS` | The request data, in hexadecimal text. |

## `ethip sim`

Simulate a device that holds the tags of a tag list, with value 0. Writes are refused unless --allow-write names the client; then every tag is writable. Use it for tests, never as a real controller.

```text
ethip sim [--help] [--tags=FILE] [--from=SNAPSHOT] --bind=ADDRESS [--allow-write=ADDRESS] [--name=NAME] [--accept-extra-data] [--duration=DURATION] [GLOBAL OPTIONS]
```

Output formats: `table`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--tags` | `FILE` | A tag list, CSV or JSON. |
| `--from` | `SNAPSHOT` | A snapshot: its tags and their values. Give --tags or --from. |
| `--bind` | `ADDRESS` | The address to listen on, host[:port], for example 127.0.0.1:44818. |
| `--allow-write` | `ADDRESS` | A client address or network, such as 192.0.2.0/24, that may write every tag; repeat it, at most 32 times. Default: every write is refused. |
| `--name` | `NAME` | The product name. Default: `ethip-sim`. |
| `--accept-extra-data` |  | Accept a tag write that holds more octets than its values declare, and ignore the rest. Some clients send such writes. Default: refuse them. |
| `--duration` | `DURATION` | Stop after this time. Without it: until Ctrl+C. |

## `ethip site`

Add, list, show, change, choose and remove site profiles.

```text
ethip site [--help] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip site add`

Add or replace a site profile, from --broadcast, --originator, --timeout, --read-only and --device.

```text
ethip site add [--help] [--device=ALIAS=DEVICE] [--description=TEXT] [GLOBAL OPTIONS] NAME
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/site-add/1`.

| Parameter | Description |
|---|---|
| `NAME` | The name of the site. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--device` | `ALIAS=DEVICE` | A device alias; repeat the option. |
| `--description` | `TEXT` | One line about the site, at most 200 characters. |

## `ethip site list`

List the site profiles.

```text
ethip site list [--help] [GLOBAL OPTIONS]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/site-list/1`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip site remove`

Remove a site profile.

```text
ethip site remove [--help] [GLOBAL OPTIONS] NAME
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/site-remove/1`.

| Parameter | Description |
|---|---|
| `NAME` | The name of the site. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip site set`

Change settings of a site profile, from --broadcast, --originator, --timeout, --read-only and the options below. The other settings and the comments of the file stay.

```text
ethip site set [--help] [--device=ALIAS=DEVICE] [--remove-device=ALIAS] [--description=TEXT] [--unset=SETTING] [GLOBAL OPTIONS] NAME
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/site-set/1`.

| Parameter | Description |
|---|---|
| `NAME` | The name of the site. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--device` | `ALIAS=DEVICE` | Add or replace a device alias; repeat the option. |
| `--remove-device` | `ALIAS` | Remove a device alias; repeat the option. |
| `--description` | `TEXT` | One line about the site, at most 200 characters. |
| `--unset` | `SETTING` | Remove a setting: broadcast, originator, timeout, description or read-only; repeat the option. |

## `ethip site show`

Show a site profile.

```text
ethip site show [--help] [GLOBAL OPTIONS] [NAME]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/site-show/1`.

| Parameter | Description |
|---|---|
| `NAME` (optional) | Default: the site of the run. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip site use`

Choose the default site, or have none.

```text
ethip site use [--help] [--none] [GLOBAL OPTIONS] [NAME]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/site-use/1`.

| Parameter | Description |
|---|---|
| `NAME` (optional) | The name of the site. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--none` |  | Have no default site: each command then needs --site or ETHIP_SITE to use a site. |

## `ethip skills`

List, show, install, update and remove the agent skills of ethip: instructions that teach an AI agent to use this command safely.

```text
ethip skills [--help] [COMMAND]
```

Output formats: `table`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip skills install`

Install skills in the skills directory of an agent. A file that you changed, or that ethip did not install, is kept unless --force is given. --dry-run shows the files and writes nothing.

```text
ethip skills install [--help] [--agent=AGENT] [--scope=SCOPE] [--dir=DIR] [--force] [GLOBAL OPTIONS] [SKILL...]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/skills/1`.

| Parameter | Description |
|---|---|
| `SKILL` (optional) | The skills to install. Default: all. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--agent` | `AGENT` | The agent: claude (.claude/skills), generic (.agents/skills, read by several other agents) or auto (the agents found in the project or the home directory). Default: auto. |
| `--scope` | `SCOPE` | project (the Git repository of the working directory, else the working directory) or user (the home directory). Default: project. |
| `--dir` | `DIR` | A skills directory, used in place of --agent and --scope. |
| `--force` |  | Also replace or delete the files that you changed, and the files that ethip did not install. |

## `ethip skills list`

List the skills of this version of ethip, the agents and their skills directories, and the skills already installed in the project and the home directory.

```text
ethip skills list [--help] [GLOBAL OPTIONS]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/skills-list/1`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip skills remove`

Remove the skills that ethip installed. A file that you changed is kept unless --force is given; other files are never touched. --dry-run shows the files and deletes nothing.

```text
ethip skills remove [--help] [--agent=AGENT] [--scope=SCOPE] [--dir=DIR] [--force] [GLOBAL OPTIONS] [SKILL...]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/skills/1`.

| Parameter | Description |
|---|---|
| `SKILL` (optional) | The skills to remove. Default: the skills installed. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--agent` | `AGENT` | The agent: claude (.claude/skills), generic (.agents/skills, read by several other agents) or auto (the agents found in the project or the home directory). Default: auto. |
| `--scope` | `SCOPE` | project (the Git repository of the working directory, else the working directory) or user (the home directory). Default: project. |
| `--dir` | `DIR` | A skills directory, used in place of --agent and --scope. |
| `--force` |  | Also replace or delete the files that you changed, and the files that ethip did not install. |

## `ethip skills show`

Print a file of a skill: its SKILL.md, or another file of the skill.

```text
ethip skills show [--help] [GLOBAL OPTIONS] SKILL [FILE]
```

Output formats: `table`.

| Parameter | Description |
|---|---|
| `SKILL` | The skill, such as ethip-cli. |
| `FILE` (optional) | A file of the skill, such as references/objects.md. Default: SKILL.md. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip skills update`

Update the skills that ethip installed to this version. A file that you changed is kept unless --force is given. --dry-run shows the files and writes nothing.

```text
ethip skills update [--help] [--agent=AGENT] [--scope=SCOPE] [--dir=DIR] [--force] [GLOBAL OPTIONS] [SKILL...]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/skills/1`.

| Parameter | Description |
|---|---|
| `SKILL` (optional) | The skills to update. Default: the skills installed. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--agent` | `AGENT` | The agent: claude (.claude/skills), generic (.agents/skills, read by several other agents) or auto (the agents found in the project or the home directory). Default: auto. |
| `--scope` | `SCOPE` | project (the Git repository of the working directory, else the working directory) or user (the home directory). Default: project. |
| `--dir` | `DIR` | A skills directory, used in place of --agent and --scope. |
| `--force` |  | Also replace or delete the files that you changed, and the files that ethip did not install. |

## `ethip snapshot`

Save the identity and the tag values of a device. It only reads. Arrays a structure has the values of its members. Arrays are listed without values.

```text
ethip snapshot [--help] [--slot=N] [--file=FILE] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/snapshot/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--file` | `FILE` | The JSON file to write. Without it: standard output. |

## `ethip survey`

Read the identity, the network settings and the tags of each device of a subnet, or of the devices given. It only reads.

```text
ethip survey [--help] [--snapshots=DIR] [GLOBAL OPTIONS] [DEVICE]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/survey/1`.

| Parameter | Description |
|---|---|
| `DEVICE` (optional) | The devices. Without them: discovery. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--snapshots` | `DIR` | Write one snapshot file for each device into this directory. |

## `ethip tags`

List, export, check and compare the tags of a Logix controller.

```text
ethip tags [--help] COMMAND
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip tags check`

Check a tag list file.

```text
ethip tags check [--help] [GLOBAL OPTIONS] FILE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/tags-check/1`.

| Parameter | Description |
|---|---|
| `FILE` | The CSV or JSON file. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip tags diff`

Compare two tag list files, or a file with the tags of a device.

```text
ethip tags diff [--help] [--live] [--slot=N] [GLOBAL OPTIONS] FILE OTHER
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/tags-diff/1`.

| Parameter | Description |
|---|---|
| `FILE` | The first file. |
| `OTHER` | The second file, or a device with --live. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--live` |  | The second argument is a device. |
| `--slot` | `N` | With --live: the slot of the controller. |

## `ethip tags export`

Write the tags of a controller to a CSV or JSON file.

```text
ethip tags export [--help] [--slot=N] --file=FILE [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/tags-export/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--file` | `FILE` | The file to write; JSON when its name ends with .json, else CSV. |

## `ethip tags list`

List the tags of the controller and of its programs.

```text
ethip tags list [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/tags-list/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip template`

Show the members of a structure template of a Logix controller.

```text
ethip template [--help] [--slot=N] [GLOBAL OPTIONS] DEVICE ID
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/template/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `ID` | The template id, or the name of a structure tag of the controller. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |

## `ethip ui`

Work with devices in a web browser on this computer: every command of ethip has its place in the page, and each change asks for a confirmation there. Listens on a loopback address only. Runs until Ctrl+C or until Quit in the page.

```text
ethip ui [--help] [--listen=ADDRESS:PORT] [--duration=DURATION] [--idle=DURATION] [--open] [--serve-config=FILE] [GLOBAL OPTIONS]
```

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--listen` | `ADDRESS:PORT` | The loopback address and the TCP port of the page. Default: 127.0.0.1 and a free port. Other computers cannot connect. |
| `--duration` | `DURATION` | Stop after this time. Default: run until Ctrl+C. |
| `--idle` | `DURATION` | Stop by itself after this time without an open page, 10s to 30d. A task that runs is never stopped. Default: no limit. |
| `--open` |  | Also open the page in the default browser. The address does not appear in the list of the processes. |
| `--serve-config` | `FILE` | A configuration of 'ethip serve' that the page can run; repeat it, at most 32 times. A configuration can start programs: the page runs only the files given here. |

## `ethip undo`

Write back what a session changed: by default the last one. A value that changed since is left as it is, and listed.

```text
ethip undo [--help] [--session=ID] [GLOBAL OPTIONS]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/undo/2`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--session` | `ID` | The session, as 'ethip audit log' shows it. Default: the last session that changed something and is not an undo. |

## `ethip version`

Show the version of the CLI, of the EtherNet/IP libraries that it was built with, and of the runtime.

```text
ethip version [--help] [GLOBAL OPTIONS]
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/version/1`.

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |

## `ethip watch`

Poll tags, PCCC addresses or CIP paths, and write one line for each change.

```text
ethip watch [--help] [--slot=N] [--poll=DURATION] [--duration=DURATION] [--count=N] [GLOBAL OPTIONS] DEVICE NAME...
```

Output formats: `table`, `jsonl`, `csv`. JSON schema: `ethip-cli/watch/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `NAME` | The data names. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--poll` | `DURATION` | The period, at least 100ms. Default: `1s`. |
| `--duration` | `DURATION` | Stop after this time. Without it and without --count: until Ctrl+C. |
| `--count` | `N` | Stop after this number of polls. |

## `ethip write`

Write a tag or a PCCC address. The data type comes from the value read before; --type gives it. It asks for confirmation.

```text
ethip write [--help] [--slot=N] [--type=TYPE] [GLOBAL OPTIONS] DEVICE NAME VALUE...
```

Output formats: `table`, `json`. JSON schema: `ethip-cli/write/1`.

| Parameter | Description |
|---|---|
| `DEVICE` | host[:port], an alias of the site profile, or host/port,link (a route). |
| `NAME` | A tag or a PCCC address. |
| `VALUE` | The values, one for each element. |

| Option | Value | Description |
|---|---|---|
| `-h`, `--help` |  | Show the help of this command. |
| `--slot` | `N` | The controller is in this slot of the chassis. |
| `--type` | `TYPE` | The data type, for example DINT or REAL. |

## Exit codes

| Code | Name | Meaning |
|---|---|---|
| 0 | `success` | success |
| 1 | `internal` | internal error |
| 2 | `usage` | usage error: unknown option, bad value, options that do not go together |
| 3 | `no-answer` | no answer: device not found, timeout |
| 4 | `device-error` | the device answered with an error status or an answer that does not decode |
| 5 | `refused` | refused by a safety rule: read-only, not confirmed, not allowed by the profile |
| 6 | `partial` | partial result: some points failed, the others are in the output |
| 130 | `interrupted` | stopped by SIGINT (Ctrl+C) |
| 143 | `terminated` | stopped by SIGTERM |
