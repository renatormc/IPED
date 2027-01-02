# Web analyzer

Web analyzer for processed IPED cases: a React + TypeScript + Vite client of the
REST server of `iped-web`. It is the web version of the analysis app (Swing). Plan and
API: [docs/web-analyzer-plan.md](../../docs/web-analyzer-plan.md).

## Running

Two terminals, from the repository root:

```powershell
# 1. the API over a processed case (build it first: .\manage.ps1 build)
.\manage.ps1 web -Output D:\cases\pen

# 2. the web analyzer, proxying the API
.\manage.ps1 front
# open http://localhost:5173
```

`.\manage.ps1 front` runs `npm install` on the first run and then `npm run dev`.
With the API on another port: `.\manage.ps1 web -Output ... -ApiPort 9090` and
`.\manage.ps1 front -ApiPort 9090` (or set `IPED_API`, e.g.
`IPED_API=http://127.0.0.1:9090 npm run dev`).

Production build: `.\manage.ps1 front build` (or `npm run build`) writes `dist/`;
`npm run preview` serves it with the same proxy.

The build of `iped-web` includes `dist/`, if it exists, and the server then
serves the web analyzer at `/`, without Node.js:

```powershell
.\manage.ps1 quick web        # runs npm run build first (also done by .\manage.ps1 build)
.\manage.ps1 web -Output D:\cases\pen
# open http://127.0.0.1:8080/
```

Run `quick web` again after changing this folder.

## Features

| Area | What it does |
|---|---|
| Search bar | Query in the analysis app syntax, case selector (several cases), date range, checked only, clear |
| Filter chips | Active criteria, each removable |
| Categories | Category tree with counts that follow the current search; click to filter, Ctrl+click for several |
| Evidence | Evidence tree, children loaded on expansion; click lists the item's children, double click expands |
| Bookmarks | Click to filter by a bookmark, Ctrl+click for several |
| Result table | Chosen columns (Columns), sort by clicking headers, Shift+click for more sort keys, check boxes, paging, arrow keys and Space |
| Gallery | Thumbnails of the page; images without a stored thumbnail are loaded scaled |
| Toolbar | Totals (items, size, checked), check page / all, uncheck all, bookmark the checked items (or the selected one) |
| Viewer | Breadcrumb (click an ancestor to list it), download and open; tabs Preview (images, video, audio, PDF, sandboxed HTML, else text), Text (search hits highlighted), Hex (4 KB pages, offset), Metadata |

Bookmark and check box changes are saved in the case, as in the analysis app.

## Code

| Path | Contents |
|---|---|
| `src/api/` | API types (`types.ts`, mirror of the `iped.rest.model` classes) and client (`client.ts`) |
| `src/state.ts` | Filter state and its conversion to the API filter |
| `src/App.tsx` | Layout and state: filter, sort, columns, page, selection, actions |
| `src/components/` | Search bar, trees, table, gallery, viewer, column chooser, splitters |
| `src/utils/` | Formatting, highlight terms, `useAsync` (cancelled requests), stored state |
| `vite.config.ts` | Dev and preview proxy to the REST server (`IPED_API`) |

No UI library: plain React state and `fetch`. UI preferences (columns, sort,
view, pane sizes) are kept in `localStorage`.

## Known limitations

- PDF preview uses the browser's PDF viewer: if the browser is set to download
  PDFs, use **Open** or **Download**.
- Office documents, e-mails and chats are shown as extracted text (conversion
  and rendering are Phase 2 of the plan).
- Dates are shown as stored in the index, in UTC.
- Single user (local server), as decided in the plan.
