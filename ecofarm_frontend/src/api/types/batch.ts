import type { ApiResponse } from './common'

// ============================================================================
// REAL (master)
// ============================================================================

export interface ActivateBatchRequest {
  unitCount: number
  version?: number
  /** true: neo thêm Polygon public; false/undefined: chỉ neo Besu private. */
  publishPublic?: boolean
}

export interface PackageResponse {
  id: number
  batchId: number
  packageCode: string
  unitCount: number
  packedBy: number | null
  packedAt: number
}

export interface ActivateResponse {
  batchId: number
  status: string
  package?: PackageResponse
  snapshotId: number
  rootHash: string
  eventCount: number
  statusUrl: string
}

export interface ExtraQrRequest {
  extraCount: number
  reason: string
}

export interface ExtraQrResponse {
  batchId: number
  packageId: number
  previousUnitCount: number
  addedCount: number
  totalUnitCount: number
  fromSerial: number
  toSerial: number
  reason: string
  codes: string[]
}

export interface SnapshotInfo {
  id: number
  rootHash?: string | null
  eventCount?: number | null
  snapshotAt?: number | null
  /** Legacy aliases kept optional for compatibility */
  merkleRoot?: string | null
  leafCount?: number | null
}

export interface PrivateChainStatus {
  finalized: boolean
  txHash: string | null
}

export interface PublicChainStatus {
  id: number | null
  snapshotId: number | null
  chainName?: string | null
  blockchainTxHash?: string | null
  blockNumber: number | null
  status: string | null
  confirmations: number | null
  requiredConfirmations: number | null
  explorerUrl?: string | null
  anchoredAt?: number | null
  /** Legacy aliases kept optional for compatibility */
  chainId?: number | null
  contractAddress?: string | null
  txHash?: string | null
}

export interface AnchorStatus {
  batchId: number
  batchStatus: 'DRAFT' | 'QC_PASSED' | 'ANCHORING' | 'ACTIVE' | 'ANCHOR_FAILED' | string
  snapshot?: SnapshotInfo
  privateChain?: PrivateChainStatus
  publicChain?: PublicChainStatus
  attempts?: number
  lastError?: string
  nextAttemptAt?: number
}

/**
 * Hình dạng này khớp đúng DTO backend (`ProofLeaf`, `ProofEvent`).
 * Trước đây frontend khai báo `leafHash/dataHash/timestamp` và
 * `actionName/performedBy/timestamp` — những trường backend không hề trả,
 * nên các cột trong modal Merkle và lịch sử kích hoạt luôn trống.
 */
export interface ProofLeaf {
  seq: number
  eventHash: string
  leaf: string
  proof: string[] | null
}

export interface ProofEventPayload {
  seq: number
  eventType: string
  status?: string | null
  recordedAt?: number
  eventHash?: string
  actorRef?: string | null
}

export interface ProofEvent {
  seq: number
  eventType: string
  payload?: ProofEventPayload | null
}

export interface AnchorEntity {
  id: number
  snapshotId?: number | null
  chainName?: string | null
  blockchainTxHash?: string | null
  blockNumber: number | null
  status: string | null
  anchoredAt?: number | null
  explorerUrl?: string | null
  /** Legacy aliases kept optional for compatibility */
  chainId?: number | null
  contractAddress?: string | null
  txHash?: string | null
  createdAt?: number | null
}

export interface ProofBundle {
  batchCode: string
  batchIdHash: string
  hashAlgorithm: string
  canonicalization: string
  salt: string
  merkleRoot: string
  leaves: ProofLeaf[]
  events: ProofEvent[]
  anchor?: AnchorEntity
  generatedAt: number
}

export interface ExportQrParams {
  format?: 'pdf' | 'zpl' | 'csv'
  reprint?: boolean
  fromSerial?: number
  toSerial?: number
  batchQrOnly?: boolean
}

export interface QrLabelPreview {
  batchId: number
  batchCode: string
  packageId: number
  serial: number
  qrCode: string
  status: 'GENERATED' | 'PRINTED' | 'SUPERSEDED' | string | null
  generatedAt?: number | null
  activatedAt?: number | null
  traceUrl: string
}

export interface ExportedBatchParams {
  batchCode?: string
  lastIndex?: number
}

