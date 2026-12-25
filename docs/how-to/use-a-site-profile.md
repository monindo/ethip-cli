# Use a site profile

A site profile keeps the broadcast address, the originator, the timeout and the device aliases of one site.

## Add a profile

```bash
ethip site add plant --broadcast 192.0.2.255 --device line1=192.0.2.10/1,0
ethip site use plant
```

Then use the alias in place of the address:

```bash
ethip read line1 Counter
```

## Choose a profile for one command

Add `--site plant`, or set `ETHIP_SITE=plant`.

## Protect a site

Add `--read-only` to `site add`. Then each change command for this site stops with exit code 5.

## List, show and remove

```bash
ethip site list
ethip site show plant
ethip site remove plant
```
