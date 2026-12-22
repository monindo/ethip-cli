# The ethip command in a container, to run `ethip serve` as a service. Put ethip.jar (the self-contained jar
# of a release) next to this file, then: docker build -t ethip-serve .
FROM eclipse-temurin:21-jre-noble
COPY ethip.jar /opt/ethip/ethip.jar
RUN printf '#!/bin/sh\nexec java -jar /opt/ethip/ethip.jar "$@"\n' > /usr/local/bin/ethip \
    && chmod 0755 /usr/local/bin/ethip \
    && useradd --system --uid 10001 --create-home --home-dir /home/ethip --shell /usr/sbin/nologin ethip \
    && mkdir -p /etc/ethip /var/lib/ethip \
    && chown 10001:10001 /var/lib/ethip
ENV ETHIP_CONFIG_DIR=/etc/ethip ETHIP_STATE_DIR=/var/lib/ethip
USER 10001:10001
WORKDIR /home/ethip
EXPOSE 44818/tcp 44818/udp
ENTRYPOINT ["ethip"]
CMD ["serve", "/etc/ethip/serve.yaml"]