/** Lô đã kích hoạt/xuất tem, kèm tình trạng tem QR và neo blockchain. */
export interface ExportedBatch {
  batchId: number
  batchCode: string
  status: string
  greenhouseName: string
  varietyName: string
  actualHarvestDate: number | null
  activatedAt: number | null
  packageId: number | null
  packageCode: string | null
  weightKg: number | null
  unitCount: number | null
  qrTotal: number
  qrPrinted: number
  qrGenerated: number
  qrSuperseded: number
  reprintTotal: number
  anchorStatus: string | null
  privateTxHash: string | null
  publicTxHash: string | null
}

/** Một lần sinh/in/in lại tem QR, lấy từ audit log của backend. */
export interface QrExportHistory {
  id: number
  action: string
  actorId: number | null
  actorName: string | null
  packageId: number | null
  changes: string | null
  ipAddress: string | null
  timestamp: number | null
}

export interface BatchInfo {
  batchCode?: string
  status?: string
  varietyName?: string
  greenhouseCode?: string
  greenhouseName?: string
  sowDate?: string
  harvestDate?: string
  activatedAt?: number
  active?: boolean
  recalled?: boolean
  publishPublic?: boolean
}

export interface VarietyInfo {
  code?: string
  name?: string
}

export interface GreenhouseInfo {
  code?: string
  name?: string
  location?: string
}

export interface CertificateInfo {
  certificateType?: string | null
  issuer?: string | null
  issueDate?: number | null
  expiryDate?: number | null
  certificateUrl?: string | null
  /** Legacy aliases kept optional */
  certType?: string
  certNo?: string
  validFrom?: string
  validTo?: string
}

export interface QcMetricInfo {
  status?: string | null
  sampleSize?: number | null
  passCount?: number | null
  failCount?: number | null
  testResults?: string | null
  inspectedAt?: number | null
  /** Legacy aliases kept optional */
  brix?: number
  avgWeightKg?: number
  passed?: boolean
}

export interface TimelineEvent {
  seq?: number
  eventType?: string
  status?: string
  recordedAt?: number
  eventHash?: string
  prevHash?: string | null
  actorRef?: string | null
  actorName?: string | null
  notes?: string | null
  eventData?: string | null
  besuTxHash?: string | null
  besuBlockNumber?: number | null
  merkleProof?: string[] | null
}

export interface BlockchainStatus {
  anchored: boolean
  chainName?: string | null
  rootHash?: string | null
  blockchainTxHash?: string | null
  anchoredAt?: number | null
  explorerUrl?: string | null
  status?: string | null
  eventCount?: number | null
  blockNumber?: number | null
  privateTxHash?: string | null
  privateBlockNumber?: number | null
  privateStatus?: string | null
  publicTxHash?: string | null
  publicBlockNumber?: number | null
  publicStatus?: string | null
  publicExplorerUrl?: string | null
  /** Legacy aliases kept optional */
  merkleRoot?: string | null
  txHash?: string | null
}

export interface OnChainLedgerData {
  chain: string
  chainDisplayName: string
  txHash: string | null
  status: string
  blockNumber: number | null
  confirmations: number | null
  gasUsed: number | null
  from: string | null
  to: string | null
  explorerUrl: string | null
  rawInputHex: string | null
  decodedPayload: string | null
  extractedRoot: string | null
  error: string | null
}

export interface EventLedgerEntry {
  seq: number | null
  eventType: string | null
  eventHash: string | null
  prevHash: string | null
  txHash: string | null
  onChain: OnChainLedgerData | null
}

export interface TraceLedgerResponse {
  code: string
  batchCode: string | null
  rootHash: string | null
  publicLedger: OnChainLedgerData | null
  privateLedger: OnChainLedgerData | null
  eventLedgers: EventLedgerEntry[]
  fetchedAt: number
}

export interface ScanInfo {
  scanCount: number
  lastScannedAt: number
  suspicious: boolean
  warningMessage?: string
}

export interface PublicTrace {
  code: string
  batch?: BatchInfo
  variety?: VarietyInfo
  greenhouse?: GreenhouseInfo
  certificates?: CertificateInfo[]
  metrics?: QcMetricInfo
  timeline?: TimelineEvent[]
  blockchain?: BlockchainStatus
  scanInfo?: ScanInfo
  recall?: {
    reason?: string
    createdAt?: number
  }
}

