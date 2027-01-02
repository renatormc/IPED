# MCP server

The module `iped-web` has an [MCP](https://modelcontextprotocol.io) server for processed IPED cases. AI agents such as
Claude Code, opencode, Claude Desktop, Cursor and VS Code use its tools to analyze a case from the user's
prompts: search, read, look at images, bookmark and export.

There are two ways to run it, with the same tools:

- **In the REST server** (`/mcp`): one server for the web analyzer, the REST API and the agents, on the same
  open case. See [With the REST server](#with-the-rest-server-http).
- **On its own** (stdio): the agent's client starts the server itself and talks to it on stdin/stdout. The
  server opens the case in-process with the services of the REST API (`CaseIndex`, `FieldCatalog` and the
  resources). No REST server needs to be running.

## With the REST server (HTTP)

The `web` server serves MCP at `/mcp` (Streamable HTTP transport), on the cases it has open:

```bash
java -jar lib/iped-web.jar -s /cases/pen [--export-dir=/cases/exports]     # or: docker/run-docker.sh web -s ...
claude mcp add --transport http iped http://127.0.0.1:8080/mcp
```

opencode (`opencode.json`): `{"mcp": {"iped": {"type": "remote", "url": "http://127.0.0.1:8080/mcp"}}}`.

- Start the server before the agent. It has no `open_case` tool: the cases are the ones of the server.
- Bookmarks and check boxes are shared with the web analyzer. Reload its page to see the agent's changes.
- There is no authentication: keep the server on `127.0.0.1`. Requests from web pages of other sites are
  refused (`Origin` header).

## Setup (stdio)

Build the snapshot (`.\manage.ps1 build`, or `.\manage.ps1 quick web`).

### Setup window

Every case processed by this build has an `IPED-Web.exe` next to `IPED-SearchApp.exe` (the
release's `bin` folder is copied to the case). Double-click it: the window opens with that case filled in.
Like the analysis app, it uses the JRE in `%USERPROFILE%\.iped` or the case's `iped\jre`.

The window has two parts:

- **IPED Web (browser)**: **Start and open in browser** opens the case in a web server inside the
  window's process, on `127.0.0.1` and the first free port from 8080, and opens the web analyzer in the
  browser. The window shows the addresses of the analyzer, of MCP over HTTP (`/mcp`) and of the API
  documentation (`/docs/`). **Stop** closes the case; the case and export folder cannot change while the
  server runs. The server stops when the window closes.
- **AI agents (MCP)**: the buttons below, which set up an agent CLI in the case folder.

From the development snapshot:

```powershell
.\manage.ps1 mcp                          # or: .\manage.ps1 mcp -Output D:\cases\pen
# without manage.ps1:
javaw -jar <release>\lib\iped-web.jar mcp --gui [--case=<dir>] [--export-dir=<dir>]
```

Choose the processed case and the export folder (default `~/IPED-exports/<case name>`), then click the
button of the agent: **Set up Claude Code**, **Set up opencode** or **Set up Antigravity CLI**. The window
writes, in the **case folder**, the files that agent reads when it starts there: the MCP server `iped` for
that case, and the instructions (a short note on the case and the workflow of the server's instructions).
Then open a terminal in the case folder (**Open terminal in case folder**) and run the agent:

| Agent | Run | Files written in the case folder |
|---|---|---|
| Claude Code | `claude` | `.mcp.json` (the server), `.claude/settings.local.json` (approves the server; with the checkbox, also allows `mcp__iped`, so the IPED tools run without asking each time), `CLAUDE.md` |
| opencode | `opencode` | `opencode.json` (key `mcp`), `AGENTS.md` |
| Antigravity CLI | `agy` | `.agents/mcp_config.json` (workspace MCP servers), `AGENTS.md` |

Existing files are kept: the JSON files get only the `iped` entry (an invalid JSON file is reported, not
overwritten), and `CLAUDE.md`/`AGENTS.md` only the block between `<!-- BEGIN IPED MCP ... -->` and
`<!-- END IPED MCP -->`, replaced when the button is clicked again. The case folder must be writable.
Claude Code and Antigravity ask once to trust the folder; Antigravity loads the workspace MCP servers only
after that. The files have the path of the Java the window runs with and of its own jar: set up the case
again if the case or the IPED release moves.

**Keep the window open while you use the agent.** The server lines it writes have `--require-gui`, so the
server runs only while a setup window is open. A server started with no window open exits at once, and a
running one stops within about 2 seconds after the last window closes. Reopen the window, then restart the
agent or reconnect its MCP servers (`/mcp` in Claude Code). Each open window holds a shared lock on
`~/.iped-mcp/gui.lock`, which is released when its process ends. Any open window is enough, whatever case
it shows. Cases set up before this option existed need the button clicked again.

### Other clients, or by hand

```powershell
.\manage.ps1 mcp -Print -Output D:\cases\pen    # command line + JSON for Claude Code, opencode, mcpServers
```

```powershell
# Claude Code, registered for good
claude mcp add iped -- C:\java\jdk-25\bin\java.exe -jar <release>\lib\iped-web.jar mcp --case=D:\cases\pen
```

The jar runs with any Java 25. It uses the other jars of its `lib` folder (the classpath in its manifest),
so keep it there.

| Option | Meaning |
|---|---|
| `-s <dir>` | Processed case to open; repeat it for several cases. The source id is the folder name (`name_2`, `name_3`... if it repeats). |
| `--case=<dir>` | Same as `-s <dir>` |
| `--sources=<json>` | File or URL with `[{"id": ..., "path": ...}]`, as in the REST server |
| `--export-dir=<dir>` | The only folder the export tools write to. Default: `~/IPED-exports` |
| `--gui` | Opens the IPED Web window (web server and agent setup) instead of the server (`-s` and `--export-dir` fill it in) |
| `--require-gui` | Runs only while a setup window is open, and stops when the last one closes (written by the window) |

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
instructions (`iped-web/src/main/resources/iped/mcp/instructions.md`): a workflow, the query syntax and tips.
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

## Code layout (`iped-web/src/main/java/iped/mcp`)

| Class | Contents |
|---|---|
| `Main` | Options, stdout redirection, log configuration, tool list |
| `McpHttp` | The `/mcp` endpoint, registered by `iped.rest.Main` |
| `McpServer` | JSON-RPC 2.0 messages, and stdio: `initialize`, `ping`, `tools/list`, `tools/call` |
| `CaseLoader` | Opens the cases in the background with `Sources.init` |
| `Tool`, `ToolResult`, `ToolException`, `Schema`, `Args` | Tool definition, result blocks, errors, JSON Schema, arguments |
| `GuiLock` | The window's lock on `~/.iped-mcp/gui.lock`, checked by servers with `--require-gui` |
| `gui.SetupWindow`, `gui.AgentConfig` | The setup window (Swing) and the project files of each agent |
| `tools.*Tools` | The tools, grouped: case, search, content, bookmarks, export |

The protocol is implemented with Jackson, which the build already has (no MCP SDK dependency). Tests:
`.\manage.ps1 test web`.
