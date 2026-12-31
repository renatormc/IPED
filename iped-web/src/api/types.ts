// Types of the iped-rest API (see /swagger.json and docs/web-analyzer-plan.md).

export interface ItemRef {
  sourceID: string
  id: number
}

export interface SourceInfo {
  id: string
  path: string
}

export interface ItemFilter {
  q?: string
  sourceID?: string
  categories?: string[]
  contentTypes?: string[]
  types?: string[]
  dateField?: DateField
  dateFrom?: string
  dateTo?: string
  parent?: ItemRef
  containersOnly?: boolean
  bookmarks?: string[]
  checkedOnly?: boolean
}

export type DateField = 'modified' | 'accessed' | 'created' | 'changed'

export interface SortSpec {
  field: string
  desc: boolean
}

export interface ItemQuery extends ItemFilter {
  sort?: SortSpec[]
  fields?: string[]
  offset?: number
  limit?: number
}

export interface ItemRow extends ItemRef {
  values: Record<string, string[]>
  checked: boolean
  bookmarks: string[]
}

export interface ItemPage {
  total: number
  totalSize: number
  offset: number
  rows: ItemRow[]
}

export type FieldType = 'string' | 'integer' | 'real' | 'date' | 'boolean'

export interface FieldInfo {
  name: string
  type: FieldType
  basic: boolean
  sortable: boolean
  facetable: boolean
}

export interface FacetQuery extends ItemFilter {
  field: string
  granularity?: 'year' | 'month' | 'day'
  limit?: number
}

export interface FacetValue {
  value: string
  count: number
}

export interface FacetResult {
  field: string
  total: number
  missing: number
  otherValues: number
  values: FacetValue[]
}

export interface CategoryNode {
  name: string
  label: string
  count: number
  children: CategoryNode[]
}

export interface TreeNode extends ItemRef {
  name: string
  isDir: boolean
  hasChildren: boolean
  category?: string
  size?: number | null
}

export interface TreePage {
  total: number
  offset: number
  nodes: TreeNode[]
}

export interface ItemDetails extends ItemRef {
  parent?: ItemRef | null
  ancestors: TreeNode[]
  properties: Record<string, string[]>
  metadata: Record<string, string[]>
  checked: boolean
  bookmarks: string[]
}
