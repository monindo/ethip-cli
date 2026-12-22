# What each result means

| Result | Probable cause | Next step |
|---|---|---|
| `discover` finds nothing | Wrong broadcast address, another subnet, or a firewall on UDP 44818 | Check the address and mask of this computer. `identify` with the device address needs no broadcast |
| `identify` gets no answer (exit 3) | Wrong address, device off, or a firewall on TCP 44818 | Check the address with the network tools of the system |
| `identify` works, tag reads fail | The device is not a Logix controller, or the request needs a route | Run `chassis`, then add `--slot` |
| CIP status 0x04 or 0x05 | The path or the tag does not exist | Run `tags list`. Check the program name of a program tag |
| CIP status 0x08 | The device has no such service | Use another service. Not every device has Logix tags |
| CIP status 0x0F | The device denies access | Check the external access of the tag in the controller project |
| Exit 5 | The command refused the change | Read the message. Ask the human |
