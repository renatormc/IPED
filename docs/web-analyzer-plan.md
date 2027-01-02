# Web analyzer: plan and REST API

Goal: a web version of the analysis app (today a Swing desktop app,
`iped-app/src/main/java/iped/app/ui`), with the same features.

## Decisions

| Topic | Decision | Why |
|---|---|---|
| Users | Local: one examiner, one server, their own case | No login, sessions or concurrent writes for now |
| Backend | Module `iped-web`, JAX-RS (Jersey) + Grizzly, already used by IPED | No second HTTP stack; Spring Boot needs `jakarta.*` while IPED uses `javax.ws.rs` |
| API docs | swagger-core (Swagger 2.0) + Swagger UI at `/docs/` | Already a dependency; the spec can generate the TypeScript client |
| Frontend | React + TypeScript + Vite, folder `iped-web/frontend/` (see its README) | Consumes `/swagger.json`; served by the REST server at `/`, if built before the module |
| Original web API | `iped.engine.webapi` and `iped-webapi.jar` stay unchanged | `iped-web` registers its resources as they are; new endpoints go under `/api` |

If the server becomes multi-user, revisit: login, per-session state (checked
items and selection are global today) and concurrent bookmark writes.

## Running

```powershell
.\manage.ps1 build                 # or: .\manage.ps1 quick web
.\manage.ps1 web -Output D:\cases\pen
# Swagger UI: http://127.0.0.1:8080/docs/

# web analyzer, in another terminal
.\manage.ps1 front
# http://localhost:5173
```

### Frontend development (Vite)

Proxy the API in `vite.config.ts`, so the browser sees one origin and no CORS
setup is needed:

```ts
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': 'http://127.0.0.1:8080',
      // endpoints of the original web API, used for content, text and thumbnails
      '/sources': 'http://127.0.0.1:8080',
      '/search': 'http://127.0.0.1:8080',
      '/bookmarks': 'http://127.0.0.1:8080',
      '/selection': 'http://127.0.0.1:8080',
      '/swagger.json': 'http://127.0.0.1:8080',
    },
  },
})
```

