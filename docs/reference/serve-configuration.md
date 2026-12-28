# Configuration of serve

`ethip serve FILE` reads one YAML file. An unknown key is an error. An error gives the file, the line and the column.
A relative path starts at the directory of the file.

`serve` answers explicit messages on one port, TCP and UDP. It accepts no I/O connections.

## Example

```yaml
device: { vendor-id: 65534, device-type: 12, product-code: 1, revision: "1.0", serial: 1, name: Server room }
network: { bind: 192.0.2.30, port: 44818 }
writes:
  allow-from: [192.0.2.10]
state-dir: /var/lib/ethip
tags:
  - name: InletTemperature
    type: REAL
    source: { exec: [/opt/sensors/inlet.sh], every: 30s, timeout: 5s }
    status-tag: InletOk
  - name: FanBoost
    type: BOOL
    writable: true
    on-write: { exec: [/opt/plant/fan-boost.sh], timeout: 10s, on-failure: revert }
assemblies:
  - instance: 100
    size: 32
    source: { file: /run/plant/in.bin, every: 1s }
```

## `device`

| Key | Default | Value |
|---|---|---|
| `vendor-id` | none, required | Your ODVA vendor id, 0 to 65535 |
| `serial` | none, required | The serial number, 0 to 2147483647 |
| `device-type` | 12 | The device type, 0 to 65535 |
| `product-code` | 1 | The product code, 0 to 65535 |
| `revision` | `"1.0"` | Major and minor revision |
| `name` | `ethip serve` | The product name |

## `network`, `writes` and `state-dir`

| Key | Default | Value |
|---|---|---|
| `network.bind` | none, required | An IP address of this computer. A host name is not accepted |
| `network.port` | 44818 | The port, TCP and UDP |
| `writes.allow-from` | empty | Addresses or networks, such as `192.0.2.0/24`. Empty: every write is refused. An entry that holds an address of [`ETHIP_SHARED_ADDRESSES`](configuration.md#environment-variables) is an error |
| `writes.accept-extra-data` | `false` | `true`: accept a tag write with more octets than its values declare, and ignore the rest. [Why](../how-to/run-serve-as-a-service.md#accept-a-client-that-sends-extra-octets) |
| `state-dir` | none | A directory. Accepted writes are kept there and come back at the next start |

## `tags` and `assemblies`

Give 1 to 1000 tags and assemblies.

| Key | For | Value |
|---|---|---|
| `name` | tags, required | A Logix tag name |
| `type` | tags, required | A CIP data type, such as `BOOL`, `INT`, `DINT`, `REAL` |
| `count` | tags | The elements of an array, 1 to 4000. Default 1 |
| `instance` | assemblies, required | The assembly instance, 1 to 65535 |
| `size` | assemblies, required | The octets, 1 to 500 |
| `writable` | both | `true`: clients in `writes.allow-from` can write. Default `false` |
| `source` | both | Where the value comes from. Without a source, the value is zero |
| `status-tag` | both | The name of a `BOOL` tag that `serve` adds. It is 0 while the source fails |
| `on-write` | writable items | The program that runs for each write |

A writable item takes no source, or a `value` source only.

## `source`

A source has one of these keys.

| Source | Keys | The value |
|---|---|---|
| `value` | | A fixed value, or a list for an array |
| `exec` | `every`, `timeout` | The standard output of a program |
| `file` | `every` | The content of a file, at most 64 KiB |
| `http` | `pointer`, `every`, `timeout` | The body of an HTTP GET, or one value of a JSON body |
| `stdin` | | JSON lines on standard input |
| `generator` | `min`, `max`, `steps`, `every` | `sine`, `ramp`, `random` or `toggle`. Tags only |

- `every` is 1s or more. Default 10s.
- `timeout` is 50s or less. Default 5s.
- For a tag, the text holds one value for each element, with spaces or commas between them.
- For an assembly, the text is hexadecimal, such as `0a0b`. A `file` gives the raw octets.
- A JSON line is `{"tag":"Name","value":1}` or `{"assembly":100,"value":"0a0b"}`.
- `serve` follows no HTTP redirect.

When a source fails, the item keeps its last good value. `serve` reports the failure one time, and reports when the
source works again.

## Programs

The first item of `exec` is the path of the program. It is not searched in `PATH`. The other items are its arguments.
No shell runs. A program gets only the variables `PATH`, `HOME`, `LANG` and `SystemRoot`.

## `on-write`

| Key | Default | Value |
|---|---|---|
| `exec` | none, required | The program and its arguments |
| `timeout` | 5s | 50s or less |
| `on-failure` | `revert` | `revert`: the client gets an error and the value does not change. `keep`: the write is accepted |

The program runs before the answer to the client. At most 4 programs run at the same time; more writes are refused.
The program gets `ETHIP_TAG`, `ETHIP_VALUE` and `ETHIP_SOURCE`, the address of the client. For an assembly,
`ETHIP_TAG` is `assembly/100` and `ETHIP_VALUE` is hexadecimal. Standard input holds one JSON document:

```json
{"schema":"ethip-cli/serve-write/1","tag":"FanBoost","value":true,"source":"192.0.2.10"}
```

The value comes from the network. Check it in your program before you use it.
