import { useEffect, useMemo, useState } from 'react'
import { api, refKey } from '../api/client'
import type { FieldInfo, ItemDetails, ItemRef, TreeNode } from '../api/types'
import { fieldLabel, formatSize, formatValues, highlightTerms } from '../utils/format'
import { useAsync } from '../utils/useAsync'

type Tab = 'preview' | 'text' | 'hex' | 'metadata'

interface Props {
  item?: ItemRef
  q: string
  fields: Map<string, FieldInfo>
  /** Lists the children of an ancestor in the table (breadcrumb click). */
  onOpenFolder: (node: TreeNode, path: TreeNode[]) => void
}

export function ItemViewer({ item, q, fields, onOpenFolder }: Props) {
  const [tab, setTab] = useState<Tab>('preview')
  const details = useAsync(item ? (signal) => api.details(item, signal) : null, [item && refKey(item)])

  if (!item) return <div className="viewer-empty">Select an item to view it.</div>

  const d = details.data
  const name = d?.properties.name?.[0] ?? ''
  return (
    <div className="viewer">
      <div className="viewer-header">
        {d && <Breadcrumb details={d} onOpenFolder={onOpenFolder} />}
        <div className="viewer-title">
          <strong title={name}>{name}</strong>
          {d && <span className="muted">{formatSize(Number(d.properties.size?.[0]))}</span>}
          {d && d.bookmarks.length > 0 && <span className="chip">🔖 {d.bookmarks.join(', ')}</span>}
          <a className="button" href={api.contentUrl(item, true)} download>
            Download
          </a>
          <a className="button" href={api.contentUrl(item)} target="_blank" rel="noreferrer">
            Open
          </a>
        </div>
        <div className="tabs">
          {(['preview', 'text', 'hex', 'metadata'] as Tab[]).map((t) => (
            <button key={t} className={tab === t ? 'active' : undefined} onClick={() => setTab(t)}>
              {fieldLabel(t)}
            </button>
          ))}
        </div>
      </div>
      <div className="viewer-body">
        {details.error && <div className="panel-message error">{details.error.message}</div>}
        {d && tab === 'preview' && <Preview item={item} details={d} q={q} />}
        {tab === 'text' && <TextView item={item} q={q} />}
        {tab === 'hex' && <HexView item={item} />}
        {d && tab === 'metadata' && <MetadataView details={d} fields={fields} />}
      </div>
    </div>
  )
}

function Breadcrumb({ details, onOpenFolder }: { details: ItemDetails; onOpenFolder: Props['onOpenFolder'] }) {
  return (
    <div className="breadcrumb">
      {details.ancestors.map((a, i) => (
        <span key={refKey(a)}>
          {i > 0 && <span className="sep">›</span>}
          <a onClick={() => onOpenFolder(a, details.ancestors.slice(0, i + 1))} title="List its items">
            {a.name}
          </a>
        </span>
      ))}
    </div>
  )
}

/** Inline preview by content type: the browser renders images, media, PDF and (sandboxed) HTML. */
function Preview({ item, details, q }: { item: ItemRef; details: ItemDetails; q: string }) {
  const type = details.properties.contentType?.[0] ?? ''
  const isDir = details.properties.isDir?.[0] === 'true'
  const url = api.contentUrl(item)

  if (isDir) return <div className="panel-message">Folder: select it in the evidence tree to list its items.</div>
  if (type.startsWith('image/') && !type.includes('tiff')) {
    return (
      <div className="preview-media">
        <img src={url} alt="" />
      </div>
    )
  }
  if (type.startsWith('video/')) {
    return (
      <div className="preview-media">
        <video src={url} controls />
      </div>
    )
  }
  if (type.startsWith('audio/')) {
    return (
      <div className="preview-media">
        <audio src={url} controls />
      </div>
    )
  }
  if (type === 'application/pdf') {
    return <iframe className="preview-frame" src={url} title="PDF" />
  }
  if (type === 'text/html' || type === 'application/xhtml+xml') {
    // no scripts, forms or same-origin access for evidence HTML
    return <iframe className="preview-frame" src={url} sandbox="" title="HTML" />
  }
  // documents, e-mails, plain text...: the extracted text
  return <TextView item={item} q={q} />
}

const MAX_TEXT = 1_000_000

