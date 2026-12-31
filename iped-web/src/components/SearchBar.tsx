import { useEffect, useState } from 'react'
import type { DateField, SourceInfo } from '../api/types'
import type { Filter } from '../state'

interface Props {
  filter: Filter
  sources: SourceInfo[]
  onChange: (patch: Partial<Filter>) => void
  onClear: () => void
}

export function SearchBar({ filter, sources, onChange, onClear }: Props) {
  const [q, setQ] = useState(filter.q)
  const [showDates, setShowDates] = useState(!!(filter.dateFrom || filter.dateTo))
  useEffect(() => setQ(filter.q), [filter.q])

  return (
    <div className="searchbar">
      <form
        className="search-form"
        onSubmit={(e) => {
          e.preventDefault()
          onChange({ q })
        }}
      >
        <input
          className="search-input"
          placeholder='Search: words, "phrases", AND/OR/NOT, field:value, wild*, /regex/'
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        <button type="submit" className="primary">
          Search
        </button>
      </form>
      {sources.length > 1 && (
        <select value={filter.sourceID} onChange={(e) => onChange({ sourceID: e.target.value, parent: undefined })}>
          <option value="">All cases</option>
          {sources.map((s) => (
            <option key={s.id} value={s.id} title={s.path}>
              {s.id}
            </option>
          ))}
        </select>
      )}
      <button className={showDates ? 'active' : undefined} onClick={() => setShowDates(!showDates)}>
        Dates
      </button>
      {showDates && (
        <div className="date-filter">
          <select value={filter.dateField} onChange={(e) => onChange({ dateField: e.target.value as DateField })}>
            <option value="modified">Modified</option>
            <option value="created">Created</option>
            <option value="accessed">Accessed</option>
            <option value="changed">Changed</option>
          </select>
          <input type="date" value={filter.dateFrom} onChange={(e) => onChange({ dateFrom: e.target.value })} />
          <span>to</span>
          <input type="date" value={filter.dateTo} onChange={(e) => onChange({ dateTo: e.target.value })} />
        </div>
      )}
      <label className="check-toggle">
        <input type="checkbox" checked={filter.checkedOnly} onChange={(e) => onChange({ checkedOnly: e.target.checked })} />
        Checked only
      </label>
      <button onClick={onClear}>Clear filters</button>
    </div>
  )
}
