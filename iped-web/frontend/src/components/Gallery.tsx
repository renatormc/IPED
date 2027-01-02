import { useState } from 'react'
import { api, refKey, sameRef } from '../api/client'
import type { ItemRef, ItemRow } from '../api/types'

interface Props {
  rows: ItemRow[]
  selected?: ItemRef
  onSelect: (row: ItemRow) => void
  onToggleCheck: (row: ItemRow) => void
}

/** Thumbnails of the current page, as the gallery of the analysis app. */
export function Gallery({ rows, selected, onSelect, onToggleCheck }: Props) {
  return (
    <div className="gallery">
      {rows.map((row) => (
        <div
          key={refKey(row)}
          className={`gallery-cell${sameRef(row, selected) ? ' selected' : ''}`}
          onClick={() => onSelect(row)}
          title={row.values.name?.[0]}
        >
          <Thumb row={row} />
          <div className="gallery-name">
            <input
              type="checkbox"
              checked={row.checked}
              onClick={(e) => e.stopPropagation()}
              onChange={() => onToggleCheck(row)}
            />
            <span>{row.values.name?.[0]}</span>
          </div>
        </div>
      ))}
    </div>
  )
}

/** Image types the browser can show, when the case has no stored thumbnail for them. */
const BROWSER_IMAGES = new Set(['jpg', 'jpeg', 'png', 'gif', 'bmp', 'webp', 'svg', 'ico', 'avif'])

function Thumb({ row }: { row: ItemRow }) {
  // stored thumbnail first, then the image itself (cases processed without thumbnails), then the type
  const type = (row.values.type?.[0] ?? '').toLowerCase()
  const sources = [api.thumbUrl(row), ...(BROWSER_IMAGES.has(type) ? [api.contentUrl(row)] : [])]
  const [attempt, setAttempt] = useState(0)
  if (attempt >= sources.length) {
    return <div className="thumb-placeholder">{(type || '?').toUpperCase()}</div>
  }
  return (
    <img
      key={attempt}
      className="thumb"
      src={sources[attempt]}
      loading="lazy"
      alt=""
      onError={() => setAttempt(attempt + 1)}
      // an empty thumbnail loads as a zero-size image instead of failing
      onLoad={(e) => e.currentTarget.naturalWidth === 0 && setAttempt(attempt + 1)}
    />
  )
}
