# Explore devices in a browser

```bash
ethip ui --open
```

The command starts a page on this computer and opens it in the default browser. It also prints the address of the page:
use it when no browser opens, or leave `--open` out. To stop, press the **Quit** button at the end of the bar, or
Ctrl+C in the terminal.

To start the page without a terminal, read [Open the page from the menu](open-the-page-from-the-menu.md).

Use a current version of Chrome, Edge, Firefox or Safari. The page loads nothing from the internet.

## Choose a site

The page first asks for the site. It sends nothing to a device before you choose.

- Press the name of a site to open it. The sites that you opened last come first.
- Press **Add a site** to make a new one.
- Press **Work without a site** to open devices by their addresses.

The page does not ask when you start it with `--site`, with `ETHIP_SITE`, or with a default site. To have a default site,
press **Open this site at each start**. **Ask at each start** removes it.

The bar always shows the open site. Press its name to change the site. The page then closes the devices and stops
**Live**. When a task works on a device, the page names the task, and asks before it stops it. A simulated device goes on.

To keep your devices and settings for the next start, read [Use a site profile](use-a-site-profile.md).

To try the page without a controller, press **Start a simulated device** in an empty **Site** view. The device runs on
this computer. It refuses each write until you select **Let it accept writes**.

## Find your way

The list at the left has three parts:

| Part | Views | Use |
|---|---|---|
| **Operate** | **Site**, **Device**, **Watch** | Find the devices, work with one device, follow values |
| **Engineer** | **Checks**, **Compare** | Check the setup, run a checkout plan, compare a device with a file |
| **This computer** | **Simulate**, **Changes**, **Settings** | Run a test device, see and undo your changes, set the page |

**Device** shows when a device is open. All that you do with one device is in its tabs: **Overview**, **Tags**,
**Data files**, **Objects**, **I/O** and **Checks**. The bar at the top shows the site, the open device and its health.

The address of the page names the view, the device and the tag. You can use Back, Forward and a bookmark during a run.
When a bookmark names a device that the open site does not know, the page says so and sends nothing.

A button whose name ends with `…` changes something: it shows the change first and asks. Each other button only reads.

## Get help in the page

- Press **?** in the bar, or the `?` key. A panel opens at the right. It says what the view shows, what you can do there,
  which actions change the device, and what to do when an action fails. The panel follows the view that you open.
- Press the small **i** button after a word to read what the word means, with an example.
- Under each field, one line gives an example of what to type.
- When an action fails, the page says what happened, and then what to do.

## Find a device

1. Open **Site**.
2. Press **Find devices**. The page shows the devices that answer.
3. Select a device. The page opens it and shows its health and its identity.

**Find devices** needs the broadcast address of the subnet of the devices. When the page does not have it, it asks for it
there. You can also give it with `--broadcast` or in a site profile.

To open a device that does not answer to **Find devices**, type its address or its name in **Open a device**. To open a
module behind a backplane, give its slot in **More options**.

When no device answers, the page says what to check. **Checks**, then **Setup**, tests this computer: the directories, the
site profile and the way to the network.

To see what a list of devices is, open the **Site report** tab, select the devices and press **Run**. The page reads their
identity, their network settings and their tags, and gives a snapshot of each device as a download.

## Follow values

1. Open the device, then its **Tags** tab.
2. Type a part of a name in the filter. The tags of each program are in a group.
3. Turn **Live** on. The page reads the tags on the screen again and again. Choose the interval beside the switch.
4. Select a tag. A pane at the right shows its value and its trend.

**Live** also works in **Data files**, for the addresses of the last read. The page remembers the interval.

Without **Live**, the page reads each tag one time. A value of more than 30 seconds is marked `old`. Press **Read again**
to read the values one more time.

To see the values of a structure or an array, press the arrow before its name. The page reads 10 elements of an array at a
time. For a name that is not in the list, use **Read another name**.

To follow values of more than one device, or for a long time:

1. Select a tag and press **Watch**, or open **Watch** and type the names.
2. Press **Run**. You can open another view: the watch goes on.
3. Press **Save CSV** to keep the readings. The page keeps the last 7,200 readings of each name.

