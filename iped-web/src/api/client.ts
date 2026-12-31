import type {
  CategoryNode,
  FacetQuery,
  FacetResult,
  FieldInfo,
  ItemDetails,
  ItemPage,
  ItemQuery,
  ItemRef,
  SourceInfo,
  TreePage,
} from './types'

/** An HTTP error of the API, with the server's text/plain message. */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message || `HTTP ${status}`)
    this.status = status
  }
}

async function request<T>(method: string, url: string, body?: unknown, signal?: AbortSignal): Promise<T> {
  const res = await fetch(url, {
    method,
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal,
  })
  if (!res.ok) {
    throw new ApiError(res.status, await res.text())
  }
  const type = res.headers.get('content-type') ?? ''
  if (type.includes('json')) {
    return (await res.json()) as T
  }
  return (await res.text()) as T
}

const enc = encodeURIComponent

/** Item reference in the format of the original web API (bookmarks, selection). */
const docId = (ref: ItemRef) => ({ source: ref.sourceID, id: ref.id })

export const api = {
  // ---- new endpoints (/api)
  fields: (signal?: AbortSignal) => request<FieldInfo[]>('GET', '/api/fields', undefined, signal),

  query: (query: ItemQuery, signal?: AbortSignal) => request<ItemPage>('POST', '/api/items/query', query, signal),

  facets: (query: FacetQuery, signal?: AbortSignal) =>
    request<FacetResult>('POST', '/api/items/facets', query, signal),

  categories: (sourceID?: string, signal?: AbortSignal) =>
    request<CategoryNode>('GET', `/api/categories?sourceID=${enc(sourceID ?? '')}`, undefined, signal),

  roots: (sourceID: string, signal?: AbortSignal) =>
    request<TreePage>('GET', `/api/sources/${enc(sourceID)}/tree`, undefined, signal),

  children: (ref: ItemRef, offset = 0, limit = 1000, signal?: AbortSignal) =>
    request<TreePage>(
      'GET',
      `/api/sources/${enc(ref.sourceID)}/items/${ref.id}/children?containersOnly=true&offset=${offset}&limit=${limit}`,
      undefined,
      signal,
    ),

  details: (ref: ItemRef, signal?: AbortSignal) =>
    request<ItemDetails>('GET', `/api/sources/${enc(ref.sourceID)}/items/${ref.id}`, undefined, signal),

  contentUrl: (ref: ItemRef, download = false) =>
    `/api/sources/${enc(ref.sourceID)}/items/${ref.id}/content${download ? '?download=true' : ''}`,

  /** Reads a byte range of the content: the bytes and the total size of the item. */
  bytes: async (ref: ItemRef, offset: number, length: number, signal?: AbortSignal) => {
    const res = await fetch(api.contentUrl(ref), {
      headers: { Range: `bytes=${offset}-${offset + length - 1}` },
      signal,
    })
    if (res.status === 416) {
      return { bytes: new Uint8Array(0), total: offset }
    }
    if (!res.ok) {
      throw new ApiError(res.status, await res.text())
    }
    const range = res.headers.get('content-range')
    const total = range ? Number(range.split('/')[1]) : Number(res.headers.get('content-length') ?? 0)
    return { bytes: new Uint8Array(await res.arrayBuffer()).slice(0, length), total }
  },

  // ---- original web API endpoints, served by iped-rest too
  sources: (signal?: AbortSignal) =>
    request<{ data: SourceInfo[] }>('GET', '/sources', undefined, signal).then((r) => r.data),

  text: (ref: ItemRef, maxChars: number, signal?: AbortSignal) =>
    request<string>('GET', `/sources/${enc(ref.sourceID)}/docs/${ref.id}/text?maxChars=${maxChars}`, undefined, signal),

  thumbUrl: (ref: ItemRef) => `/sources/${enc(ref.sourceID)}/docs/${ref.id}/thumb`,

  bookmarks: (signal?: AbortSignal) =>
    request<{ data: string[] }>('GET', '/bookmarks', undefined, signal).then((r) => r.data),

  createBookmark: (name: string) => request<void>('POST', `/bookmarks/${enc(name)}`),

  addToBookmark: (name: string, refs: ItemRef[]) => request<void>('PUT', `/bookmarks/${enc(name)}/add`, refs.map(docId)),

  removeFromBookmark: (name: string, refs: ItemRef[]) =>
    request<void>('PUT', `/bookmarks/${enc(name)}/remove`, refs.map(docId)),

  setChecked: (refs: ItemRef[], checked: boolean) =>
    request<void>('PUT', `/selection/${checked ? 'add' : 'remove'}`, refs.map(docId)),
}

export const refKey = (ref: ItemRef) => `${ref.sourceID}/${ref.id}`

export const sameRef = (a?: ItemRef | null, b?: ItemRef | null) =>
  !!a && !!b && a.sourceID === b.sourceID && a.id === b.id

export const isAbort = (e: unknown) => e instanceof DOMException && e.name === 'AbortError'
