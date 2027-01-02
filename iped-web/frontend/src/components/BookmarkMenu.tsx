import { useState } from 'react'

interface Props {
  bookmarks: string[]
  /** What the action applies to, e.g. "3 checked items". */
  target: string
  disabled: boolean
  onApply: (bookmark: string, remove: boolean) => Promise<void>
}

/** Adds the checked items (or the selected one) to a bookmark, creating it if new. */
export function BookmarkMenu({ bookmarks, target, disabled, onApply }: Props) {
  const [open, setOpen] = useState(false)
  const [name, setName] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const apply = async (remove: boolean) => {
    const bookmark = name.trim()
    if (!bookmark) return
    setBusy(true)
    setError('')
    try {
      await onApply(bookmark, remove)
      setOpen(false)
      setName('')
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="menu-anchor">
      <button disabled={disabled} onClick={() => setOpen(!open)} title={`Bookmark ${target}`}>
        🔖 Bookmark
      </button>
      {open && (
        <div className="menu">
          <div className="muted">Apply to {target}</div>
          <input
            autoFocus
            list="bookmark-names"
            placeholder="Bookmark name"
            value={name}
            onChange={(e) => setName(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && apply(false)}
          />
          <datalist id="bookmark-names">
            {bookmarks.map((b) => (
              <option key={b} value={b} />
            ))}
          </datalist>
          <div className="menu-actions">
            <button className="primary" disabled={busy || !name.trim()} onClick={() => apply(false)}>
              {bookmarks.includes(name.trim()) || !name.trim() ? 'Add' : 'Create and add'}
            </button>
            <button disabled={busy || !bookmarks.includes(name.trim())} onClick={() => apply(true)}>
              Remove
            </button>
            <button onClick={() => setOpen(false)}>Cancel</button>
          </div>
          {error && <div className="error">{error}</div>}
        </div>
      )}
    </div>
  )
}
