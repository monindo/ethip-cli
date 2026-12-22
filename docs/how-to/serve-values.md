# Serve your values as a device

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
trail. Read it with `tail` on the audit file in the state directory of `ethip`.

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

The address gives Prometheus metrics. It has no authentication: keep it on `127.0.0.1` or a trusted network.

## Run it in a container

1. Build the program with `mvn -B verify`.
2. Run `container/build.sh`.
3. Start the image with your file in `/etc/ethip/serve.yaml`.

In a container, set `network.bind` to `0.0.0.0` and publish port 44818 to a trusted network only.