Generate a typed client from the spec (Swagger 2.0), e.g. with
[swagger-typescript-api](https://github.com/acacode/swagger-typescript-api):

```powershell
npx swagger-typescript-api generate -p http://127.0.0.1:8080/swagger.json -o src/api -n iped.ts
```

## Phases

Each phase delivers endpoints the frontend can use right away.

| Phase | Scope | Status |
|---|---|---|
| 1. Navigation and table | Fields, result table (filter, multi-key sort, columns, paging, total size), facets and date histograms, category tree, evidence tree, item details | **Done** |
| 2. Viewers | ~~Content with HTTP Range (video/audio seek)~~ (done: `/api/.../content`), text with hit positions for highlighting, hex view by byte range, preview conversion (Office to PDF via LibreOffice, chats/e-mails HTML), gallery thumbnails in batch | |
| 3. Relations | Parent, subitems, referenced by / referencing, duplicates (same hash), similar images, similar faces | |
| 4. State and analysis | Bookmarks (colors, comments, shortcuts), checked items, timeline (`TimelineResults`), map (`iped-geo`), communication graph, AI features | |
| 5. Output | Export files / ZIP, CSV of the table, HTML report, keyword lists, indexed terms | |
| Frontend | `iped-web/frontend`: search, filters, category / evidence / bookmark trees, table, gallery, viewer (preview, text, hex, metadata), check boxes and bookmarks | **First version** |

## Phase 1 endpoints

All new endpoints are under `/api`. Items are identified by
`{sourceID, id}`, the source (case) id from `/sources` and the item id in it.

| Method and path | Purpose |
|---|---|
| `GET /api/fields` | Indexed fields: `name`, `type` (string, integer, real, date, boolean), `basic`, `sortable`, `facetable` |
| `POST /api/items/query` | Result table page |
| `POST /api/items/facets` | Value counts of a field for a filter |
| `GET /api/categories?sourceID=` | Category tree with counts (`name` to filter, `label` to display) |
| `GET /api/sources/{sourceID}/tree` | Evidence roots |
| `GET /api/sources/{sourceID}/items/{id}/children?containersOnly=true&offset=&limit=` | Tree children, in name order |
| `GET /api/sources/{sourceID}/items/{id}` | All properties and metadata, parent, ancestors (root first), checked, bookmarks |
| `GET /api/sources/{sourceID}/items/{id}/content?download=` | Raw content, inline by default, with HTTP Range (206) for media seeking and the hex view |

### Filter (`ItemFilter`), shared by query and facets

```json
{
  "q": "laudo AND ext:pdf",
  "sourceID": "pen",
  "categories": ["Documents"],
  "contentTypes": ["application/pdf"],
  "types": ["pdf"],
  "dateField": "modified", "dateFrom": "2024-01-01", "dateTo": "2024-12-31",
  "parent": {"sourceID": "pen", "id": 943},
  "containersOnly": false,
  "bookmarks": ["Relevant"],
  "checkedOnly": false
}
```

All fields are optional; criteria combine with AND, values of a list with OR.
`q` uses the search syntax of the analysis app. `parent` lists direct children,
which is what the table shows when a tree node is clicked.

### Query

```json
POST /api/items/query
{
  "categories": ["Documents"],
  "sort": [{"field": "category"}, {"field": "name", "desc": true}],
  "fields": ["name", "category", "size", "modified"],
  "offset": 0, "limit": 100
}
```

```json
{
  "total": 14, "totalSize": 75230000, "offset": 0,
  "rows": [
    {"sourceID": "pen", "id": 949,
     "values": {"name": ["vestigios.pdf"], "category": ["PDF Documents"], "size": ["40211"]},
     "checked": false, "bookmarks": []}
  ]
}
```

- Values are strings as stored in the index (dates ISO-8601 UTC); format them
  in the frontend using the field `type` from `/api/fields`. Fields without a
  value are omitted.
- Up to 5 sort keys; ties keep index order. The first sort by a field loads its
  sort keys for the whole index (slower), the next ones are fast.
- `limit` 1 to 1000 (default 100). Without `fields`: name, type, size,
  category, modified, path.

### Facets

```json
POST /api/items/facets
{"q": "laudo", "field": "category"}
→ {"field": "category", "total": 6, "missing": 0, "otherValues": 0,
   "values": [{"value": "Text Documents", "count": 3}, {"value": "Other Texts", "count": 2}]}

POST /api/items/facets
{"field": "modified", "granularity": "year"}
→ values in date order: [{"value": "2019", "count": 335}, {"value": "2021", "count": 91}, ...]
```

Category counts are per leaf category as indexed; add them up along the tree of
`/api/categories` for parent counts.

### Errors

`400` (invalid filter, field, sort, page or query) and `404` (source or item
not found) return a `text/plain` message naming the problem.

## Code layout (`iped-web/src/main/java/iped/rest`)

| Package | Contents |
|---|---|
| `iped.rest` | `Main` (server, Swagger UI, web analyzer, `/mcp`), `Root` (`/` → web analyzer, or `/docs/` if it is not in the build), `CaseFolders` (the `-s` option) |
| `iped.rest.api` | JAX-RS resources (`*Resource`), registered and documented automatically |
| `iped.rest.model` | Request and response DTOs (Swagger models) |
| `iped.rest.service` | `CaseIndex` (search, sort, stored fields), `FieldCatalog` (fields, facets), `BookmarkLock` (one bookmark change at a time), `ApiErrors` |

Engine features reused: `QueryBuilder` and `IPEDSearcher` (search),
`DocValuesSortKeys` (the sort of the result table), `IPEDSource.getCategoryTree()`,
the evidence tree queries of `TreeViewModel`, and `IMultiBookmarks`.
