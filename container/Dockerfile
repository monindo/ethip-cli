# The ethip command in a container, to run `ethip serve` as a service. Put ethip.jar (the self-contained jar of a
# release) next to this file, then: docker build -t ethip-serve .
# The digest is the one of the multi-platform index.
FROM eclipse-temurin:21-jre-jammy@sha256:c49679030e6d840bd2ec87f6f0fe4bef44f788db4b80128c2b09f71563aa1a7f
# The launcher. Behind a published port, the address of a gateway can take the place of the client address. The
# launcher gives such addresses to the program, which refuses them in an allow-list. It keeps a value that you set.
COPY --chmod=0755 <<'EOF' /usr/local/bin/ethip
#!/bin/sh
set -u

# Prints the networks that this container is attached to, and the gateways outside them, one on each line.
# Fails if the route table is missing or damaged.
attached4() {
    [ -r /proc/net/route ] || return 1
    {
        read -r title _ || return 1
        [ "$title" = Iface ] || return 1
        while read -r interface destination gateway _ _ _ _ mask _; do
            [ "$interface" != lo ] || continue
            case "$destination$gateway$mask" in *[!0-9A-Fa-f]*) return 1 ;; esac
            [ "${#destination}${#gateway}${#mask}" = 888 ] || return 1
            if [ "$gateway" != 00000000 ]; then
                echo "$(ipv4 "$gateway")/32"
                continue
            fi
            bits=0
            rest=$((0x$mask))
            while [ "$rest" -gt 0 ]; do
                bits=$((bits + rest % 2))
                rest=$((rest / 2))
            done
            echo "$(ipv4 "$destination")/$bits"
        done
    } < /proc/net/route
}

# The kernel writes an IPv4 address as a little-endian number.
ipv4() {
    echo "$((0x$1 & 255)).$((0x$1 >> 8 & 255)).$((0x$1 >> 16 & 255)).$((0x$1 >> 24 & 255))"
}

# The same for IPv6. Without IPv6 there is no table.
attached6() {
    [ -e /proc/net/ipv6_route ] || return 0
    [ -r /proc/net/ipv6_route ] || return 1
    while read -r destination length _ _ gateway _ _ _ _ interface; do
        case "$interface/$destination" in lo/* | */ff*) continue ;; esac
        case "$destination$length$gateway" in *[!0-9a-f]*) return 1 ;; esac
        [ "${#destination}${#length}${#gateway}" = 32232 ] || return 1
        if [ "$gateway" != 00000000000000000000000000000000 ]; then
            echo "$(ipv6 "$gateway")/128"
        else
            echo "$(ipv6 "$destination")/$((0x$length))"
        fi
    done < /proc/net/ipv6_route
}

ipv6() {
    echo "$1" | sed 's/..../&:/g; s/:$//'
}

# Docker Desktop shows the clients of a published port with an address of its own network.
desktop() {
    case "$(cat /proc/sys/kernel/osrelease 2>/dev/null)" in
        *linuxkit* | *microsoft*) echo 192.168.65.0/24; echo fdc4:f303:9324::/64 ;;
    esac
}

if [ -z "${ETHIP_SHARED_ADDRESSES+set}" ]; then
    if four=$(attached4) && six=$(attached6); then
        ETHIP_SHARED_ADDRESSES=$(printf '%s\n' "$four" "$six" "$(desktop)" | sed '/^$/d' | sort -u | paste -s -d , -)
    else
        # Unknown networks: no allow-list is safe.
        ETHIP_SHARED_ADDRESSES=0.0.0.0/0,::/0
    fi
    export ETHIP_SHARED_ADDRESSES
elif [ -z "$ETHIP_SHARED_ADDRESSES" ]; then
    for word in "$@"; do
        case "$word" in
            serve | sim)
                echo "warning: ETHIP_SHARED_ADDRESSES is empty: an allow-list can hold the address of a gateway," \
                    "and then allows every client behind it" >&2
                break ;;
        esac
    done
fi
exec java -jar /opt/ethip/ethip.jar "$@"
EOF
RUN useradd --system --uid 10001 --create-home --home-dir /home/ethip --shell /usr/sbin/nologin ethip \
    && mkdir -p /etc/ethip /opt/ethip /var/lib/ethip \
    && chown 10001:10001 /var/lib/ethip \
    && chmod 0700 /var/lib/ethip
# After mkdir: --chmod also sets the mode of a directory that COPY makes.
COPY --chmod=0644 ethip.jar /opt/ethip/ethip.jar
ENV ETHIP_CONFIG_DIR=/etc/ethip ETHIP_STATE_DIR=/var/lib/ethip
USER 10001:10001
WORKDIR /home/ethip
EXPOSE 44818/tcp 44818/udp
ENTRYPOINT ["ethip"]
CMD ["serve", "/etc/ethip/serve.yaml"]
# Last, so that another version uses the layers above again.
ARG VERSION=dev
ARG REVISION=unknown
ARG CREATED=1970-01-01T00:00:00Z
LABEL org.opencontainers.image.title="ethip-cli" \
      org.opencontainers.image.description="Find, read, write and simulate EtherNet/IP devices" \
      org.opencontainers.image.vendor="Monindo" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.source="https://github.com/monindo/ethip-cli" \
      org.opencontainers.image.version="$VERSION" \
      org.opencontainers.image.revision="$REVISION" \
      org.opencontainers.image.created="$CREATED" \
      org.opencontainers.image.base.name="docker.io/library/eclipse-temurin:21-jre-jammy"
