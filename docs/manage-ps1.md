# manage.ps1 — command examples

`manage.ps1` (at the repository root) wraps the Maven wrapper (`mvnw.cmd`) and the
Java commands used day to day when developing IPED on Windows. Run it from
PowerShell at the repository root:

```powershell
.\manage.ps1 <command> [options]
```

Run `.\manage.ps1 help` for the built-in help.

## Linux: manage.sh

`manage.sh` has the same commands and options, so the examples below work on
Linux with `./manage.sh` and Linux paths:

```bash
./manage.sh process -Evidence /evidence/pen.E01 -Output /cases/pen -- --nogui
./manage.sh web -Output /cases/pen -ApiPort 9090
```

Differences:

- Options also accept two dashes (`--output`) and any case.
- If `JAVA_HOME` is not set, it looks for a JDK 25 in the `PATH`, `/usr/lib/jvm`,
  `/opt`, SDKMAN, asdf, mise and `~/.jdks`, preferring one with JavaFX.
- The files of `webapi`, `web` and `mcp` that go to `%TEMP%` on Windows go to
  `$XDG_RUNTIME_DIR` (or `$TMPDIR`, or `/tmp`).
- Output can be redirected normally (`./manage.sh build > build.log 2>&1`).

## Requirements

- **JDK 25 with JavaFX**: the "Full JDK" package of Liberica.
  If `JAVA_HOME` is not set, the script looks for a JDK 25 under
  `C:\Program Files\BellSoft`, `C:\Program Files\Java` and
  `C:\Program Files\Eclipse Adoptium`, preferring a "Full" build, and uses it
  for the current session only.
- **Git**

## Module names

Commands that take modules accept names with or without the `iped-` prefix,
separated by spaces or commas. These calls are all equivalent:

```powershell
.\manage.ps1 quick engine geo
.\manage.ps1 quick iped-engine iped-geo
.\manage.ps1 quick engine,geo
```

`iped-parsers`, `iped-viewers` and `iped-carvers` are aggregators: their code is
in submodules (`iped-parsers-impl`, `iped-viewers-api`, `iped-viewers-impl`,
`iped-carvers-api`, `iped-carvers-impl`). Name the submodule by its path, for
example `parsers/iped-parsers-impl`. With Maven 3, naming only the aggregator
(`quick parsers`) rebuilds just its `pom.xml`, not the parser code.

The script stops with `Unknown module` when there is no `pom.xml` for the name.

---

## env — check the environment

Checks JDK 25, JavaFX, `JAVA_HOME` and git, and shows the project version and the
snapshot folder. It exits with code 1 if something is missing.

```powershell
.\manage.ps1 env
```

Example output:

```
JAVA_HOME : C:\java\jdk-25.0.5.1-full
Java      : 25.0.5.1
JavaFX    : OK (7 modules)
Git       : git version 2.56.1.windows.2
Version   : 4.4.0-SNAPSHOT
Snapshot  : D:\src\IPED\target\release\iped-4.4.0-SNAPSHOT
```

## build — full build

Builds the web analyzer (`iped-web\frontend`, with `npm install` on the first run and
`npm run build`; Node.js is required), then runs `mvnw install` for all modules and
assembles the runnable snapshot in `target\release\iped-<version>`. Tests are skipped
by default.

```powershell
# Full build, no tests (mvnw install -DskipTests)
.\manage.ps1 build

# Clean first (mvnw clean install -DskipTests)
.\manage.ps1 build -Clean

# Run the tests too (mvnw install)
.\manage.ps1 build -Tests

# Clean build with tests
.\manage.ps1 build -Clean -Tests
```

The first build needs network access to download dependencies. `quick`, `deps`
and `test` run Maven offline (`-o`), so run `build` at least once before them.

## quick — rebuild only some modules

Rebuilds the given modules plus `iped-app`, which assembles the snapshot.
With `web`, it builds the web analyzer first, as `build` does.
It runs offline and skips tests. Use it after changing code in one or two modules
when no other module depends on the change.

```powershell
# After editing a parser
.\manage.ps1 quick parsers/iped-parsers-impl

# After editing the engine and a viewer
.\manage.ps1 quick engine viewers/iped-viewers-impl

# Only re-assemble the snapshot (e.g. after changing resources in iped-app)
.\manage.ps1 quick app
```

Equivalent Maven call for `quick engine`:

```powershell
mvnw.cmd install -o -DskipTests -pl iped-engine,iped-app
```

## deps — rebuild modules and everything that depends on them

Rebuilds the given modules and every module that depends on them (`-amd`),
offline and without tests. Use it after changing an API that other modules use.

```powershell
# After changing iped-api: rebuilds api and all modules depending on it
.\manage.ps1 deps api

# After changing iped-utils
.\manage.ps1 deps utils
```

Equivalent Maven call for `deps api`:

```powershell
mvnw.cmd install -o -DskipTests -pl iped-api -amd
```

## test — run tests