function TextView({ item, q }: { item: ItemRef; q: string }) {
  // extracted text often starts with many blank lines (e.g. PDF page layout)
  const text = useAsync((signal) => api.text(item, MAX_TEXT, signal).then((t) => t.replace(/^\s+/, '')), [
    refKey(item),
  ])
  const terms = useMemo(() => highlightTerms(q), [q])

  const parts = useMemo(() => {
    if (!text.data || terms.length === 0) return null
    const escaped = terms.map((t) => t.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'))
    return text.data.split(new RegExp(`(${escaped.join('|')})`, 'gi'))
  }, [text.data, terms])

  // jump to the first hit
  useEffect(() => {
    document.querySelector('.text-view mark')?.scrollIntoView({ block: 'center' })
  }, [parts])

  if (text.loading) return <div className="panel-message">Extracting text...</div>
  if (text.error) return <div className="panel-message error">{text.error.message}</div>
  if (!text.data) return <div className="panel-message">No text extracted from this item.</div>
  const hits = parts ? (parts.length - 1) / 2 : 0
  return (
    <div className="text-wrap">
      {(hits > 0 || text.data.length >= MAX_TEXT) && (
        <div className="text-info">
          {hits > 0 && <span>{hits} hits</span>}
          {text.data.length >= MAX_TEXT && <span>Showing the first {MAX_TEXT.toLocaleString()} characters</span>}
        </div>
      )}
      <pre className="text-view">
        {parts ? parts.map((p, i) => (i % 2 === 1 ? <mark key={i}>{p}</mark> : p)) : text.data}
      </pre>
    </div>
  )
}

const HEX_PAGE = 4096
const HEX_ROW = 16

function HexView({ item }: { item: ItemRef }) {
  const [offset, setOffset] = useState(0)
  useEffect(() => setOffset(0), [refKey(item)])
  const page = useAsync((signal) => api.bytes(item, offset, HEX_PAGE, signal), [refKey(item), offset])
  const total = page.data?.total ?? 0

  const rows = useMemo(() => {
    const bytes = page.data?.bytes
    if (!bytes) return []
    const result: { addr: string; hex: string; ascii: string }[] = []
    for (let i = 0; i < bytes.length; i += HEX_ROW) {
      const chunk = bytes.subarray(i, i + HEX_ROW)
      result.push({
        addr: (offset + i).toString(16).padStart(10, '0'),
        hex: Array.from(chunk, (b) => b.toString(16).padStart(2, '0')).join(' '),
        ascii: Array.from(chunk, (b) => (b >= 32 && b < 127 ? String.fromCharCode(b) : '.')).join(''),
      })
    }
    return result
  }, [page.data, offset])

  return (
    <div className="hex-wrap">
      <div className="hex-toolbar">
        <button disabled={offset === 0} onClick={() => setOffset(Math.max(0, offset - HEX_PAGE))}>
          ‹ Prev
        </button>
        <button disabled={offset + HEX_PAGE >= total} onClick={() => setOffset(offset + HEX_PAGE)}>
          Next ›
        </button>
        <label>
          Offset
          <input
            key={offset}
            defaultValue={'0x' + offset.toString(16)}
            onKeyDown={(e) => {
              if (e.key !== 'Enter') return
              const value = Number((e.target as HTMLInputElement).value)
              if (!Number.isNaN(value) && value >= 0) setOffset(Math.floor(value / HEX_ROW) * HEX_ROW)
            }}
          />
        </label>
        <span className="muted">
          {total.toLocaleString()} bytes {page.loading && '· loading...'}
        </span>
      </div>
      {page.error && <div className="panel-message error">{page.error.message}</div>}
      <pre className="hex-view">
        {rows.map((r) => (
          <div key={r.addr}>
            <span className="hex-addr">{r.addr}</span> <span className="hex-bytes">{r.hex.padEnd(47)}</span>{' '}
            <span className="hex-ascii">{r.ascii}</span>
          </div>
        ))}
      </pre>
    </div>
  )
}

function MetadataView({ details, fields }: { details: ItemDetails; fields: Map<string, FieldInfo> }) {
  const section = (title: string, values: Record<string, string[]>) => (
    <>
      <tr className="meta-section">
        <th colSpan={2}>{title}</th>
      </tr>
      {Object.entries(values).map(([k, v]) => (
        <tr key={k}>
          <th>{k}</th>
          <td>{formatValues(fields.get(k), v)}</td>
        </tr>
      ))}
    </>
  )
  return (
    <div className="meta-wrap">
      <table className="meta">
        <tbody>
          {section('Properties', details.properties)}
          {Object.keys(details.metadata).length > 0 && section('Metadata', details.metadata)}
        </tbody>
      </table>
    </div>
  )
}
