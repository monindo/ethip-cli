# Read your first value

In this tutorial you start a simulated controller on your computer. Then you find it, read a tag and change it.
No real device is needed. You need the `ethip` command and two terminals. The [README](../../README.md#get-it) shows how to
get the command on macOS, Windows and Linux.

## 1. Make a tag list

Save this text in a file named `tags.csv`:

```text
name,type,count
Counter,DINT,1
Speed,REAL,1
```

## 2. Start the simulator

In the first terminal, run:

```bash
ethip --originator 1:2 sim --tags tags.csv --bind 127.0.0.1:44818 --allow-write 127.0.0.1
```

`--originator` gives the identity of the simulated device. `1:2` is for this test only.
`--allow-write` lets this computer write the tags. Without it, the simulator refuses every write.
The simulator prints `listening on 127.0.0.1:44818 with 2 tags; writes are accepted from 1 network(s).` and waits.

## 3. Find the device

In the second terminal, run:

```bash
ethip discover --broadcast 127.0.0.1
```

The table shows one device with the product name `ethip-sim`.

## 4. Read a tag

```bash
ethip read 127.0.0.1 Counter
```

The value is `0`.

## 5. See the change before you send it

```bash
ethip --dry-run write 127.0.0.1 Counter 5
```

The command shows the value before and the value to send. It sends no change.

## 6. Write the tag

```bash
ethip write 127.0.0.1 Counter 5
```

The command asks for confirmation. Answer `yes`. Then read the tag again: the value is `5`.

## 7. Stop the simulator

Press Ctrl+C in the first terminal.

## Next steps

- [Find devices](../how-to/find-devices.md) on your network.
- [Read and write data](../how-to/read-and-write.md).
