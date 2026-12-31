import { useEffect, useRef } from 'react'
import { refKey, sameRef } from '../api/client'
import type { FieldInfo, ItemRef, ItemRow, SortSpec } from '../api/types'
import { fieldLabel, formatValues } from '../utils/format'

interface Props {
  rows: ItemRow[]
  offset: number
  columns: string[]
  fields: Map<string, FieldInfo>
  sort: SortSpec[]
  selected?: ItemRef
  /** additive: shift-click adds a sort key instead of replacing the sort. */
  onSort: (field: string, additive: boolean) => void
  onSelect: (row: ItemRow) => void
  onToggleCheck: (row: ItemRow) => void
}

export function ResultTable({ rows, offset, columns, fields, sort, selected, onSort, onSelect, onToggleCheck }: Props) {
  const bodyRef = useRef<HTMLTableSectionElement>(null)
  const selectedIndex = rows.findIndex((r) => sameRef(r, selected))

  // keep the selected row visible when moving with the keyboard
  useEffect(() => {
    const row = bodyRef.current?.children[selectedIndex] as HTMLElement | undefined
    row?.scrollIntoView({ block: 'nearest' })
  }, [selectedIndex])

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (rows.length === 0) return
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      const next = Math.max(0, Math.min(rows.length - 1, selectedIndex + (e.key === 'ArrowDown' ? 1 : -1)))
      onSelect(rows[selectedIndex < 0 ? 0 : next])
    } else if (e.key === ' ' && selectedIndex >= 0) {
      e.preventDefault()
      onToggleCheck(rows[selectedIndex])
    }
  }

  return (
    <div className="table-wrap" tabIndex={0} onKeyDown={onKeyDown}>
      <table className="results">
        <thead>
          <tr>
            <th className="col-num">#</th>
            <th className="col-check" title="Checked">
              ✓
            </th>
            {columns.map((col) => {
              const field = fields.get(col)
              const keyIndex = sort.findIndex((s) => s.field === col)
              const key = sort[keyIndex]
              return (
                <th
                  key={col}
                  className={field?.sortable ? 'sortable' : undefined}
                  onClick={(e) => field?.sortable && onSort(col, e.shiftKey)}
                  title={field?.sortable ? 'Click to sort, Shift+click to add a sort key' : 'Not sortable'}
                >
                  {fieldLabel(col)}
                  {key && (
                    <span className="sort-mark">
                      {key.desc ? '▼' : '▲'}
                      {sort.length > 1 ? keyIndex + 1 : ''}
                    </span>
                  )}
                </th>
              )
            })}
          </tr>
        </thead>
        <tbody ref={bodyRef}>
          {rows.map((row, i) => (
            <tr
              key={refKey(row)}
              className={`${i === selectedIndex ? 'selected' : ''}${row.bookmarks.length ? ' bookmarked' : ''}`}
              onClick={() => onSelect(row)}
              title={row.bookmarks.length ? `Bookmarks: ${row.bookmarks.join(', ')}` : undefined}
            >
              <td className="col-num">{offset + i + 1}</td>
              <td className="col-check" onClick={(e) => e.stopPropagation()}>
                <input type="checkbox" checked={row.checked} onChange={() => onToggleCheck(row)} />
              </td>
              {columns.map((col) => (
                <td key={col} className={fields.get(col)?.type === 'integer' ? 'num' : undefined}>
                  {formatValues(fields.get(col), row.values[col])}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
