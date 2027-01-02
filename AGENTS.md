# Instructions for agents

Write everything in English: code, comments, documentation, commit messages and
replies to the user.

## This repository is a fork

This project is a fork of IPED (`upstream`: https://github.com/sepinf-inc/IPED).
The fork (`origin`: https://github.com/renatormc/IPED) regularly merges the
upstream changes:

```powershell
git fetch upstream
git merge upstream/master
```

Every line changed in code inherited from upstream can become a conflict in
those merges. So **change the code that came from upstream as little as
possible**.

## Rules

1. **Always prefer creating new modules** over changing existing ones. Fork
   features go in their own Maven modules (like `iped-rest`), which depend on the
   upstream modules and reuse their classes.
2. **Reuse without editing.** Use inherited code through dependencies,
   composition, inheritance or registration (for example, `iped-rest` registers
   the resources of `iped.engine.webapi` without changing them). If you need
   different behavior, copy the class into the fork's module instead of changing
   the original.
3. **When changing inherited code is unavoidable**, make the smallest, most
   isolated change possible:
   - only what is needed to wire the new module in (registration in `pom.xml`,
     a dependency or jar execution in `iped-app/pom.xml`, an entry in
     `ThirdParty.txt`);
   - do not reformat, reorder imports, rename anything or fix style in upstream
     files;
   - keep the file's line endings (the checkout uses CRLF);
   - tell the user which upstream file was changed and why.
4. **Do not change `iped.engine.webapi`** (the `iped-webapi.jar` server). The
   fork's web API features live in the `iped-rest` module, with new endpoints
   under `/api`.
5. Fixes for upstream bugs belong upstream (a pull request to
   `sepinf-inc/IPED`), not only in the fork. If a local fix is needed, keep it
   small and tell the user.

## What belongs to the fork

| Path | Contents |
|---|---|
| `iped-rest/` | REST server with Swagger UI, the base of the web analyzer |
| `iped-mcp/` | MCP server (stdio) for AI agents (Claude Code, opencode...), reusing the services of `iped-rest` |
| `iped-web/` | Web analyzer frontend (React + TypeScript + Vite), client of `iped-rest` |
| `docs/` | Fork documentation (`manage-ps1.md`, `web-analyzer-plan.md`, `mcp.md`) |
| `docker/` | Commands to run the IPED jars inside a container (`iped`, `iped-rest`, `iped-mcp`) |
| `run-docker.sh` | Runs a command in the IPED container with the snapshot of `target/release` (see `docker/README.md`) |
| `.env.example` | Template of `.env`, the local settings of `run-docker.sh` |
| `manage.ps1` | Development commands (build, tests, process, analyze, servers) |
| `manage.sh` | Linux version of `manage.ps1`, with the same commands and options (keep both in sync) |
| `AGENTS.md` | This file |
| `CLAUDE.md` | Imports this file for Claude Code (`@AGENTS.md`) |

Upstream files changed by the fork (keep these changes minimal):

| File | Change |
|---|---|
| `pom.xml` | Registers the `iped-rest` and `iped-mcp` modules |
| `iped-app/pom.xml` | Depends on `iped-rest` and `iped-mcp`, builds `lib/iped-rest.jar` and `lib/iped-mcp.jar`, and the launcher `bin/IPED-McpServer.exe` |
| `ThirdParty.txt` | Swagger UI license |
| `.gitignore` | Ignores `.env` |

Keep these tables up to date when you create modules or change upstream files.

## Development

- Java 25 (Liberica Full JDK, with JavaFX). See `.\manage.ps1 env`.
- Build and run: `.\manage.ps1 help` and `docs/manage-ps1.md`. On Linux, use `./manage.sh` with the same arguments.
  - Full build: `.\manage.ps1 build`.
  - Rebuild one module: `.\manage.ps1 quick rest`.
  - REST server: `.\manage.ps1 rest -Output <processed case>`.
  - Web analyzer: `.\manage.ps1 web` (Node.js), with the REST server running.
  - MCP server for AI agents: `.\manage.ps1 mcp` opens the window that sets up a case folder for
    Claude Code, opencode or Antigravity (see `docs/mcp.md`).
- On Windows, use `mvnw.cmd`; the `mvnw` script in Git Bash fails its SHA-256 check.
- A running snapshot server locks the jars in `target\release\...\lib` and makes
  the `iped-app` build fail. Do not stop processes you did not start; ask the user.
- Web analyzer: plan, decisions and endpoints in `docs/web-analyzer-plan.md`.
