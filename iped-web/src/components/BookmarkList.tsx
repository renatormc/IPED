interface Props {
  bookmarks: string[] | undefined
  error?: Error
  selected: string[]
  onSelect: (name: string, additive: boolean) => void
}

export function BookmarkList({ bookmarks, error, selected, onSelect }: Props) {
  if (error) return <div className="panel-message error">{error.message}</div>
  if (!bookmarks) return <div className="panel-message">Loading bookmarks...</div>
  if (bookmarks.length === 0) {
    return (
      <div className="panel-message">
        No bookmarks. Check items in the table and use <b>Bookmark</b> in the toolbar to create one.
      </div>
    )
  }
  return (
    <ul className="tree">
      {[...bookmarks]
        .sort((a, b) => a.localeCompare(b))
        .map((name) => (
          <li key={name}>
            <div
              className={`tree-row${selected.includes(name) ? ' selected' : ''}`}
              onClick={(e) => onSelect(name, e.ctrlKey || e.metaKey)}
              title="Click to filter, Ctrl+click to select several"
            >
              <span className="tree-icon">🔖</span>
              <span className="tree-label">{name}</span>
            </div>
          </li>
        ))}
    </ul>
  )
}