export interface VerifyResult {
  code?: string
  result: string
  storedRoot?: string | null
  computedRoot?: string | null
  onChainRoot?: string | null
  blockchainTxHash?: string | null
  blockNumber?: number | null
  anchoredAt?: number | null
  explorerUrl?: string | null
  chainName?: string | null
  confirmations?: number | null
  requiredConfirmations?: number | null
  snapshotId?: number | null
  recalled: boolean
  checkedAt: number
  message: string
  /** Legacy alias kept optional */
  txHash?: string | null
}

export type BatchStatus =
  | 'DRAFT'
  | 'SEEDED'
  | 'TWO_LEAVES'
  | 'SIX_LEAVES'
  | 'VINE_TRAINING'
  | 'TOPPING'
  | 'FLOWER_SELECTION'
  | 'POLLINATED'
  | 'FRUIT_SELECTION'
  | 'FRUIT_GROWING'
  | 'NETTING'
  | 'SWEETENING'
  | 'QUARANTINE'
  | 'SAMPLE_TESTING'
  | 'HARVESTED'
  | 'REJECTED'
  | 'ANCHORING'
  | 'ANCHOR_FAILED'
  | 'ACTIVE'
  | 'SHIPPED'
  | 'RECALLED'

export type BatchEvent =
  | 'SEED'
  | 'REACH_TWO_LEAVES'
  | 'REACH_SIX_LEAVES'
  | 'TRAIN_VINE'
  | 'TOP_VINE'
  | 'SELECT_FLOWER'
  | 'POLLINATE'
  | 'SELECT_FRUIT'
  | 'GROW_FRUIT'
  | 'START_NETTING'
  | 'START_SWEETENING'
  | 'START_QUARANTINE'
  | 'START_SAMPLE_TESTING'
  | 'HARVEST'
  | 'REJECT'
  | 'START_ANCHORING'
  | 'ANCHOR_CONFIRMED'
  | 'ANCHOR_FAILED'
  | 'RETRY_ANCHORING'
  | 'SHIP'
  | 'CANCEL_SHIPMENT'
  | 'RECALL'
  | 'TWO_LEAVES'
  | 'SIX_LEAVES'
  | 'VINE_TRAIN'
  | 'TOP'
  | 'SELECT_FLOWERS'
  | 'CHECK_FRUIT'
  | 'NET'

export interface TransitionBatchStatusInput {
  event: BatchEvent
  notes?: string
}

export interface WorkerSummary {
  id: number
  fullName: string
  email: string
  roles: string[]
}

export interface Batch {
  id: number
  batchCode: string
  status: BatchStatus
  locked: boolean
  greenhouseId: number
  greenhouseName: string
  varietyId: number
  varietyName: string
  startDate: number | null
  expectedHarvestDate: number | null
  actualHarvestDate: number | null
  quantityPlanted: number | null
  notes: string | null
  pollinationDate: number | null
  createdBy: number | null
  workerCount: number
  version: number
  createdAt: number | null
  updatedAt: number | null
}

export interface BatchDetail extends Batch {
  growthCycleDays: number | null
  eventCount: number
  assignedUsers: WorkerSummary[]
  allowedNextEvents?: BatchEvent[]
}

export interface BatchCreateInput {
  greenhouseId: number
  varietyId: number
  startDate: number
  expectedHarvestDate?: number | null
  quantityPlanted?: number | null
  notes?: string | null
}

export interface BatchUpdateInput {
  startDate?: number | null
  expectedHarvestDate?: number | null
  actualHarvestDate?: number | null
  quantityPlanted?: number | null
  notes?: string | null
  version?: number
}

export interface BatchListParams {
  lastIndex?: number
  status?: BatchStatus
  greenhouseId?: number
  batchCode?: string
  mine?: boolean
}

export interface CursorPageResponse<T> {
  content: T[]
  lastIndex: number | null
  hasMore: boolean
}

export interface Problem {
  code?: number
  message?: string
  isSuccess?: boolean
  errors?: string[]
  details?: Record<string, string>
}

type Tone = 'success' | 'warning' | 'danger' | 'info' | 'muted'

export const CULTIVATION_STAGES: BatchStatus[] = [
  'DRAFT',
  'SEEDED',
  'TWO_LEAVES',
  'SIX_LEAVES',
  'VINE_TRAINING',
  'TOPPING',
  'FLOWER_SELECTION',
  'POLLINATED',
  'FRUIT_SELECTION',
  'FRUIT_GROWING',
  'NETTING',
  'SWEETENING',
  'QUARANTINE',
  'SAMPLE_TESTING',
  'HARVESTED',
]

