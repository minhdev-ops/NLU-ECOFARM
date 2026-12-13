export interface ChainNodeStatus {
  connected: boolean
  chainId: number | null
  currentBlockNumber: number | null
  error: string | null
}

export interface AnchorAdminRow {
  id: number
  status: 'PENDING' | 'SUBMITTED' | 'CONFIRMED' | 'FAILED' | string
  blockchainTxHash: string | null
  blockNumber: number | null
  anchoredAt: number | null
  chainName: string | null
  createdAt?: number | null
  updatedAt?: number | null
}

export interface AnchorPageResponse {
  content: AnchorAdminRow[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface ReconciliationItem {
  batchId: number | null
  batchCode: string | null
  dbRoot: string | null
  privateRoot: string | null
  publicRoot: string | null
  result: 'OK' | 'MISMATCH_DB_PRIVATE' | 'MISMATCH_DB_PUBLIC' | string
}

export interface ReconciliationPageResponse {
  page: number
  size: number
  totalElements: number
  totalPages: number
  checkedAt: number
  content: ReconciliationItem[]
}

export interface OutboxProcessResponse {
  triggered: boolean
  elapsedMs: number
  message: string
}

export interface DailyAnchorRunResponse {
  batchesScanned: number
  batchesAnchored: number
  totalEventsAnchored: number
  snapshotIds: number[]
  errors: string[]
}
