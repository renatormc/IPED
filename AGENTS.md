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
   features go in their own Maven modules (like `iped-web`), which depend on the
   upstream modules and reuse their classes.
2. **Reuse without editing.** Use inherited code through dependencies,
   composition, inheritance or registration (for example, `iped-web` registers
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
   fork's web API features live in the `iped-web` module, with new endpoints
   under `/api`.
5. Fixes for upstream bugs belong upstream (a pull request to
   `sepinf-inc/IPED`), not only in the fork. If a local fix is needed, keep it
   small and tell the user.

## What belongs to the fork

| Path | Contents |
|---|---|
| `iped-web/` | Server for processed cases: REST API with Swagger UI (package `iped.rest`) and MCP for AI agents such as Claude Code and opencode (package `iped.mcp`), at `/mcp` of the REST server or over stdio. One runnable jar, `lib/iped-web.jar [web\|mcp]`. See `iped-web/README.md` |
| `iped-web/frontend/` | Web analyzer frontend (React + TypeScript + Vite), client of the REST API, which serves its build at `/` |
| `docs/` | Fork documentation (`manage-ps1.md`, `web-analyzer-plan.md`, `mcp.md`) |
| `docker/` | Commands to run the IPED jars inside a container (`iped`, `iped-web`, `iped-mcp`) |
| `docker/run-docker.sh` | Runs a command in the IPED container with the snapshot of `target/release` (see `docker/README.md`) |
| `.env.example` | Template of `.env`, the local settings of `docker/run-docker.sh` |
| `manage.ps1` | Development commands (build, tests, process, analyze, servers) |
| `manage.sh` | Linux version of `manage.ps1`, with the same commands and options (keep both in sync) |
| `AGENTS.md` | This file |
| `CLAUDE.md` | Imports this file for Claude Code (`@AGENTS.md`) |

Upstream files changed by the fork (keep these changes minimal):

| File | Change |
|---|---|
| `pom.xml` | Registers the `iped-web` module |
| `iped-app/pom.xml` | Depends on `iped-web`, builds `lib/iped-web.jar` from its classes (instead of copying the module jar) and the launcher `bin/IPED-Web.exe` (IPED Web window: web server of the case and MCP setup for AI agents) |
| `ThirdParty.txt` | Swagger UI and React licenses |
| `.gitignore` | Ignores `.env` |

Keep these tables up to date when you create modules or change upstream files.

## Development

- Java 25 (Liberica Full JDK, with JavaFX). See `.\manage.ps1 env`.
- Build and run: `.\manage.ps1 help` and `docs/manage-ps1.md`. On Linux, use `./manage.sh` with the same arguments.
  - Full build: `.\manage.ps1 build`.
  - Rebuild one module: `.\manage.ps1 quick web`.
  - Server (web analyzer, REST API and MCP): `.\manage.ps1 web -Output <processed case>`.
  - Frontend: `.\manage.ps1 front` (Node.js) to develop it with the server running. `build` and
    `quick web` build it first (`npm run build`) and put it in the jar; they fail without Node.js.
  - MCP server for AI agents: `.\manage.ps1 mcp` opens the window that sets up a case folder for
    Claude Code, opencode or Antigravity (see `docs/mcp.md`).
- On Windows, use `mvnw.cmd`; the `mvnw` script in Git Bash fails its SHA-256 check.
- A running snapshot server locks the jars in `target\release\...\lib` and makes
  the `iped-app` build fail. Do not stop processes you did not start; ask the user.
- Web analyzer: plan, decisions and endpoints in `docs/web-analyzer-plan.md`.
