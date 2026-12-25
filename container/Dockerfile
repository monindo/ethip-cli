# The ethip command in a container, to run `ethip serve` as a service. Put ethip.jar (the self-contained jar of a
# release) next to this file, then: docker build -t ethip-serve .
# The digest is the one of the multi-platform index.
FROM eclipse-temurin:21-jre-jammy@sha256:c49679030e6d840bd2ec87f6f0fe4bef44f788db4b80128c2b09f71563aa1a7f
RUN printf '#!/bin/sh\nexec java -jar /opt/ethip/ethip.jar "$@"\n' > /usr/local/bin/ethip \
    && chmod 0755 /usr/local/bin/ethip \
    && useradd --system --uid 10001 --create-home --home-dir /home/ethip --shell /usr/sbin/nologin ethip \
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