Runs the tests of one or more modules, offline. `-Test` selects one test class
or method; the syntax is Surefire's `-Dtest`.

```powershell
# All tests of a module
.\manage.ps1 test engine

# A single test class
.\manage.ps1 test parsers/iped-parsers-impl -Test WhatsAppParserTest

# A single test method
.\manage.ps1 test parsers/iped-parsers-impl -Test WhatsAppParserTest#testWhatsAppParserAndroid

# Several classes, using a wildcard
.\manage.ps1 test engine -Test "Search*Test"
```

## process — process evidence with the snapshot

Runs `iped.jar` from `target\release\iped-<version>` (build it first) with
`-d <evidence> -o <output>`. Arguments after `--` go to IPED unchanged.

```powershell
# Process an E01 image
.\manage.ps1 process -Evidence D:\evidence\pen.E01 -Output D:\cases\pen

# Process a folder
.\manage.ps1 process -Evidence D:\evidence\exported_files -Output D:\cases\folder

# Pass extra IPED options after --
.\manage.ps1 process -Evidence D:\evidence\pen.E01 -Output D:\cases\pen -- --nogui
.\manage.ps1 process -Evidence D:\evidence\pen.E01 -Output D:\cases\pen -- -profile forensic

# Process with the debugger attached (Eclipse listening on port 5005)
.\manage.ps1 process -Evidence D:\evidence\pen.E01 -Output D:\cases\pen -Jdwp

# Debugger on another port
.\manage.ps1 process -Evidence D:\evidence\pen.E01 -Output D:\cases\pen -Jdwp -Port 8000
```

## analyze — open the analysis app of a case

Starts `<case>\iped\lib\iped-search-app.jar`, the analysis app **stored in the
case**. A case keeps the IPED version that processed it. To test your build,
process the evidence again with `process` first.

```powershell
# Open a processed case
.\manage.ps1 analyze -Output D:\cases\pen

# Open it with the debugger attached
.\manage.ps1 analyze -Output D:\cases\pen -Jdwp
.\manage.ps1 analyze -Output D:\cases\pen -Jdwp -Port 8000
```

A case processed by an older IPED (for example 4.3.1, built for Java 11) shows a
"Java version 25 not tested" dialog and may log errors when it runs on Java 25.

## webapi — serve the web API of processed cases

Starts the IPED REST API (`lib\iped-webapi.jar` from the snapshot in
`target\release`, so build it first) over one or more processed cases.
Unlike `analyze`, it uses **your build**, not the jars stored in the case.

The API reads the list of cases from a JSON file or URL in the format
`[{"id": "<source id>", "path": "<case dir>"}]`. With `-Output`, the script writes
that file to `%TEMP%\iped-webapi-sources-<folder>.json` for you, using the case
folder name as the source id.

| Option | Default | Description |
|---|---|---|
| `-Output <dir>` | | Processed case to serve (the folder that contains `iped\index`) |
| `-Sources <json\|url>` | | JSON file or URL listing the cases, for several cases or custom ids |
| `-ApiHost <host>` | `127.0.0.1` | Interface to listen on; `0.0.0.0` exposes it on the network |
| `-ApiPort <port>` | `8080` | HTTP port of the API |
| `-Jdwp` / `-Port` | `5005` | Attach the debugger (see below) |

Give either `-Output` or `-Sources`. The server runs until you press Ctrl+C.

```powershell
# Serve one case on http://127.0.0.1:8080
.\manage.ps1 webapi -Output D:\cases\pen

# Another port
.\manage.ps1 webapi -Output D:\cases\pen -ApiPort 9090

# Listen on all interfaces (reachable from other machines: the API has no authentication)
.\manage.ps1 webapi -Output D:\cases\pen -ApiHost 0.0.0.0

# Debug the API from Eclipse
.\manage.ps1 webapi -Output D:\cases\pen -Jdwp
```

Several cases at once, with your own source ids:

```powershell
@'
[
  {"id": "pen",   "path": "D:\\cases\\pen"},
  {"id": "phone", "path": "D:\\cases\\phone"}
]
'@ | Set-Content -Encoding ascii D:\cases\sources.json

.\manage.ps1 webapi -Sources D:\cases\sources.json
```

Save the JSON without a BOM (`-Encoding ascii`, or UTF-8 without BOM).
`-Encoding utf8` in Windows PowerShell adds a BOM, and the API's JSON parser
rejects it.

Querying the API once the console shows `Jersey app started`:

```powershell
# List the cases
curl.exe http://127.0.0.1:8080/sources

# Search all cases (Lucene syntax)
curl.exe "http://127.0.0.1:8080/search?q=laudo"

# Metadata of document 37 in source "pen"
curl.exe http://127.0.0.1:8080/sources/pen/docs/37

# API description (Swagger 2.0); "/" redirects here
curl.exe http://127.0.0.1:8080/swagger.json
```

At startup the console may show `JEP not found, all python modules were
disabled` with an `UnsatisfiedLinkError` stack trace. The API still works, but
the Python modules are disabled.

