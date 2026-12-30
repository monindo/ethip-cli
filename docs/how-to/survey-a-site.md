# Survey a site

All these commands only read. Add `--read-only` to make sure.

## Survey

```bash
ethip --read-only survey --broadcast 192.0.2.255 --snapshots snapshots
```

Give the devices in place of `--broadcast` to survey only them. A device without Logix tags has no tag list: `tagError` gives the reason.
Then `diff` compares the identity only, and `tagsCompared` is `false`.

## Keep one device

```bash
ethip snapshot 192.0.2.10 --slot 0 --file plc.json
```

A snapshot holds the identity and the tags with their values. A structure has the values of its members.
Arrays have no value.

## Find what changed

```bash
ethip diff plc.json 192.0.2.10 --slot 0 --live
ethip diff monday.json friday.json
```

To write earlier values back, read [Write a snapshot back](write-a-snapshot-back.md).

## Copy a controller into a simulator

```bash
ethip --originator 65534:1 sim --from plc.json --bind 127.0.0.1:44818
```

Give your ODVA vendor id in place of 65534 outside a test on your computer. Structure tags and program tags are not
simulated.

## Check the health

```bash
ethip audit health 192.0.2.10
```

The command reads the status word, the link and the network settings. Exit code 6 means a problem.
