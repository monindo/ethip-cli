# Publish the value of a script

You make a small device whose tag comes from a script, then you read it. All traffic stays on your computer. You need
the `ethip` command and a shell. The steps are for Linux and macOS.

## 1. Write the script

```bash
printf '#!/bin/sh\necho 21.5\n' > temperature.sh
chmod +x temperature.sh
```

## 2. Write the configuration

Save this as `serve.yaml`. The vendor id 65534 is for this test only.

```yaml
device: { vendor-id: 65534, serial: 1, name: Tutorial }
network: { bind: 127.0.0.1 }
tags:
  - name: Temperature
    type: REAL
    source: { exec: [./temperature.sh], every: 2s }
```

## 3. Check it

```bash
ethip serve serve.yaml --check
```

The table shows one tag and no failed source.

## 4. Start the device

```bash
ethip serve serve.yaml
```

The command says that it listens on `127.0.0.1:44818` and that every write is refused.

## 5. Read the tag

In a second terminal:

```bash
ethip read 127.0.0.1 Temperature
```

The value is 21.5. Change the number in `temperature.sh`, wait two seconds, and read again.

Press Ctrl+C in the first terminal to stop the device. Next: [serve your values](../how-to/run-serve-as-a-service.md).
