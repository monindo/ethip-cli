# Receive and send I/O data

An I/O connection uses a connection of the device and, with `io run`, drives its outputs. Both commands ask for
confirmation. Both need your originator identity (`--originator vendor:serial`).

Take the connection points and sizes from the documentation of the device.

## Receive the input data

```bash
ethip --originator 1234:1 io listen 192.0.2.20 --input 100:32 --heartbeat 152 --rpi 100ms --duration 10s
```

## Send output data

```bash
ethip --originator 1234:1 io run 192.0.2.20 --input 100:32 --outputs 150:32 --data 01000000... --duration 10s
```

Without `--run`, the device receives the data in idle mode and does not apply it. With `--run`, it applies the
outputs. When the command ends, the connection closes and the device goes to its safe state.
