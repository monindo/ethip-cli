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

Add `--site plant`, or set `ETHIP_SITE=plant`. To use no profile, add `--site=` with nothing after it.

`ethip site use --none` removes the default site.

## Change a profile

```bash
ethip site set plant --timeout 3s --device line2=192.0.2.11
ethip site set plant --remove-device line1 --unset broadcast
ethip site set plant --description "Bottling hall, line 1 to 4"
```

The command changes only what you name. The other keys, the comments and the order of the file stay. When the form of the
file does not permit this, the command writes the file again and says that the comments are lost.

## Make a profile from the page

1. Start `ethip ui`, and open the devices of the site.
2. In **Site**, press **Save as a site…**.
3. Give a name and a description, then save.

The profile gets the settings of the session and the devices of the list. No device changes.

To add one device to the open site, open the device, then **More**, **Add to the site…**. To keep a setting that you
typed, press **Save to** and the name of the site: the page shows this button when a setting is not in the profile.

To change or remove a profile in the page, open **Settings**, **Site profiles**.

## Protect a site

Add `--read-only` to `site add` or `site set`. Then each change command for this site stops with exit code 5.

The page does not change a read-only profile, and it cannot remove the lock. In a terminal,
`ethip site set plant --unset read-only` removes it.

## List, show and remove

```bash
ethip site list
ethip site show plant
ethip site remove plant
```
