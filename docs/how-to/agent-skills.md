# Give the skills to an AI agent

A skill is a set of instructions that teaches an AI agent to use `ethip` safely.

1. Go to the directory of your project.
2. See what would be written:

```bash
ethip --dry-run skills install --agent claude
```

3. Install the skills:

```bash
ethip skills install --agent claude
```

Use `--agent generic` for an agent that reads `.agents/skills`.

After an update of `ethip`, run `ethip skills update`. A file that you changed is kept.
