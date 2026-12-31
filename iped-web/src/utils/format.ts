import type { FieldInfo } from '../api/types'

const numberFormat = new Intl.NumberFormat()

/** 1234567 -> "1.2 MB" */
export function formatSize(bytes: number | null | undefined): string {
  if (bytes == null || Number.isNaN(bytes)) return ''
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let value = bytes
  let unit = 0
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024
    unit++
  }
  return unit === 0 ? `${bytes} B` : `${value.toFixed(value < 10 ? 1 : 0)} ${units[unit]}`
}

export const formatCount = (n: number) => numberFormat.format(n)

/** Index dates are ISO-8601 UTC ("2025-03-01T12:30:00Z"): shown as "2025-03-01 12:30:00". */
export function formatDate(value: string): string {
  if (!value) return ''
  return value.replace('T', ' ').replace(/Z$/, '')
}

/** Display text of a field value, by the field type. */
export function formatValue(field: FieldInfo | undefined, value: string): string {
  if (!field) return value
  switch (field.type) {
    case 'date':
      return formatDate(value)
    case 'integer':
      return field.name === 'size' ? formatSize(Number(value)) : formatCount(Number(value))
    default:
      return value
  }
}

export function formatValues(field: FieldInfo | undefined, values: string[] | undefined): string {
  if (!values || values.length === 0) return ''
  const shown = values.slice(0, 10).map((v) => formatValue(field, v))
  return shown.join(' | ') + (values.length > 10 ? ' ...' : '')
}

/** Column header: "contentType" -> "Content type", "fs:ownerID" kept as is. */
export function fieldLabel(name: string): string {
  if (/[^A-Za-z]/.test(name)) return name
  const spaced = name.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase()
  return spaced.charAt(0).toUpperCase() + spaced.slice(1)
}

/**
 * Terms of a search query to highlight in the text viewer: words and phrases,
 * without operators, field names, wildcards and regexes.
 */
export function highlightTerms(q: string | undefined): string[] {
  if (!q) return []
  const terms: string[] = []
  const re = /"([^"]+)"|(\S+)/g
  for (let m = re.exec(q); m; m = re.exec(q)) {
    if (m[1]) {
      terms.push(m[1])
      continue
    }
    let token = m[2]
    if (/^(AND|OR|NOT|&&|\|\|)$/.test(token) || token.startsWith('/')) continue
    token = token.replace(/^[+\-!(]+|[)~^\d.]*$/g, '')
    if (token.includes(':')) token = token.slice(token.indexOf(':') + 1)
    token = token.replace(/[*?]/g, '')
    if (token.length > 1) terms.push(token)
  }
  return terms
}