export const isCultivatingStatus = (status: BatchStatus): boolean =>
  CULTIVATION_STAGES.slice(1, -2).includes(status)

export const STATUS_META: Record<BatchStatus, { label: string; tone: Tone; locked: boolean }> = {
  DRAFT: { label: 'Nháp', tone: 'muted', locked: false },
  SEEDED: { label: 'Đã xuống giống', tone: 'info', locked: false },
  TWO_LEAVES: { label: '2 lá thật', tone: 'info', locked: false },
  SIX_LEAVES: { label: '6 lá thật', tone: 'info', locked: false },
  VINE_TRAINING: { label: 'Lên dây / Quấn ngọn', tone: 'info', locked: false },
  TOPPING: { label: 'Bấm ngọn', tone: 'info', locked: false },
  FLOWER_SELECTION: { label: 'Chọn hoa', tone: 'info', locked: false },
  POLLINATED: { label: 'Đã thụ phấn', tone: 'info', locked: false },
  FRUIT_SELECTION: { label: 'Chọn trái', tone: 'info', locked: false },
  FRUIT_GROWING: { label: 'Nuôi trái', tone: 'info', locked: false },
  NETTING: { label: 'Tạo lưới', tone: 'info', locked: false },
  SWEETENING: { label: 'Tạo ngọt', tone: 'info', locked: false },
  QUARANTINE: { label: 'Cách ly (PHI)', tone: 'warning', locked: false },
  SAMPLE_TESTING: { label: 'Lấy mẫu & QC', tone: 'warning', locked: false },
  HARVESTED: { label: 'Đã thu hoạch', tone: 'success', locked: false },
  REJECTED: { label: 'Không đạt / Đã hủy', tone: 'danger', locked: false },
  ANCHORING: { label: 'Đang neo blockchain', tone: 'warning', locked: true },
  ANCHOR_FAILED: { label: 'Neo lỗi', tone: 'danger', locked: true },
  ACTIVE: { label: 'Đã kích hoạt', tone: 'success', locked: true },
  SHIPPED: { label: 'Đã xuất kho', tone: 'success', locked: true },
  RECALLED: { label: 'Đã thu hồi', tone: 'danger', locked: true },
}

export const BATCH_EVENT_LABELS: Record<BatchEvent, string> = {
  SEED: 'Xuống giống',
  REACH_TWO_LEAVES: 'Đạt 2 lá thật',
  REACH_SIX_LEAVES: 'Đạt 6 lá thật',
  TRAIN_VINE: 'Lên dây / Quấn ngọn',
  TOP_VINE: 'Bấm ngọn',
  SELECT_FLOWER: 'Chọn hoa cái',
  POLLINATE: 'Thụ phấn',
  SELECT_FRUIT: 'Chọn & tuyển trái',
  GROW_FRUIT: 'Nuôi trái',
  START_NETTING: 'Chuyển tạo lưới',
  START_SWEETENING: 'Chuyển tạo ngọt',
  START_QUARANTINE: 'Bắt đầu cách ly (PHI)',
  START_SAMPLE_TESTING: 'Bắt đầu lấy mẫu QC',
  HARVEST: 'Thu hoạch',
  REJECT: 'Hủy / Loại lô',
  START_ANCHORING: 'Bắt đầu neo chuỗi',
  ANCHOR_CONFIRMED: 'Xác nhận neo chuỗi',
  ANCHOR_FAILED: 'Neo chuỗi thất bại',
  RETRY_ANCHORING: 'Thử lại neo chuỗi',
  SHIP: 'Xuất kho',
  CANCEL_SHIPMENT: 'Hủy xuất kho',
  RECALL: 'Thu hồi lô',
  TWO_LEAVES: 'Đạt 2 lá thật',
  SIX_LEAVES: 'Đạt 6 lá thật',
  VINE_TRAIN: 'Quấn dây',
  TOP: 'Bấm ngọn',
  SELECT_FLOWERS: 'Tuyển bông',
  CHECK_FRUIT: 'Kiểm tra trái',
  NET: 'Lên lưới',
}

/**
 * Nhãn tiếng Việt cho trạng thái neo chuỗi.
 *
 * Backend (`AnchorStatus`, `AnchorStatusEnum`) trả enum tiếng Anh thô —
 * PENDING / SUBMITTED / CONFIRMED / FAILED — và trước đây các modal hiển thị
 * nguyên văn chuỗi đó giữa giao diện tiếng Việt. `FINALIZED` không đến từ
 * backend: nó là nhãn frontend tự đặt cho `privateChain.finalized`.
 */
