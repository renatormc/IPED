import type { Filter } from '../state'

interface Props {
  filter: Filter
  onChange: (patch: Partial<Filter>) => void
}

/** The active criteria of the filter, each one removable. */
export function FilterChips({ filter, onChange }: Props) {
  const chips: { key: string; label: string; remove: () => void }[] = []
  if (filter.q.trim()) chips.push({ key: 'q', label: `Search: ${filter.q}`, remove: () => onChange({ q: '' }) })
  if (filter.parent) {
    chips.push({ key: 'parent', label: `In: ${filter.parent.name}`, remove: () => onChange({ parent: undefined }) })
  }
  for (const c of filter.categories) {
    chips.push({
      key: `c:${c}`,
      label: `Category: ${c}`,
      remove: () => onChange({ categories: filter.categories.filter((x) => x !== c) }),
    })
  }
  for (const b of filter.bookmarks) {
    chips.push({
      key: `b:${b}`,
      label: `Bookmark: ${b}`,
      remove: () => onChange({ bookmarks: filter.bookmarks.filter((x) => x !== b) }),
    })
  }
  if (filter.dateFrom || filter.dateTo) {
    chips.push({
      key: 'dates',
      label: `${filter.dateField}: ${filter.dateFrom || '…'} to ${filter.dateTo || '…'}`,
      remove: () => onChange({ dateFrom: '', dateTo: '' }),
    })
  }
  if (filter.checkedOnly) chips.push({ key: 'checked', label: 'Checked only', remove: () => onChange({ checkedOnly: false }) })
  if (filter.sourceID) chips.push({ key: 'source', label: `Case: ${filter.sourceID}`, remove: () => onChange({ sourceID: '' }) })

  if (chips.length === 0) return null
  return (
    <div className="chips">
      {chips.map((c) => (
        <span key={c.key} className="chip">
          {c.label}
          <button onClick={c.remove} title="Remove">
            ✕
          </button>
        </span>
      ))}
    </div>
  )
}