## web — serve the web analyzer, the REST API and MCP

Starts the new REST API server (module `iped-web`,
`lib\iped-web.jar`). It takes the same options as `webapi` and serves the same
endpoints, plus:

- **Swagger UI** at `/docs/`, an interactive page to browse and call the
  endpoints. It is bundled (webjar), so it works offline.
- **Web analyzer** at `/`, if it was built before the module (see
  [front](#front--develop-the-web-analyzer)); otherwise `/` redirects to `/docs/`.
- The spec at `/swagger.json`, as in `webapi`.
- **MCP** for AI agents at `/mcp` (same module): see [mcp.md](mcp.md).
- New endpoints under `/api` (package `iped.rest`): see
  [web-analyzer-plan.md](web-analyzer-plan.md).

`webapi` and its module (`iped.engine.webapi`) stay unchanged.

```powershell
# Serve one case; open http://127.0.0.1:8080/ in the browser
.\manage.ps1 web -Output D:\cases\pen

# Folder of the files exported by AI agents (default: ~/IPED-exports)
.\manage.ps1 web -Output D:\cases\pen -ExportDir D:\exports

# Several cases, another port
.\manage.ps1 web -Sources D:\cases\sources.json -ApiPort 9090

# Debug from Eclipse
.\manage.ps1 web -Output D:\cases\pen -Jdwp
```

The server is ready when the console shows `IPED REST API started`.
You can run `webapi` and `web` at the same time on different ports.

After changing only the `iped-web` code, a quick rebuild is enough:

```powershell
.\manage.ps1 quick web
```

## mcp — set up the MCP server for AI agents

The MCP server (module `iped-web`, `lib\iped-web.jar mcp`) is started by
the agent's client, so this command does not start it. It opens a window with
one button per agent (Claude Code, opencode, Antigravity): it writes that
agent's MCP configuration and instructions in the case folder, so the agent
started in a terminal there already has the server of the case.
See [mcp.md](mcp.md).

```powershell
# Open the window
.\manage.ps1 mcp

# Open it with the case and the export folder filled in
.\manage.ps1 mcp -Output D:\cases\pen -ExportDir D:\exports\pen

# Print the command line and the client configuration (JSON) instead
.\manage.ps1 mcp -Print -Output D:\cases\pen
```

After changing only the `iped-web` code: `.\manage.ps1 quick web`. Tests:
`.\manage.ps1 test web`.

## front — develop the web analyzer

Starts the web analyzer (`iped-web\frontend`, React + Vite) at http://localhost:5173,
proxying a running `web` server. Needs Node.js; the first run does
`npm install`.

```powershell
# terminal 1: the API
.\manage.ps1 web -Output D:\cases\pen

# terminal 2: the web analyzer
.\manage.ps1 front

# API on another port
.\manage.ps1 web -Output D:\cases\pen -ApiPort 9090
.\manage.ps1 front -ApiPort 9090

# put it in iped-web (builds it into iped-web\frontend\dist first):
# the 'web' server serves it at /, without Node.js
.\manage.ps1 quick web

# only the production build into iped-web\frontend\dist
.\manage.ps1 front build
```

See [iped-web/frontend/README.md](../iped-web/frontend/README.md).

## release — open the snapshot folder

Opens `target\release\iped-<version>` in Explorer.

```powershell
.\manage.ps1 release
```

## clean — delete build outputs

Runs `mvnw clean`.

```powershell
.\manage.ps1 clean
```

---

## Debugging with -Jdwp

`-Jdwp` adds
`-agentlib:jdwp=transport=dt_socket,server=n,suspend=n,address=<Port>`, so the
JVM **connects to** the debugger instead of waiting for it. Before running the
command, start a listening debug configuration in Eclipse:
"Remote Java Application", connection type *Socket Listen*, port 5005 (or the
one given with `-Port`), connection limit 2. See [ECLIPSE.md](../ECLIPSE.md).

## Typical workflows

Edit a parser and test it on real evidence:

```powershell
.\manage.ps1 quick parsers/iped-parsers-impl
.\manage.ps1 process -Evidence D:\evidence\pen.E01 -Output D:\cases\pen
.\manage.ps1 analyze -Output D:\cases\pen
```

Change a shared API and run the affected tests:

```powershell
.\manage.ps1 deps api
.\manage.ps1 test engine
```

Fresh checkout:

```powershell
.\manage.ps1 env
.\manage.ps1 build
```

## Known issue: redirecting output

The script sets `$ErrorActionPreference = 'Stop'`. In Windows PowerShell 5.1,
when a command's output is redirected (for example
`.\manage.ps1 build *> build.log`), each stderr line of Maven or Java becomes an
error that stops the script. Harmless warnings trigger it too, such as the
`sun.misc.Unsafe` deprecation warning or "Java version 25 not tested".
Run the commands without redirection, or call `mvnw.cmd` directly when you need
a log:

```powershell
& .\mvnw.cmd install -DskipTests -B *> build.log
```
