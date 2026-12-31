import { useEffect, useState } from 'react'
import { api, refKey, sameRef } from '../api/client'
import type { SourceInfo, TreeNode } from '../api/types'
import { useAsync } from '../utils/useAsync'

interface Props {
  sources: SourceInfo[]
  selected?: TreeNode
  /** Nodes to expand so that this path (root first) becomes visible, e.g. from the breadcrumb. */
  revealPath?: TreeNode[]
  onSelect: (node: TreeNode) => void
}

/** The evidence tree: one root per evidence, children loaded on expansion. */
export function EvidenceTree({ sources, selected, revealPath, onSelect }: Props) {
  const [expanded, setExpanded] = useState<Set<string>>(new Set())

  useEffect(() => {
    if (revealPath?.length) {
      setExpanded((prev) => new Set([...prev, ...revealPath.map(refKey)]))
    }
  }, [revealPath])

  const toggle = (node: TreeNode) =>
    setExpanded((prev) => {
      const next = new Set(prev)
      const key = refKey(node)
      if (next.has(key)) next.delete(key)
      else next.add(key)
      return next
    })

  return (
    <ul className="tree">
      {sources.map((source) => (
        <SourceRoots
          key={source.id}
          source={source}
          showSource={sources.length > 1}
          expanded={expanded}
          selected={selected}
          onToggle={toggle}
          onSelect={onSelect}
        />
      ))}
    </ul>
  )
}

interface NodeListProps {
  expanded: Set<string>
  selected?: TreeNode
  onToggle: (node: TreeNode) => void
  onSelect: (node: TreeNode) => void
}

function SourceRoots({ source, showSource, ...rest }: NodeListProps & { source: SourceInfo; showSource: boolean }) {
  const roots = useAsync((signal) => api.roots(source.id, signal), [source.id])
  return (
    <>
      {showSource && (
        <li className="tree-source" title={source.path}>
          {source.id}
        </li>
      )}
      {roots.error && <li className="panel-message error">{roots.error.message}</li>}
      {roots.data?.nodes.map((node) => <TreeItem key={refKey(node)} node={node} depth={0} {...rest} />)}
    </>
  )
}

function TreeItem({ node, depth, ...rest }: NodeListProps & { node: TreeNode; depth: number }) {
  const { expanded, selected, onToggle, onSelect } = rest
  const open = expanded.has(refKey(node))
  const children = useAsync(open ? (signal) => api.children(node, 0, 10000, signal) : null, [open, refKey(node)])

  return (
    <li>
      <div
        className={`tree-row${sameRef(selected, node) ? ' selected' : ''}`}
        style={{ paddingLeft: depth * 14 + 4 }}
        onClick={(e) => {
          // the second click of a double click expands or collapses
          if (e.detail === 2) onToggle(node)
          else if (e.detail === 1) onSelect(node)
        }}
        title={node.name}
      >
        <span
          className="twisty"
          onClick={(e) => {
            e.stopPropagation()
            onToggle(node)
          }}
        >
          {node.hasChildren || node.isDir ? (open ? '▾' : '▸') : ''}
        </span>
        <span className="tree-icon">{node.isDir ? '📁' : node.hasChildren ? '📦' : '📄'}</span>
        <span className="tree-label">{node.name}</span>
      </div>
      {open && (
        <ul>
          {children.loading && <li className="tree-loading" style={{ paddingLeft: depth * 14 + 30 }}>Loading...</li>}
          {children.error && <li className="panel-message error">{children.error.message}</li>}
          {children.data?.nodes.map((child) => (
            <TreeItem key={refKey(child)} node={child} depth={depth + 1} {...rest} />
          ))}
          {children.data && children.data.total > children.data.nodes.length && (
            <li className="tree-loading" style={{ paddingLeft: depth * 14 + 30 }}>
              {children.data.total - children.data.nodes.length} more not shown
            </li>
          )}
        </ul>
      )}
    </li>
  )
}
