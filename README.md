# ethip-cli

[![Maven](https://img.shields.io/maven-metadata/v?metadataUrl=https%3A%2F%2Fmaven.monindo.com%2Fcom%2Fmonindo%2Fprotocol%2Fethip-cli%2Fmaven-metadata.xml&label=maven.monindo.com)](https://maven.monindo.com/com/monindo/protocol/ethip-cli/maven-metadata.xml)
[![Licence](https://img.shields.io/github/license/monindo/ethip-cli)](LICENSE)
[![Java 21](https://img.shields.io/badge/Java-21%2B-orange)](https://openjdk.org/projects/jdk/21/)
[![SBOM](https://img.shields.io/badge/SBOM-CycloneDX-blue)](#sbom-and-signatures)

The `ethip` command finds EtherNet/IP devices and works with them from a terminal or a script.

```bash
ethip discover --broadcast 192.0.2.255
ethip tags list 192.0.2.10 --slot 0
ethip read 192.0.2.10 Counter identity/1/7 --slot 0
ethip --dry-run write 192.0.2.10 Setpoint 21.5 --slot 0
```

A command that changes a device shows the change and asks for confirmation.
Start with [Read your first value](docs/tutorials/first-value.md): it needs no device.

**Status: in development.** Version 0.x: the commands, their options and their outputs can change before 1.0.

## Get it

### macOS with Homebrew

For a Mac with Apple Silicon. The package has its own Java runtime, so you do not need to install Java. Homebrew needs
the Apple Command Line Tools (`xcode-select --install`).

```bash
brew install monindo/tap/ethip
ethip version
```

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

In the examples of this page, `ethip` is the Homebrew command or `java -jar ethip.jar`.

To build it from the sources, see [CONTRIBUTING.md](CONTRIBUTING.md).

## Documentation

See [docs/README.md](docs/README.md).
For the changes of each version, see the [changelog](CHANGELOG.md).

## Security

EtherNet/IP has no authentication and no encryption. Use it on a network that only trusted devices can reach.
To report a vulnerability, read [SECURITY.md](SECURITY.md).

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

## Licence

The code is under AGPL-3.0-only. The agent skills are under MIT-0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

A commercial licence will be available from February 2027. The founder price is a discounted
$299 per year, locked in for three years. Details are coming soon.

EtherNet/IP and CIP are trademarks of ODVA, Inc. This project is not affiliated with ODVA and claims no conformance.
