import { useState } from 'react'
import type { FieldInfo } from '../api/types'
import { DEFAULT_COLUMNS } from '../state'
import { fieldLabel } from '../utils/format'

interface Props {
  fields: FieldInfo[]
  columns: string[]
  onChange: (columns: string[]) => void
  onClose: () => void
}

export function ColumnChooser({ fields, columns, onChange, onClose }: Props) {
  const [search, setSearch] = useState('')
  const term = search.trim().toLowerCase()
  const shown = fields.filter((f) => !term || f.name.toLowerCase().includes(term))

  const toggle = (name: string) =>
    onChange(columns.includes(name) ? columns.filter((c) => c !== name) : [...columns, name])

  const move = (name: string, delta: number) => {
    const i = columns.indexOf(name)
    const j = i + delta
    if (i < 0 || j < 0 || j >= columns.length) return
    const next = [...columns]
    ;[next[i], next[j]] = [next[j], next[i]]
    onChange(next)
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2>Columns</h2>
          <button onClick={onClose}>Close</button>
        </div>
        <div className="columns-body">
          <div className="columns-list">
            <input
              autoFocus
              placeholder="Search fields..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            <ul>
              {shown.map((f) => (
                <li key={f.name}>
                  <label>
                    <input type="checkbox" checked={columns.includes(f.name)} onChange={() => toggle(f.name)} />
                    <span className={f.basic ? 'basic-field' : undefined}>{f.name}</span>
                    <span className="field-type">{f.type}</span>
                  </label>
                </li>
              ))}
            </ul>
          </div>
          <div className="columns-order">
            <h3>Order</h3>
            <ol>
              {columns.map((c, i) => (
                <li key={c}>
                  <span>{fieldLabel(c)}</span>
                  <button disabled={i === 0} onClick={() => move(c, -1)} title="Move up">
                    ↑
                  </button>
                  <button disabled={i === columns.length - 1} onClick={() => move(c, 1)} title="Move down">
                    ↓
                  </button>
                  <button onClick={() => toggle(c)} title="Remove">
                    ✕
                  </button>
                </li>
              ))}
            </ol>
            <button onClick={() => onChange(DEFAULT_COLUMNS)}>Reset to default</button>
          </div>
        </div>
      </div>
    </div>
  )
}