const ANCHOR_STATUS_LABELS: Record<string, string> = {
  PENDING: 'Chờ xác nhận',
  SUBMITTED: 'Đã gửi giao dịch',
  CONFIRMED: 'Đã xác nhận',
  FINALIZED: 'Đã hoàn tất',
  ANCHORED: 'Đã neo',
  SUCCESS: 'Thành công',
  FAILED: 'Neo lỗi',
  ANCHOR_FAILED: 'Neo lỗi',
  PENDING_OR_NOT_FOUND: 'Chưa tìm thấy trên chuỗi',
}

/**
 * Dịch một trạng thái neo sang tiếng Việt. Giá trị lạ được giữ nguyên thay vì
 * che đi, để lỗi tích hợp còn nhìn thấy được.
 */
export const anchorStatusLabel = (status?: string | null, fallback = 'Chưa neo'): string => {
  if (!status) return fallback
  return ANCHOR_STATUS_LABELS[status.trim().toUpperCase()] ?? status
}

export const ALLOWED_NEXT: Record<BatchStatus, BatchStatus[]> = {
  DRAFT: ['SEEDED'],
  SEEDED: ['TWO_LEAVES', 'REJECTED'],
  TWO_LEAVES: ['SIX_LEAVES', 'REJECTED'],
  SIX_LEAVES: ['VINE_TRAINING', 'REJECTED'],
  VINE_TRAINING: ['TOPPING', 'REJECTED'],
  TOPPING: ['FLOWER_SELECTION', 'REJECTED'],
  FLOWER_SELECTION: ['POLLINATED', 'REJECTED'],
  POLLINATED: ['FRUIT_SELECTION', 'REJECTED'],
  FRUIT_SELECTION: ['FRUIT_GROWING', 'REJECTED'],
  FRUIT_GROWING: ['NETTING', 'REJECTED'],
  NETTING: ['SWEETENING', 'REJECTED'],
  SWEETENING: ['QUARANTINE', 'REJECTED'],
  QUARANTINE: ['SAMPLE_TESTING', 'REJECTED'],
  SAMPLE_TESTING: ['HARVESTED', 'REJECTED'],
  HARVESTED: ['ANCHORING', 'REJECTED'],
  REJECTED: [],
  ANCHORING: ['ACTIVE', 'ANCHOR_FAILED'],
  ANCHOR_FAILED: ['ANCHORING'],
  ACTIVE: ['SHIPPED', 'RECALLED'],
  SHIPPED: ['ACTIVE', 'RECALLED'],
  RECALLED: [],
}

export const isLocked = (status: BatchStatus): boolean => STATUS_META[status]?.locked ?? false

export const epochMsToDateInput = (ms: number | string | null | undefined): string => {
  if (ms == null || ms === '') return ''
  if (typeof ms === 'string') {
    if (/^\d{4}-\d{2}-\d{2}/.test(ms)) return ms.slice(0, 10)
    const numeric = Number(ms)
    if (!Number.isFinite(numeric)) return ''
    ms = numeric
  }
  const d = new Date(ms)
  if (Number.isNaN(d.getTime())) return ''
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

export const dateInputToEpochMs = (iso: string | null | undefined): number | null => {
  if (!iso || !/^\d{4}-\d{2}-\d{2}/.test(iso)) return null
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number)
  if (!y || !m || !d) return null
  return new Date(y, m - 1, d).getTime()
}

export const formatDate = (value: string | number | null | undefined): string => {
  const iso = epochMsToDateInput(value)
  if (!iso) return '—'
  const [year, month, day] = iso.split('-')
  if (!year || !month || !day) return '—'
  return `${day}/${month}/${year}`
}

const ddMMyy = (iso: string): string => {
  const [year, month, day] = iso.slice(0, 10).split('-')
  return `${day}${month}${year?.slice(2) ?? ''}`
}

export const previewBatchCode = (
  greenhouseId: number,
  startDate: string,
  existingCodes: string[],
): string => {
  const base = `DL-GH${greenhouseId}-${ddMMyy(startDate)}`
  const used = existingCodes.filter((code) => code === base || code.startsWith(`${base}-`)).length
  return used === 0 ? base : `${base}-${used + 1}`
}