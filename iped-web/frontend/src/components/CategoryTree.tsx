import { useMemo, useState } from 'react'
import { api } from '../api/client'
import type { CategoryNode, ItemFilter } from '../api/types'
import { formatCount } from '../utils/format'
import { useAsync } from '../utils/useAsync'

interface Props {
  sourceID: string
  /** Filter without categories: when it restricts anything, counts follow it. */
  countFilter: ItemFilter | null
  selected: string[]
  /** additive: ctrl/cmd-click adds or removes the category instead of replacing the selection. */
  onSelect: (name: string, additive: boolean) => void
}

export function CategoryTree({ sourceID, countFilter, selected, onSelect }: Props) {
  const tree = useAsync((signal) => api.categories(sourceID, signal), [sourceID])
  const filterKey = JSON.stringify(countFilter)
  const facets = useAsync(
    countFilter ? (signal) => api.facets({ ...countFilter, field: 'category', limit: 10000 }, signal) : null,
    [filterKey],
  )

  // counts of the filtered items: leaf counts as indexed, added up the tree
  const counts = useMemo(() => {
    if (!tree.data || !facets.data) return null
    const leaf = new Map(facets.data.values.map((v) => [v.value, v.count]))
    const result = new Map<string, number>()
    const sum = (node: CategoryNode): number => {
      const total = (leaf.get(node.name) ?? 0) + node.children.reduce((acc, c) => acc + sum(c), 0)
      result.set(node.name, total)
      return total
    }
    sum(tree.data)
    return result
  }, [tree.data, facets.data])

  if (tree.error) return <div className="panel-message error">{tree.error.message}</div>
  if (!tree.data) return <div className="panel-message">Loading categories...</div>

  return (
    <ul className="tree">
      <CategoryItem
        node={tree.data}
        depth={0}
        counts={counts}
        selected={selected}
        onSelect={onSelect}
        isRoot
      />
    </ul>
  )
}

interface ItemProps {
  node: CategoryNode
  depth: number
  counts: Map<string, number> | null
  selected: string[]
  onSelect: Props['onSelect']
  isRoot?: boolean
}

function CategoryItem({ node, depth, counts, selected, onSelect, isRoot }: ItemProps) {
  const [open, setOpen] = useState(depth < 1)
  const count = counts ? (counts.get(node.name) ?? 0) : node.count
  const isSelected = selected.includes(node.name)
  const hasChildren = node.children.length > 0

  return (
    <li>
      <div
        className={`tree-row${isSelected ? ' selected' : ''}${count === 0 ? ' dim' : ''}`}
        style={{ paddingLeft: depth * 14 + 4 }}
        onClick={(e) => (isRoot ? onSelect('', false) : onSelect(node.name, e.ctrlKey || e.metaKey))}
        title={isRoot ? 'All categories' : 'Click to filter, Ctrl+click to select several'}
      >
        <span
          className="twisty"
          onClick={(e) => {
            e.stopPropagation()
            setOpen(!open)
          }}
        >
          {hasChildren ? (open ? '▾' : '▸') : ''}
        </span>
        <span className="tree-label">{node.label}</span>
        <span className="tree-count">{formatCount(count)}</span>
      </div>
      {open && hasChildren && (
        <ul>
          {node.children.map((child) => (
            <CategoryItem
              key={child.name}
              node={child}
              depth={depth + 1}
              counts={counts}
              selected={selected}
              onSelect={onSelect}
            />
          ))}
        </ul>
      )}
    </li>
  )
}
