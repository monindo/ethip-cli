# Work with tag lists

A tag list is a CSV file with the columns `name`, `type` and `count`, or a JSON file. The count is empty when the
number of elements is not known.

## Export the tags of a controller

```bash
ethip tags export 192.0.2.10 --file line1.csv --slot 0
```

## Check a file

```bash
ethip tags check line1.csv
```

## Compare

Compare two files, or a file with a controller:

```bash
ethip tags diff line1.csv line2.csv
ethip tags diff line1.csv 192.0.2.10 --live --slot 0
```

## Simulate the tags

```bash
ethip --originator 1:2 sim --tags line1.csv --bind 127.0.0.1:44818
```

The simulator has these limits:

- Each value starts at 0.
- A tag with an empty count has one element.
- Structure tags and program tags are not simulated.
- The simulator refuses every write. To accept writes, name each client with `--allow-write`. Give an address, or a
  network such as `192.0.2.0/24`. A listed client can write every tag. The global option `--read-only` refuses every
  write.
- Never start the simulator on the network of a real site.
