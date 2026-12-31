# MCP server (iped-mcp)

`iped-mcp` is an [MCP](https://modelcontextprotocol.io) server for processed IPED cases. AI agents such as
Claude Code, opencode, Claude Desktop, Cursor and VS Code use its tools to analyze a case from the user's
prompts: search, read, look at images, bookmark and export.

The agent's client starts the server itself and talks to it over stdio (JSON-RPC on stdin/stdout). The
server opens the case in-process with the services of `iped-rest` (`CaseIndex`, `FieldCatalog` and the
resources). No REST server needs to be running.

## Setup

Build the snapshot (`.\manage.ps1 build`, or `.\manage.ps1 quick mcp`).

### Setup window

Every case processed by this build has an `IPED-McpServer.exe` next to `IPED-SearchApp.exe` (the
release's `bin` folder is copied to the case). Double-click it: the window opens with that case filled in.
Like the analysis app, it uses the JRE in `%USERPROFILE%\.iped` or the case's `iped\jre`.

From the development snapshot:

```powershell
.\manage.ps1 mcp                          # or: .\manage.ps1 mcp -Output D:\cases\pen
# without manage.ps1:
javaw -jar <release>\lib\iped-mcp.jar --gui [--case=<dir>] [--export-dir=<dir>]
```

Choose the processed case, the export folder (default `~/IPED-exports/<case name>`) and the agent. The window
builds a PowerShell command: **Copy command** puts it on the clipboard, **Open in PowerShell** runs it in a
new window. The command changes to the export folder, which is also the agent's working folder, and starts
the agent with the server set up for that case:

| Agent | How the server is set up |
|---|---|
| Claude Code (`claude`) | `claude --mcp-config <file>`: this session only. Optionally `--allowedTools mcp__iped`, so the IPED tools run without asking each time |
| opencode (`opencode`) | `$env:OPENCODE_CONFIG = <file>`: this session only; the variable is removed when opencode exits |
| Antigravity CLI (`agy`) | `agy mcp add iped -- java -jar ...`, then `agy`. agy has no session-only option, so this registers the server `iped` for good, replacing the previous one: the last case set up wins |

The configuration files are written, when the command is copied or run, to
`%LOCALAPPDATA%\IPED\mcp\<case>-<hash>\` (one folder per case, so several cases can be open at once).
The window uses the Java it runs with and the path of its own jar.

### Other clients, or by hand

```powershell
.\manage.ps1 mcp -Print -Output D:\cases\pen    # command line + JSON for Claude Code, opencode, mcpServers
```

```powershell
# Claude Code, registered for good
claude mcp add iped -- C:\java\jdk-25\bin\java.exe -jar <release>\lib\iped-mcp.jar --case=D:\cases\pen
```

The jar runs with any Java 25. It uses the other jars of its `lib` folder (the classpath in its manifest),
so keep it there.

| Option | Meaning |
|---|---|
| `--case=<dir>` | Processed case to open; repeat it for several cases. The source id is the folder name. |
| `--sources=<json>` | File or URL with `[{"id": ..., "path": ...}]`, as in the REST server |
| `--export-dir=<dir>` | The only folder the export tools write to. Default: `~/IPED-exports` |
| `--gui` | Opens the setup window instead of the server (`--case` and `--export-dir` fill it in) |

## Tools

| Tool | What it does |
|---|---|
| `open_case` | Opens a case when the server started without `--case` (once per run) |
| `case_info` | Sources, totals, top categories, date period, bookmarks, keyword lists of the processing |
| `list_fields` | Indexed properties and metadata, with type, sortable and facetable |
| `list_categories` | Category tree with counts |
| `search_items` | Query + filters (categories, types, dates, bookmarks, parent, checked), fields, sort, paging |
| `count_values` | Facets: value counts of a field, or a date histogram |
| `get_item` | All properties and metadata, ancestors, bookmarks |
| `list_children` | Evidence tree: the roots, or the children of an item |
| `get_text` | Extracted text, in parts (`offset`, `maxChars`) |
| `find_in_text` | Snippets around the hits of terms or regexes in the text of items |
| `view_images` | Images (resized) or thumbnails as MCP image content, which the model can see |
| `read_bytes` | Hex dump of the raw content |
| `list_bookmarks`, `create_bookmark`, `add_to_bookmark`, `remove_from_bookmark`, `rename_bookmark`, `delete_bookmark` | Bookmarks, by a list of items or a whole filter |
| `set_checked` | Check or uncheck items |
| `export_files` | Content of items (and optionally their text) to a folder, with `manifest.csv` |
| `export_table` | Items of a filter to a CSV file with the chosen columns |

Items are referenced as `"<sourceID>/<id>"`, e.g. `"pen/949"`. When the client connects, the server sends
instructions (`iped-mcp/src/main/resources/iped/mcp/instructions.md`): a workflow, the query syntax and tips.
Most clients pass them to the model.

## Notes

- **Bookmarks and checked items** are saved in the case (`iped/bookmarks.iped`), the same file the
  analysis app uses. Don't change bookmarks from the analysis app and from the agent at the same time:
  whichever saves last overwrites the other's changes.
- **Exports** are written only inside `--export-dir`. The tools reject other paths, including `..`.
- **stdout carries the protocol**: the server sends everything else printed to `System.out`, and the logs
  (`iped/mcp/log4j2-mcp.xml`), to stderr.
- **Startup**: the handshake is answered at once. The case opens in the background, and the first tool
  call waits for it (a few seconds; longer on the first run after a build).
- **Privacy**: the tool results (text, metadata, images) go to the model the client uses. For cloud models,
  this means sending case content to that provider. Use a local model, or don't use the server, when the
  case must not leave the machine.

## Code layout (`iped-mcp/src/main/java/iped/mcp`)

| Class | Contents |
|---|---|
| `Main` | Options, stdout redirection, log configuration, tool list |
| `McpServer` | JSON-RPC 2.0 over stdio: `initialize`, `ping`, `tools/list`, `tools/call` |
| `CaseLoader` | Opens the cases in the background with `Sources.init` |
| `Tool`, `ToolResult`, `ToolException`, `Schema`, `Args` | Tool definition, result blocks, errors, JSON Schema, arguments |
| `gui.SetupWindow`, `gui.AgentCommands` | The setup window (Swing) and the PowerShell commands of each agent |
| `tools.*Tools` | The tools, grouped: case, search, content, bookmarks, export |

The protocol is implemented with Jackson, which the build already has (no MCP SDK dependency). Tests:
`.\manage.ps1 test mcp`.
