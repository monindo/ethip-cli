# Build ethip-cli and report issues

## Build from source

You need JDK 21 or later and Maven 3.9 or later.

1. Clone `ethip-java-common`, `ethip-java-client`, `ethip-java-server` and `ethip-cli` into the same parent directory.
2. In `ethip-java-common`, `ethip-java-client` and `ethip-java-server`, run `mvn -B install`.
3. In `ethip-cli`, run `mvn -B verify`.

## Report a bug or ask for a feature

Open an issue in the GitHub repository. Give the output of `ethip version`, the command that you ran, what you
expected and what happened. Remove site data, such as addresses and tag names.

For a vulnerability, do not open an issue. Read [SECURITY.md](SECURITY.md).

## Code contributions

The project does not accept code contributions. Pull requests are closed without a review.
