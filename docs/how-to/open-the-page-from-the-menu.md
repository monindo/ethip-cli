# Open the page from the menu

This guide makes an entry that opens the page of `ethip` without a terminal. Install `ethip` first. In each example,
replace the path of `ethip` with the path on your computer. On macOS and Linux, `command -v ethip` gives it.

The entry uses two options:

- `--open` opens the page in the default browser.
- `--idle 10m` stops the program 10 minutes after the last page closes. It never stops a task that runs.

To stop the program at once, press the **Quit** button at the end of the bar.

## Windows

1. Right-click the desktop. Select **New**, then **Shortcut**.
2. Type the command: `%LOCALAPPDATA%\Programs\ethip\ethip.cmd ui --open --idle 10m`
3. Give the name `EtherNet/IP page`.
4. Open the properties of the shortcut. For **Run**, select **Minimized**.
5. To have it in the Start menu, copy the shortcut into the folder that `shell:programs` opens.

## macOS

1. Open **Shortcuts** and make a new shortcut.
2. Add the action **Run Shell Script**.
3. Type the script: `nohup /opt/homebrew/bin/ethip ui --open --idle 10m >/dev/null 2>&1 &`
4. Give the name `EtherNet/IP page`.
5. Select **Add to Dock**.

## Linux

1. Make the file `~/.local/share/applications/ethip.desktop`:

   ```ini
   [Desktop Entry]
   Type=Application
   Name=EtherNet/IP page
   Exec=/usr/local/bin/ethip ui --open --idle 10m
   Terminal=false
   Categories=Development;
   ```

2. Open the menu of the applications and select **EtherNet/IP page**.

## Open one site

Add `--site` and the name of the site: `ethip --site plant ui --open --idle 10m`. Make one entry for each site. Without
this option, the page asks for the site, unless there is a default site.

## Work safely

Add `--read-only` for a page that cannot change a device. Read
[Explore devices in a browser](explore-devices-in-a-browser.md) for the work in the page.