## Write a value

1. Select the tag.
2. Type the new value and press **Write…**. Nothing is sent yet.
3. Check the site, the device, what changes, the value now and the new value.
4. Press **Send** to send the value.

To write more than one element of an array, open **More options**, give the number of elements and separate the values with
spaces.

You have 5 minutes to confirm. When the value of the device changes before you confirm, nothing is sent. Each write goes to
the audit trail. To write the value before back, open **Changes** and press **Undo…**.

When a task could not put a value back, a block at the top of each view names the value. Write the value yourself, then
press **I read it**.

Some actions can stop a process or move equipment. For these, the page also asks you to type the name of the device: a
reset, a service that can change the device, output data, a listen-only connection and a write check.

To get a page that cannot change a device, start it with `--read-only`. The bar then shows `read-only`, and the page
cannot remove this lock. A site profile can have the lock too: it is then for that site only.

## Work with one device

| To | Open the device, then |
|---|---|
| See its health, its network settings and the modules of its chassis | **Overview** |
| Read or write the data files of an SLC 500, a MicroLogix or a PLC-5 | **Data files** |
| Read or set an attribute or an assembly, or send a service | **Objects** |
| Receive the input data of a device, or send its outputs | **I/O** |
| Check the device on a test bench | **Checks**. Read [Check a real device](check-a-real-device.md) first |
| Take a snapshot, compare with one, see its changes, or restart it | **More** |

**Data files** and **I/O** need your originator identity. When the page does not have it, it asks for it there. You can
also give it with `--originator` or in a site profile.

## Compare, check out and simulate

| To | Open |
|---|---|
| Take a snapshot, or compare it with another one or with the device | **Compare** |
| [Write values of a snapshot back](write-a-snapshot-back.md) | **Compare**, with the device now |
| Export, check or compare a list of tags | **Compare**, then **Tag lists** |
| Run a [checkout plan](../reference/checkout-plan.md) | **Checks**, then **Checkout plan** |
| Be a device with the tags of a list or of a snapshot | **Simulate** |

The page takes files of this computer only when you choose them, and gives its results as downloads. It deletes its copies
when the command stops. One exception: a write check that could not put a value back keeps its report, and the command
prints where.

To run a [`serve` configuration](../reference/serve-configuration.md) from the page, name the file when you start it:

```bash
ethip ui --open --serve-config line1.yaml
```

Then open **Simulate**, and its tab **Serve a configuration**. The page can run only the files that you name here, because
a configuration can start programs.

## Follow the tasks

Press **Activity** to see the tasks that take time and the changes: what runs, the same action for a terminal, and a
button to stop a task. A task goes on when you close the page, and the page finds it again when you open it. Ctrl+C stops
all tasks.

Each view also has a line **Command line**. Open it to see the same action for a terminal, and to copy it.

## What the page remembers

The page keeps the theme, the help panel, the interval of **Live**, and the last 8 sites and devices. They are in the file
`ui.json` of the [state directory](../reference/configuration.md#directories). The file names your sites and addresses. It
holds no key, no password and no value of a device, and the command sends it to nobody.

To empty the list, open **Settings**, **This session**, and press **Forget the last sites and devices**.

## Use the keyboard

| Key | Action |
|---|---|
| Ctrl+K, or Cmd+K on macOS | Find a view, a device, a tag or a word of the help |
| `?` | Open or close the help |
| `/` | Go to the filter of the tags |
| Arrows, Page Up, Page Down, Home, End | Move in the list of tags |
| Enter | Open or close a group, a structure or an array, or go to the new value |
| Esc | Close the pane of the selected tag, a dialog or the activity |

In Safari, press Option+Tab to go to the buttons, or turn on the Tab key for them in the settings of Safari.

## Security

The page listens on a loopback address only: other computers cannot connect. The address holds the keys of the session. Do
not share it. The keys are valid until the command stops.

A page in a new tab has no key. Open the full address again in that tab.

The settings of **Settings**, **This session** apply until the command stops or the site changes. They do not change a
file, unless you press **Save to** and the name of the site. The site profiles
and the skills are files: the page changes them when you save, install or remove one.
