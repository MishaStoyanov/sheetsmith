# SheetSmith for MCP clients

Lets Claude Desktop, Claude Code or any other MCP client work with Excel files through your own SheetSmith.
One file, no dependencies, Node 20 or newer.

1. Start SheetSmith and create a key in **Settings → API keys**.
2. Add the server to your client:

```json
{
  "mcpServers": {
    "sheetsmith": {
      "command": "node",
      "args": ["/path/to/sheetsmith-mcp/sheetsmith-mcp.mjs"],
      "env": {
        "SHEETSMITH_URL": "http://localhost:8090",
        "SHEETSMITH_API_KEY": "ssk_..."
      }
    }
  }
}
```

| Tool | What it does | What the model sees |
|---|---|---|
| `describe_workbook` | sheets and columns | structure, under your instance's AI access mode |
| `query_workbook` | one read-only SQL query | query results; personal columns withheld |
| `check_workbook` | data and formula problems | places and kinds of problem |
| `list_recipes` | saved recipes | names and steps |
| `apply_recipe` | replays a recipe on a file | path of the new file |
| `compare_workbooks` | reconciles two files | counts and the path of the report |

Files are uploaded to your SheetSmith. Results are written as new files; nothing is overwritten.
