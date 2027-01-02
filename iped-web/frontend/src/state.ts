import type { DateField, ItemFilter, TreeNode } from './api/types'

/** The filter of the result table, as the user builds it in the UI. */
export interface Filter {
  q: string
  sourceID: string
  categories: string[]
  bookmarks: string[]
  /** Folder or container whose direct children are listed (evidence tree selection). */
  parent?: TreeNode
  checkedOnly: boolean
  dateField: DateField
  dateFrom: string
  dateTo: string
}

export const emptyFilter: Filter = {
  q: '',
  sourceID: '',
  categories: [],
  bookmarks: [],
  parent: undefined,
  checkedOnly: false,
  dateField: 'modified',
  dateFrom: '',
  dateTo: '',
}

/** The API filter, leaving out the empty criteria. */
export function toItemFilter(f: Filter, options: { withCategories?: boolean } = {}): ItemFilter {
  const filter: ItemFilter = {}
  if (f.q.trim()) filter.q = f.q.trim()
  if (f.sourceID) filter.sourceID = f.sourceID
  if (options.withCategories !== false && f.categories.length) filter.categories = f.categories
  if (f.bookmarks.length) filter.bookmarks = f.bookmarks
  if (f.parent) filter.parent = { sourceID: f.parent.sourceID, id: f.parent.id }
  if (f.checkedOnly) filter.checkedOnly = true
  if (f.dateFrom || f.dateTo) {
    filter.dateField = f.dateField
    if (f.dateFrom) filter.dateFrom = f.dateFrom
    if (f.dateTo) filter.dateTo = f.dateTo
  }
  return filter
}

/** Whether the filter restricts anything besides categories. */
export const hasNonCategoryCriteria = (f: Filter) =>
  Object.keys(toItemFilter(f, { withCategories: false })).length > 0

export const DEFAULT_COLUMNS = ['name', 'type', 'size', 'category', 'modified', 'path']

export const PAGE_SIZE = 100
