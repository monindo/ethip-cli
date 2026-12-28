# Run serve as a service

Write a configuration file first. The [configuration reference](../reference/serve-configuration.md) gives all keys.

## Check the file

```bash
ethip serve serve.yaml --check
```

The command reads the file and runs each source one time. It opens no port. A source that fails gives exit code 6.

## Start the device

```bash
ethip serve serve.yaml
```

Press Ctrl+C to stop it.

## Accept writes

1. Add `writable: true` to the tag or the assembly.
2. Add the address of each client to `writes.allow-from`.

The global option `--read-only` refuses every write. Each write, accepted or refused by `serve`, goes to the audit
trail. Read it with `tail` on the audit file in the state directory of `ethip`. If `writes.allow-from` is empty or the
item is not writable, the refusal is only in the messages of `serve`.

## Accept a client that sends extra octets

Some clients send a tag write with more octets than its values declare, for example pycomm3. `serve` and `sim` refuse
such a write by default, because it does not match its own lengths. The client reports "Too much data".

For `serve`, set `writes.accept-extra-data: true`. For `sim`, add `--accept-extra-data`.

## Change the file while the device runs

```bash
ethip serve serve.yaml --watch-config
```

The signal SIGHUP also reloads the file. The device starts again, so clients must connect again. When the new file is
wrong, the old configuration stays.

## Read the metrics

```bash
ethip serve serve.yaml --metrics 127.0.0.1:9464
```

The address gives Prometheus metrics. They hold the names of your tags and have no authentication and no encryption.

An address that is not loopback needs `--metrics-allow-from`. Name each client, or its network:

```bash
ethip serve serve.yaml --metrics 192.0.2.20:9464 --metrics-allow-from 192.0.2.30
```

This computer can always read the metrics. Every other client gets the status 403. An address can be forged: keep the
metrics on a network that only trusted devices can reach.

## Run it in a container

The image has the `ethip` command and a Java runtime. It runs `serve /etc/ethip/serve.yaml` as user 10001.

### Get the image

Pull it. Replace `X.Y.Z` with a version. A tag exists only for the versions that were released with an image:

```bash
docker pull rg.fr-par.scw.cloud/monindo-public/ethip-cli:X.Y.Z
docker tag rg.fr-par.scw.cloud/monindo-public/ethip-cli:X.Y.Z ethip-serve
```

The second command gives it the short name that this guide uses.

As an alternative, build it from the source. You need a JDK 21 and Maven:

1. Build the program with `mvn -B verify`.
2. Run `container/build.sh`. It makes the image `ethip-serve` for the platform of this computer.

### Write the configuration

Save this as `serve.yaml` in an empty directory, for example `/srv/ethip`. Give your own vendor id.

```yaml
device: { vendor-id: 65534, serial: 1, name: Server room }
network: { bind: 0.0.0.0 }
state-dir: /var/lib/ethip
tags:
  - name: Setpoint
    type: REAL
    writable: true
    source: { value: 21.5 }
```

In a container, `network.bind` is `0.0.0.0`. The published port selects the network that reaches the device.

The program runs as the user 10001. Make sure that this user can read the file and its directory:

```bash
chmod 755 /srv/ethip
chmod 644 /srv/ethip/serve.yaml
```

### Start the container

Replace `192.0.2.20` with the address of this computer on a trusted network:

```bash
docker run -d --name ethip-serve --init \
  --read-only --tmpfs /tmp --cap-drop ALL --security-opt no-new-privileges \
  -v /srv/ethip:/etc/ethip:ro \
  -v ethip-state:/var/lib/ethip \
  -p 192.0.2.20:44818:44818/tcp \
  ethip-serve
```

- Always give an address in `-p`. Without it, Docker publishes the port on every network of the computer.
- Keep the volume `ethip-state`. It holds the accepted writes and the audit trail. With `--read-only` and no volume,
  `serve` stops with exit code 1.
- Keep `--init` if the file names programs. Without it, the child processes of a stopped program stay in the process
  table until the container stops.

Read the messages with `docker logs ethip-serve`.

### Connect a client

Give the client the address of the computer, `192.0.2.20` in this example. A broadcast search does not find the
device, because a broadcast does not cross a published port. An identity answer can hold the address of the
container, which other computers cannot reach.

### Accept writes in a container

Behind a published port, `serve` does not always see the address of the client. It can see the address of a gateway,
and every client then has the same address:

| Docker | Address that `serve` sees |
|---|---|
| Docker Engine on Linux, client on another computer, IPv4 | The address of the client |
| Docker Engine on Linux, client on the same computer | The address of the gateway or of the computer |
| Docker without root | The address of the gateway, for every client |
| Docker Desktop | The address of the gateway or `192.168.65.1`, for every client |
| Swarm, port published on the routing mesh | An internal address, such as `10.0.0.2`, for every client |

For this reason, the image refuses an entry of `writes.allow-from` that holds an address of its own networks. `serve`
stops with exit code 2 and names the entry. The same is true for `--metrics-allow-from` and for `sim --allow-write`.

1. Send a write from the client before you allow an address. `serve` refuses it.
2. Read the address in the message `SECURITY_REFUSED` of `docker logs ethip-serve`.
3. If it is the address of the client, add it to `writes.allow-from`.
4. If it is another address, do not add it. Run `serve` without a container.

To check the file, give `--check` the same network as the service:

```bash
docker run --rm -v /srv/ethip:/etc/ethip:ro ethip-serve serve /etc/ethip/serve.yaml --check
```

The image finds its networks when the container starts. After `docker network connect`, start the container again. It
does not know a proxy or a load balancer in front of the container, nor a changed network of Docker Desktop. Never allow
the address of one of these.

### Allow a client on a network of the container

`serve` also refuses a client that is on the same network as the container: another container, or any client when the
container uses `--network host` or a `macvlan` network. If each client has its own address there, give the list of shared
addresses yourself. `ethip` then uses your list only:

```bash
docker run -d --name ethip-serve --init --network plant \
  -e ETHIP_SHARED_ADDRESSES=172.30.0.1 \
  -v /srv/ethip:/etc/ethip:ro -v ethip-state:/var/lib/ethip \
  ethip-serve
```

Replace `172.30.0.1` with the gateway of that network. An empty value turns the check off, with a warning at start.

### Reload and stop

```bash
docker kill -s HUP ethip-serve
docker stop ethip-serve
```

The first command reloads the file. The second one stops the device, and the exit code is 143.

### Use programs that need other tools

The image holds Java and a small Linux system. If a program of your file needs another tool, build an image from this
one:

```dockerfile
FROM ethip-serve
USER root
RUN apt-get update && apt-get install -y --no-install-recommends jq && rm -rf /var/lib/apt/lists/*
USER 10001:10001
```
