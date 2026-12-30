# ethip-cli

[![Maven](https://img.shields.io/maven-metadata/v?metadataUrl=https%3A%2F%2Fmaven.monindo.com%2Fcom%2Fmonindo%2Fprotocol%2Fethip-cli%2Fmaven-metadata.xml&label=maven.monindo.com)](https://maven.monindo.com/com/monindo/protocol/ethip-cli/maven-metadata.xml)
[![Licence](https://img.shields.io/github/license/monindo/ethip-cli)](LICENSE)
[![Java 21](https://img.shields.io/badge/Java-21%2B-orange)](https://openjdk.org/projects/jdk/21/)
[![SBOM](https://img.shields.io/badge/SBOM-CycloneDX-blue)](#sbom-and-signatures)

`ethip` is one command for the people who install, commission, maintain and integrate EtherNet/IP devices, and for the
AI agents that help them. It is built on the [ethip-java-client](https://github.com/monindo/ethip-java-client) and
[ethip-java-server](https://github.com/monindo/ethip-java-server) libraries. It is part of the
[Monindo protocol libraries](#monindo-protocol-libraries).

`com.monindo.protocol:ethip-cli` · Java 21 or later · AGPL-3.0-only

**Status: in development.** Version 0.x: the commands, their options and their outputs can change before 1.0.

## Help us: check it with your devices

We test `ethip` against third-party software in a lab. We now need results from real devices. If you have a device on a
test bench, run:

```bash
ethip --read-only probe 192.0.2.10
```

The command changes no value and no configuration. With `--originator`, it also opens connections for a short time and
closes them; `--no-connections` leaves them out. It writes a report on your computer and sends it to nobody. The report
holds the address, the names and the values of the device.

Send the report to **dev@monindo.com**, also when every check passes. If you can, compare ten values with a tool that you
trust, and tell us the result. [Check a real device](docs/how-to/check-a-real-device.md) gives the details.

## What it does

- **Find devices**: `discover`, `identify`, `chassis`, `network` and `ping`.
- **Read**: Logix tags and structures, PCCC data, CIP attributes and assemblies, with `read`, `watch`, `tags`, `pccc`,
  `attr` and `assembly`.
- **Change values safely**: `write` and the other change commands have a dry run, a confirmation, an audit trail and a
  read-only lock. `undo` writes back the values before a session, and `restore` the values of a snapshot for the tags that you
  name.
- **Exchange I/O data**: `io listen` and `io run` open a class 1 connection.
- **Audit a site**: `survey` writes a report, `audit health` finds problems, `snapshot` and `diff` show what changed.
- **Check a commissioning plan**: `checkout` writes Markdown and JUnit reports.
- **Check a real device**: `probe` runs read-only checks and writes a report. `probe-write` checks the writes on a test
  bench and puts the earlier values back.
- **Simulate a controller**: `sim` starts one from a tag list or a snapshot. It refuses writes unless you allow them.
- **Publish values as tags**: `serve` takes values from scripts, files, HTTP services and standard input.
- **Explore in a web browser**: `ui` gives the commands on a page of this computer, from discovery to checks.
- **Work with AI agents**: `mcp` gives an agent read-only tools, and a write tool only for the tags that the site profile
  lists. `skills install` gives an agent the instructions to use the command. `describe` gives every command in JSON.

## Get it

### macOS with Homebrew

For a Mac with Apple Silicon. The package has its own Java runtime, so you do not need to install Java. Homebrew needs
the Apple Command Line Tools (`xcode-select --install`).

Install:

```bash
brew install monindo/tap/ethip
ethip version
```

Upgrade from a previous version:

```bash
brew update
brew upgrade ethip
ethip version
```

The upgrade does not change your site profiles. If you gave the agent skills to an AI agent, run `ethip skills update`
after the upgrade, in each project that has them. If `ethip` was a shell alias for the jar, remove the alias:
otherwise your shell still runs the jar.

### Windows

There is no Windows package yet. Use the jar, with a Java runtime from `winget`. You need Windows 10 or 11.

1. In PowerShell, install Java 21:

```powershell
winget install --id EclipseAdoptium.Temurin.21.JRE --exact
```

2. Close PowerShell and open it again, so that it finds Java.
3. Download the latest version, and make the command `ethip`:

```powershell
$dir = "$env:LOCALAPPDATA\Programs\ethip"
$url = "https://maven.monindo.com/com/monindo/protocol/ethip-cli"
$version = ([xml](curl.exe -fsSL "$url/maven-metadata.xml")).metadata.versioning.release
New-Item -ItemType Directory -Force $dir | Out-Null
curl.exe -fsSLo "$dir\ethip.jar" "$url/$version/ethip-cli-$version-all.jar"
Set-Content "$dir\ethip.cmd" '@java -jar "%~dp0ethip.jar" %*'
```

4. Add the folder to your `PATH`, one time only:

```powershell
$path = [Environment]::GetEnvironmentVariable('Path', 'User')
[Environment]::SetEnvironmentVariable('Path', "$path;$dir", 'User')
```

5. Open a new terminal. The command works in PowerShell and in the Command Prompt:

```powershell
ethip version
```

To upgrade, do step 3 again. Your site profiles do not change.

When Windows Firewall asks about Java, allow it on the private network. Otherwise, `ethip discover` can miss the answers of the
devices.

### Other systems, or the jar

You need Java 21 or later. Download the self-contained jar from the Maven repository of Monindo,
`https://maven.monindo.com`, or run it with [JBang](https://www.jbang.dev/):

```bash
# the latest released version; or set VERSION to the one that you want
VERSION=$(curl -fsSL https://maven.monindo.com/com/monindo/protocol/ethip-cli/maven-metadata.xml \
    | sed -n 's:.*<release>\(.*\)</release>.*:\1:p')
curl -fsSLo ethip.jar \
    https://maven.monindo.com/com/monindo/protocol/ethip-cli/$VERSION/ethip-cli-$VERSION-all.jar
java -jar ethip.jar version

jbang --repos mavencentral,monindo=https://maven.monindo.com com.monindo.protocol:ethip-cli:$VERSION version
```

To build it from the sources, see [CONTRIBUTING.md](CONTRIBUTING.md). Then run
`java -jar target/ethip-cli-*-all.jar`.

## Quick start

In these examples, `ethip` is the command that you installed, or `java -jar ethip.jar`; for the jar, make it a shell alias.
`ethip` never guesses a network: give the broadcast address of your subnet.

```bash
ethip discover --broadcast 192.0.2.255
ethip tags list 192.0.2.10 --slot 0
ethip read 192.0.2.10 Counter identity/1/7 --slot 0
ethip --dry-run write 192.0.2.10 Setpoint 21.5 --slot 0
```

Data goes to standard output; diagnostics go to standard error. On a terminal the output is a table; in a pipe it
is JSON. The exit codes are stable: see the [command reference](docs/reference/commands.md#exit-codes).

## Documentation

| You want to | Read |
|---|---|
| Try the command on one computer, in five minutes | [Read your first value](docs/tutorials/read-your-first-value.md) |
| Publish the value of a script as a tag | [Publish the value of a script](docs/tutorials/publish-a-script-value.md) |
| Work on a real site | [Use a site profile](docs/how-to/use-a-site-profile.md) |
| Give the tools to an AI agent, read-only or with a list of tags to write | [Connect an AI agent with MCP](docs/how-to/connect-an-ai-agent-with-mcp.md) |
| Explore the devices in a web browser | [Explore devices in a browser](docs/how-to/explore-devices-in-a-browser.md) |
| Check a real device and send us the report | [Check a real device](docs/how-to/check-a-real-device.md) |
| Understand the safety rules | [Safety rules](docs/explanation/safety.md) |
| See every command and option | [Command reference](docs/reference/commands.md) |
| See every page | [Documentation](docs/README.md) |
| See what changed in each version | [Changelog](CHANGELOG.md) |

## Security

EtherNet/IP has no authentication and no encryption. Use the CLI only on a network that you are allowed to use and that
only trusted devices can reach, and test changes on a test network first. The project does not claim IEC 62443
compliance or certification.

To report a vulnerability, read [SECURITY.md](SECURITY.md). To report a bug or ask for a feature, read
[CONTRIBUTING.md](CONTRIBUTING.md).

## SBOM and signatures

Each release in the Maven repository has an SBOM, in the CycloneDX format. It lists the libraries that the CLI runs
with, with their versions and licences.

Monindo signs each file of a release with its release key. The signature of a file is the file with `.asc` added to
its name, in the same folder. The release key:

- User ID: `Monindo <dev@monindo.com>`
- Fingerprint: `9B89 50E0 AE27 1249 B236  D753 7F60 8781 D422 5E28`

To verify the jar that you downloaded in [Get it](#get-it), download its signature and the SBOM, get the key from a
key server, then verify the signature:

```bash
curl -fsSLo ethip.jar.asc \
    https://maven.monindo.com/com/monindo/protocol/ethip-cli/$VERSION/ethip-cli-$VERSION-all.jar.asc
curl -fsSLO https://maven.monindo.com/com/monindo/protocol/ethip-cli/$VERSION/ethip-cli-$VERSION-cyclonedx.json
gpg --keyserver hkps://keys.openpgp.org --recv-keys 9B8950E0AE271249B236D7537F608781D4225E28
gpg --verify ethip.jar.asc ethip.jar
```

gpg must print `Good signature from "Monindo <dev@monindo.com>"`. If it warns that the key is not certified, make
sure that the fingerprint that it prints is the fingerprint above.

## Monindo protocol libraries

Monindo publishes open-source Java libraries and command-line tools for building and industrial automation protocols.
They share one design: Java 21 or later, no third-party runtime dependency in the core libraries, network writes
refused by a server until the application allows them, and tests against independent third-party implementations.

| Protocol | Shared layer | Client | Server | Command line | Other |
|---|---|---|---|---|---|
| BACnet | [bacnet-java-common](https://github.com/monindo/bacnet-java-common) | [bacnet-java-client](https://github.com/monindo/bacnet-java-client) | [bacnet-java-server](https://github.com/monindo/bacnet-java-server) | [bacnet-cli](https://github.com/monindo/bacnet-cli) (`bacnet`) | |
| EtherNet/IP and CIP | [ethip-java-common](https://github.com/monindo/ethip-java-common) | [ethip-java-client](https://github.com/monindo/ethip-java-client) | [ethip-java-server](https://github.com/monindo/ethip-java-server) | [ethip-cli](https://github.com/monindo/ethip-cli) (`ethip`) | |
| Modbus | [modbus-java-common](https://github.com/monindo/modbus-java-common) | [modbus-java-client](https://github.com/monindo/modbus-java-client) | [modbus-java-server](https://github.com/monindo/modbus-java-server) | [modbus-cli](https://github.com/monindo/modbus-cli) (`modbus`) | [modbus-java-serial](https://github.com/monindo/modbus-java-serial) (serial ports) |
| S7comm | [s7comm-java-common](https://github.com/monindo/s7comm-java-common) | [s7comm-java-client](https://github.com/monindo/s7comm-java-client) | [s7comm-java-server](https://github.com/monindo/s7comm-java-server) | [s7comm-cli](https://github.com/monindo/s7comm-cli) (`s7`) | |

## Licence

The code is under AGPL-3.0-only. The agent skills are under MIT-0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

EtherNet/IP and CIP are trademarks of ODVA, Inc. This project is not affiliated with ODVA and claims no conformance.
