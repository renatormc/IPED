import { useCallback, useEffect, useMemo, useState } from 'react'
import { api, refKey } from './api/client'
import type { ItemFilter, ItemRef, ItemRow, SortSpec, TreeNode } from './api/types'
import { BookmarkList } from './components/BookmarkList'
import { BookmarkMenu } from './components/BookmarkMenu'
import { CategoryTree } from './components/CategoryTree'
import { ColumnChooser } from './components/ColumnChooser'
import { EvidenceTree } from './components/EvidenceTree'
import { FilterChips } from './components/FilterChips'
import { Gallery } from './components/Gallery'
import { ItemViewer } from './components/ItemViewer'
import { ResultTable } from './components/ResultTable'
import { SearchBar } from './components/SearchBar'
import { Splitter } from './components/Splitter'
import { DEFAULT_COLUMNS, PAGE_SIZE, emptyFilter, hasNonCategoryCriteria, toItemFilter, type Filter } from './state'
import { formatCount, formatSize } from './utils/format'
import { useAsync, useStoredState } from './utils/useAsync'

type SideTab = 'categories' | 'evidence' | 'bookmarks'
type View = 'table' | 'gallery'

/** All items matching a filter, read in pages (for actions on checked items). */
async function collectRefs(filter: ItemFilter): Promise<ItemRef[]> {
  const refs: ItemRef[] = []
  for (let offset = 0; ; offset += 1000) {
    const page = await api.query({ ...filter, fields: ['id'], offset, limit: 1000 })
    refs.push(...page.rows.map((r) => ({ sourceID: r.sourceID, id: r.id })))
    if (offset + 1000 >= page.total) return refs
  }
}

/** A pane size kept in localStorage. */
function usePaneSize(key: string, initial: number, min: number, max: () => number) {
  const [size, setSize] = useState(() => Number(localStorage.getItem(key)) || initial)
  useEffect(() => localStorage.setItem(key, String(size)), [key, size])
  const resize = useCallback(
    (delta: number) => setSize((s) => Math.max(min, Math.min(max(), s + delta))),
    [min, max],
  )
  return [size, resize] as const
}

