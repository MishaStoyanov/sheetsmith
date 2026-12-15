# n8n-nodes-sheetsmith

An n8n node for your own SheetSmith instance. No model is called by either operation.

- **Apply Recipe**: takes an `.xlsx` in, replays a saved recipe on it, gives the changed file out. `status` is `PARTIAL` when some steps did not apply.
- **Check File**: takes an `.xlsx` in, gives back what looks wrong in its data and formulas.

## Install

Point n8n at this folder and restart it:

```sh
N8N_CUSTOM_EXTENSIONS=/path/to/sheetsmith-n8n
```

Then create a **SheetSmith API** credential with the address of your instance and a key from
**Settings → API keys**. From Docker the instance on the host is `http://host.docker.internal:8090`.
