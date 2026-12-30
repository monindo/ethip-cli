# Write a snapshot back

`ethip restore` writes values of a snapshot back to a device. Use it when somebody changed setpoints and you want the
earlier values. To take back a change that this computer sent, use [`undo`](undo-a-change.md): it needs no snapshot.

The command writes only the tags that you name. A snapshot also holds counters and values of the process, and the device
must not get those back.

## Find what changed

```bash
ethip diff plc.json 192.0.2.10 --slot 0 --live
```

The column BEFORE has the values of the snapshot.

## Write the values

1. Tell the operator. A value that changes can move equipment.
2. See the writes. This command sends no change:

```bash
ethip --dry-run restore 192.0.2.10 plc.json Setpoint_Speed Setpoint_Temp --slot 0
```

3. Write the values. The command shows each change, then asks:

```bash
ethip restore 192.0.2.10 plc.json Setpoint_Speed Setpoint_Temp --slot 0
```

A value that is already equal gets no write. To take the values back, use `ethip undo`.

In the page of `ethip ui`, open **Compare**, compare the snapshot with the device now, select the values and press
**Write back…**.

## After the replacement of a controller

The command compares the vendor, the type, the product code and the serial number with the snapshot. When they differ, it
sends nothing. Check that the address is correct, then add `--other-device`.

## What `restore` does not write

- An array, a structure or a tag without a value in the snapshot.
- A tag that has another data type in the device now.

The command checks all the names first. When one of them is wrong, it writes nothing. When the network is lost in the middle,
`notRestored` lists the values that are not back.
