# Find devices

## Discover the devices of a subnet

1. Get the broadcast address of your subnet, for example `192.0.2.255`.
2. Run the discovery:

```bash
ethip discover --broadcast 192.0.2.255
```

`ethip` never guesses a network. Without `--broadcast` and without a site profile, the command stops.

If no device answers, run `ethip doctor --broadcast 192.0.2.255`.

## Identify one device

```bash
ethip identify 192.0.2.10
```

## Find the slot of a controller

A controller in a chassis is behind its communication module.

1. List the modules of the chassis:

```bash
ethip chassis 192.0.2.10
```

2. Note the slot of the controller.
3. Add `--slot` to each command for the controller:

```bash
ethip identify 192.0.2.10 --slot 0
```

For a longer route, write the port and link pairs after the address: `192.0.2.10/1,0`.
