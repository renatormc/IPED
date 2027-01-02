# iped-web

Server to analyze cases already processed by IPED, in the browser or with an AI
agent. It is a module of this fork; it does not process evidence.

One server, on one port, offers:

| Address | What it is |
|---|---|
| `/` | **Web analyzer**: search, filters, table, gallery and viewer, like the IPED analysis app |
| `/api/...` | **REST API** used by the web analyzer |
| `/docs/` | Swagger UI, to browse and try the API |
| `/mcp` | **MCP server**, for AI agents (Claude Code, opencode...) to search, read, bookmark and export |

They work on the same open cases: a bookmark made by an agent shows up in the web
analyzer after reloading the page, and is saved in the case.

## Running

```bash
# with Docker (see ../docker/README.md)
docker/run-docker.sh web -s /path/to/storage/case

# with Java 25, from the release (on Linux, it also needs Sleuthkit installed)
./manage.sh web -Output /path/to/case        # .\manage.ps1 on Windows
```

Open http://127.0.0.1:8080/. There is no login: keep the server on `127.0.0.1`.

## The jar

The build creates one runnable jar, `lib/iped-web.jar` in the release. It uses the
other jars of that folder, so keep it there.

```bash
java -jar lib/iped-web.jar [web] -s <case>     # the server above
java -jar lib/iped-web.jar mcp -s <case>       # only MCP, over stdin/stdout
java -jar lib/iped-web.jar mcp --gui           # IPED Web window (bin/IPED-Web.exe): web server and AI agent setup for a case
```

| Option | Meaning |
|---|---|
| `-s <dir>` | Output folder of a processed case; repeat it for several. The id is the folder name |
| `--sources=<json>` | Instead of `-s`: file or URL with `[{"id": ..., "path": ...}]` |
| `--host=`, `--port=` | Where the web server listens. Default: `127.0.0.1` and `8080` |
| `--export-dir=<dir>` | Folder of the files exported by AI agents. Default: `~/IPED-exports` |

## Code

| Path | Contents |
|---|---|
| `src/main/java/iped/web` | `Main` of the jar: chooses the mode |
| `src/main/java/iped/rest` | Web server and REST API: `api` (endpoints), `model` (JSON classes), `service` (search, fields) |
| `src/main/java/iped/mcp` | MCP server: protocol, `tools` (what agents can do), `gui` (setup window) |
| `frontend/` | Web analyzer, in React + TypeScript + Vite ([README](frontend/README.md)) |

The server also has the endpoints of IPED's original web API
(`iped.engine.webapi`), reused without changing them.

## Building

```bash
./manage.sh quick web       # the frontend (Node.js), the module and the release
./manage.sh test web        # the tests
```

`build` and `quick web` of `manage.ps1`/`manage.sh` build the frontend first. A Maven build
without it (no `frontend/dist`) serves no analyzer: `/` redirects to `/docs/`.
`iped-app` packages the jar, so that its classpath is the one of the release.

## More

- [docs/mcp.md](../docs/mcp.md): MCP setup and tools
- [docs/web-analyzer-plan.md](../docs/web-analyzer-plan.md): decisions, endpoints and next phases
- [docs/manage-ps1.md](../docs/manage-ps1.md): development commands
