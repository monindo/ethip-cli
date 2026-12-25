#!/bin/sh
# Builds the container image of the ethip command, for the platform of this computer, from the self-contained jar of
# this checkout. Run `mvn -B verify` first. Usage: container/build.sh [TAG]   (default tag: ethip-serve)
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
tag=${1:-ethip-serve}
# target/ can hold the jars of several versions: take the one of pom.xml.
version=$(sed -n 's:^    <version>\(.*\)</version>.*:\1:p' "$root/pom.xml" | head -n 1)
if [ -z "$version" ]; then
    echo "no project version in $root/pom.xml" >&2
    exit 2
fi
jar=$root/target/ethip-cli-$version-all.jar
if [ ! -f "$jar" ]; then
    echo "$jar does not exist: run mvn -B verify first" >&2
    exit 2
fi
context=$(mktemp -d)
trap 'rm -rf "$context"' EXIT
cp "$root/container/Dockerfile" "$context/Dockerfile"
cp "$jar" "$context/ethip.jar"
docker build --build-arg VERSION="$version" -t "$tag" "$context"
echo "built $tag from $(basename "$jar")"