export default function App() {
  const sources = useAsync((signal) => api.sources(signal), [])
  const fields = useAsync((signal) => api.fields(signal), [])
  const fieldMap = useMemo(() => new Map((fields.data ?? []).map((f) => [f.name, f])), [fields.data])

  const [filter, setFilter] = useState<Filter>(emptyFilter)
  const [sort, setSort] = useStoredState<SortSpec[]>('iped.sort', [])
  const [columns, setColumns] = useStoredState<string[]>('iped.columns', DEFAULT_COLUMNS)
  const [view, setView] = useStoredState<View>('iped.view', 'table')
  const [sideTab, setSideTab] = useStoredState<SideTab>('iped.sideTab', 'categories')
  const [offset, setOffset] = useState(0)
  const [selected, setSelected] = useState<ItemRef>()
  const [revealPath, setRevealPath] = useState<TreeNode[]>()
  const [showColumns, setShowColumns] = useState(false)
  // reload of the table after bookmarks change; check boxes are updated in place
  const [revision, setRevision] = useState(0)
  const [checkRevision, setCheckRevision] = useState(0)
  const [checkedOverride, setCheckedOverride] = useState<Map<string, boolean>>(new Map())
  const [actionError, setActionError] = useState('')

  const [sidebarWidth, resizeSidebar] = usePaneSize('iped.sidebarWidth', 300, 180, () => window.innerWidth / 2)
  const [viewerHeight, resizeViewer] = usePaneSize('iped.viewerHeight', 380, 120, () => window.innerHeight - 200)

  const updateFilter = useCallback((patch: Partial<Filter>) => {
    setFilter((f) => ({ ...f, ...patch }))
    setOffset(0)
  }, [])

  // drop columns of fields this case does not have (e.g. saved from another case)
  const shownColumns = useMemo(
    () => (fields.data ? columns.filter((c) => fieldMap.has(c)) : columns),
    [columns, fieldMap, fields.data],
  )
  const queryFields = useMemo(() => [...new Set([...shownColumns, 'name', 'type'])], [shownColumns])
  const apiFilter = useMemo(() => toItemFilter(filter), [filter])
  const validSort = useMemo(() => sort.filter((s) => !fields.data || fieldMap.get(s.field)?.sortable), [sort, fieldMap, fields.data])

  const page = useAsync(
    fields.data
      ? (signal) => api.query({ ...apiFilter, sort: validSort, fields: queryFields, offset, limit: PAGE_SIZE }, signal)
      : null,
    [JSON.stringify(apiFilter), JSON.stringify(validSort), queryFields.join(), offset, revision, !!fields.data],
  )
  useEffect(() => setCheckedOverride(new Map()), [page.data])

  const rows: ItemRow[] = useMemo(
    () =>
      (page.data?.rows ?? []).map((r) => {
        const override = checkedOverride.get(refKey(r))
        return override === undefined ? r : { ...r, checked: override }
      }),
    [page.data, checkedOverride],
  )

  const bookmarks = useAsync((signal) => api.bookmarks(signal), [revision])
  const checkedCount = useAsync(
    (signal) => api.query({ checkedOnly: true, fields: ['id'], limit: 1 }, signal).then((p) => p.total),
    [checkRevision, revision],
  )

  const run = async (action: () => Promise<void>) => {
    setActionError('')
    try {
      await action()
    } catch (e) {
      setActionError(e instanceof Error ? e.message : String(e))
    }
  }

  const setChecked = (targets: ItemRow[], checked: boolean) =>
    run(async () => {
      await api.setChecked(targets, checked)
      setCheckedOverride((prev) => {
        const next = new Map(prev)
        targets.forEach((t) => next.set(refKey(t), checked))
        return next
      })
      setCheckRevision((r) => r + 1)
      if (filter.checkedOnly) setRevision((r) => r + 1)
    })

  const uncheckAll = () =>
    run(async () => {
      const refs = await collectRefs({ checkedOnly: true })
      if (refs.length) await api.setChecked(refs, false)
      setRevision((r) => r + 1)
    })

  const checkAllResults = () =>
    run(async () => {
      const total = page.data?.total ?? 0
      if (total > 10000 && !confirm(`Check all ${formatCount(total)} items?`)) return
      const refs = await collectRefs(apiFilter)
      if (refs.length) await api.setChecked(refs, true)
      setRevision((r) => r + 1)
    })

  const applyBookmark = async (bookmark: string, remove: boolean) => {
    const targets = (checkedCount.data ?? 0) > 0 ? await collectRefs({ checkedOnly: true }) : selected ? [selected] : []
    if (targets.length === 0) return
    if (remove) {
      await api.removeFromBookmark(bookmark, targets)
    } else {
      if (!bookmarks.data?.includes(bookmark)) await api.createBookmark(bookmark)
      await api.addToBookmark(bookmark, targets)
    }
    setRevision((r) => r + 1)
  }

  const onSort = (field: string, additive: boolean) => {
    const existing = validSort.find((s) => s.field === field)
    if (additive) {
      setSort(
        existing
          ? validSort.map((s) => (s.field === field ? { ...s, desc: !s.desc } : s))
          : [...validSort, { field, desc: false }],
      )
    } else if (existing && validSort.length === 1) {
      setSort(existing.desc ? [] : [{ field, desc: true }])
    } else {
      setSort([{ field, desc: false }])
    }
    setOffset(0)
  }

  const toggleIn = (list: string[], name: string, additive: boolean) => {
    if (!name) return []
    if (additive) return list.includes(name) ? list.filter((x) => x !== name) : [...list, name]
    return list.length === 1 && list[0] === name ? [] : [name]
  }

  const openFolder = (node: TreeNode, path: TreeNode[]) => {
    updateFilter({ parent: node })
    setSideTab('evidence')
    setRevealPath(path)
  }

  const total = page.data?.total ?? 0
  const checked = checkedCount.data ?? 0
  const bookmarkTarget = checked > 0 ? `${formatCount(checked)} checked items` : selected ? 'the selected item' : 'no item'

  if (sources.error) {
    return (
      <div className="fatal">
        <h1>IPED Web Analyzer</h1>
        <p>Cannot reach the iped-rest server: {sources.error.message}</p>
        <p>
          Start it with <code>.\manage.ps1 rest -Output &lt;processed case&gt;</code> and reload.
        </p>
      </div>
    )
  }

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">IPED</div>
        <SearchBar
          filter={filter}
          sources={sources.data ?? []}
          onChange={updateFilter}
          onClear={() => {
            setFilter(emptyFilter)
            setOffset(0)
          }}
        />
      </header>
      <FilterChips filter={filter} onChange={updateFilter} />
      <div className="main">
        <aside className="sidebar" style={{ width: sidebarWidth }}>
          <div className="tabs">
            {(['categories', 'evidence', 'bookmarks'] as SideTab[]).map((t) => (
              <button key={t} className={sideTab === t ? 'active' : undefined} onClick={() => setSideTab(t)}>
                {t === 'categories' ? 'Categories' : t === 'evidence' ? 'Evidence' : 'Bookmarks'}
              </button>
            ))}
          </div>
          {/* panels stay mounted, so trees keep their expanded nodes across tabs */}
          <div className="sidebar-body" hidden={sideTab !== 'categories'}>
            <CategoryTree
              sourceID={filter.sourceID}
              countFilter={hasNonCategoryCriteria(filter) ? toItemFilter(filter, { withCategories: false }) : null}
              selected={filter.categories}
              onSelect={(name, additive) => updateFilter({ categories: toggleIn(filter.categories, name, additive) })}
            />
          </div>
          <div className="sidebar-body" hidden={sideTab !== 'evidence'}>
            {sources.data && (
              <EvidenceTree
                sources={filter.sourceID ? sources.data.filter((s) => s.id === filter.sourceID) : sources.data}
                selected={filter.parent}
                revealPath={revealPath}
                onSelect={(node) => updateFilter({ parent: node })}
              />
            )}
          </div>
          <div className="sidebar-body" hidden={sideTab !== 'bookmarks'}>
            <BookmarkList
              bookmarks={bookmarks.data}
              error={bookmarks.error}
              selected={filter.bookmarks}
              onSelect={(name, additive) => updateFilter({ bookmarks: toggleIn(filter.bookmarks, name, additive) })}
            />
          </div>
        </aside>
        <Splitter direction="horizontal" onResize={resizeSidebar} />
        <section className="content">
          <div className="results-pane">
            <div className="toolbar">
              <span className="result-count">
                {page.loading ? 'Searching...' : `${formatCount(total)} items`}
                {page.data && <span className="muted"> · {formatSize(page.data.totalSize)}</span>}
                <span className="muted"> · {formatCount(checked)} checked</span>
              </span>
              <div className="toolbar-actions">
                <div className="segmented">
                  <button className={view === 'table' ? 'active' : undefined} onClick={() => setView('table')}>
                    Table
                  </button>
                  <button className={view === 'gallery' ? 'active' : undefined} onClick={() => setView('gallery')}>
                    Gallery
                  </button>
                </div>
                <button onClick={() => setShowColumns(true)} disabled={!fields.data}>
                  Columns
                </button>
                <button onClick={() => setChecked(rows, true)} disabled={rows.length === 0}>
                  Check page
                </button>
                <button onClick={checkAllResults} disabled={total === 0}>
                  Check all
                </button>
                <button onClick={uncheckAll} disabled={checked === 0}>
                  Uncheck all
                </button>
                <BookmarkMenu
                  bookmarks={bookmarks.data ?? []}
                  target={bookmarkTarget}
                  disabled={checked === 0 && !selected}
                  onApply={applyBookmark}
                />
              </div>
            </div>
            {actionError && (
              <div className="banner error">
                {actionError} <button onClick={() => setActionError('')}>✕</button>
              </div>
            )}
            {page.error && <div className="banner error">{page.error.message}</div>}
            <div className="results-body">
              {view === 'table' ? (
                <ResultTable
                  rows={rows}
                  offset={offset}
                  columns={shownColumns}
                  fields={fieldMap}
                  sort={validSort}
                  selected={selected}
                  onSort={onSort}
                  onSelect={(r) => setSelected({ sourceID: r.sourceID, id: r.id })}
                  onToggleCheck={(r) => setChecked([r], !r.checked)}
                />
              ) : (
                <Gallery
                  rows={rows}
                  selected={selected}
                  onSelect={(r) => setSelected({ sourceID: r.sourceID, id: r.id })}
                  onToggleCheck={(r) => setChecked([r], !r.checked)}
                />
              )}
              {page.data && total === 0 && <div className="panel-message">No items match the filter.</div>}
            </div>
            <Pager offset={offset} total={total} onChange={setOffset} />
          </div>
          <Splitter direction="vertical" onResize={(d) => resizeViewer(-d)} />
          <div className="viewer-pane" style={{ height: viewerHeight }}>
            <ItemViewer item={selected} q={filter.q} fields={fieldMap} onOpenFolder={openFolder} />
          </div>
        </section>
      </div>
      {showColumns && fields.data && (
        <ColumnChooser
          fields={fields.data}
          columns={shownColumns}
          onChange={setColumns}
          onClose={() => setShowColumns(false)}
        />
      )}
    </div>
  )
}

function Pager({ offset, total, onChange }: { offset: number; total: number; onChange: (offset: number) => void }) {
  if (total <= PAGE_SIZE) return null
  const pageIndex = Math.floor(offset / PAGE_SIZE)
  const pages = Math.ceil(total / PAGE_SIZE)
  const go = (p: number) => onChange(Math.max(0, Math.min(pages - 1, p)) * PAGE_SIZE)
  return (
    <div className="pager">
      <button disabled={pageIndex === 0} onClick={() => go(0)}>
        «
      </button>
      <button disabled={pageIndex === 0} onClick={() => go(pageIndex - 1)}>
        ‹
      </button>
      <span>
        Page{' '}
        <input
          key={pageIndex}
          defaultValue={pageIndex + 1}
          onKeyDown={(e) => e.key === 'Enter' && go(Number((e.target as HTMLInputElement).value) - 1)}
        />{' '}
        of {formatCount(pages)}
      </span>
      <button disabled={pageIndex >= pages - 1} onClick={() => go(pageIndex + 1)}>
        ›
      </button>
      <button disabled={pageIndex >= pages - 1} onClick={() => go(pages - 1)}>
        »
      </button>
    </div>
  )
}
