import type { BatchStatus } from './batch'

export type EventType =
  | 'SOWING'
  | 'POLLINATION'
  | 'FERTILIZE_IRRIGATE'
  | 'SPRAY_PESTICIDE'
  | 'POLLINATION_ISOLATION'
  | 'BRIX_MEASUREMENT'
  | 'HARVEST'
  | 'NOTE'
  | 'PRUNE_SHOOTS'
  | 'IRRIGATE'
  | 'GROWTH_MILESTONE'
  | 'VINE_TRAINING'
  | 'TOPPING_PRUNING'
  | 'FLOWER_SELECTION'
  | 'FRUIT_SELECTION'
  | 'FRUIT_GROWTH_CHECK'
  | 'NETTING'
  | 'SWEETENING_START'
  | 'TASK_ASSIGNED'
  | 'EVENT_APPROVED'
  | 'EVENT_REJECTED'
  | 'QC'

export type EventReviewStatus = 'UNREVIEWED' | 'APPROVED' | 'REJECTED'

export type EventChainStatus = 'PENDING' | 'CONFIRMED' | 'SUPERSEDED'

export interface CultivationEvent {
  id: number
  batchId: number
  seq: number | null
  eventType: EventType
  status: EventChainStatus | null
  reviewStatus: EventReviewStatus
  data: Record<string, unknown> | null
  notes: string | null
  eventHash: string | null
  prevHash?: string | null
  merkleProof?: string | null
  recordedById: number | null
  recordedByName: string | null
  occurredAt: string | number | null
  recordedAt: string | number | null
  reviewedById?: number | null
  reviewedAt?: number | null
  amendsEventId: number | null
  batchCode?: string | null
  greenhouseId?: number | null
  greenhouseName?: string | null
  pendingApproverId?: number | null
  assignerId?: number | null
  assignerActive?: boolean | null
  amendReason?: string | null
  taskId?: number | null
}

export interface EventAttachment {
  id: number
  eventId: number
  fileUrl: string
  fileType: string | null
  fileSize: number | null
  description: string | null
  createdAt: number | null
}

export type AmendReason =
  | 'TASK_COMPLETED'
  | 'TASK_NOT_COMPLETED'
  | 'POOR_QUALITY'
  | 'WRONG_QUANTITY'
  | 'WRONG_BED'
  | 'WRONG_TIME'
  | 'OTHER'

export const AMEND_REASON_LABELS: Record<AmendReason, string> = {
  TASK_COMPLETED: 'Xác nhận hoàn thành công việc',
  TASK_NOT_COMPLETED: 'Không hoàn thành công việc',
  POOR_QUALITY: 'Thiếu chất lượng / Không đạt yêu cầu',
  WRONG_QUANTITY: 'Sai số lượng',
  WRONG_BED: 'Sai luống / khu vực',
  WRONG_TIME: 'Sai thời điểm',
  OTHER: 'Lý do khác',
}

export const AMEND_REASONS_REQUIRING_NOTE = new Set<AmendReason>([
  'OTHER',
  'TASK_NOT_COMPLETED',
  'POOR_QUALITY',
])

export const AMEND_REASONS_REOPENING_TASK = new Set<AmendReason>([
  'TASK_NOT_COMPLETED',
  'POOR_QUALITY',
])

export interface RejectEventInput {
  reason: string
}

export interface ReassignApproverInput {
  engineerId: number
}

export interface AmendEventInput {
  occurredAt: string
  data: Record<string, unknown>
  amendReason: AmendReason
  notes?: string
}

export interface CreateEventInput {
  eventType: EventType
  schemaVersion: number
  occurredAt: string
  data: Record<string, unknown>
  notes?: string
}

type Tone = 'success' | 'warning' | 'danger' | 'info' | 'muted'

export const LOG_EVENT_TYPES = [
  'SOWING',
  'GROWTH_MILESTONE',
  'VINE_TRAINING',
  'TOPPING_PRUNING',
  'FLOWER_SELECTION',
  'POLLINATION',
  'FRUIT_SELECTION',
  'FRUIT_GROWTH_CHECK',
  'NETTING',
  'SWEETENING_START',
  'IRRIGATE',
  'FERTILIZE_IRRIGATE',
  'SPRAY_PESTICIDE',
  'PRUNE_SHOOTS',
  'POLLINATION_ISOLATION',
  'NOTE',
] as const

export const EVENT_TYPE_LABELS: Record<EventType, string> = {
  POLLINATION: 'Thụ phấn',
  IRRIGATE: 'Tưới nước',
  FERTILIZE_IRRIGATE: 'Bón phân',
  SPRAY_PESTICIDE: 'Phun thuốc',
  PRUNE_SHOOTS: 'Tỉa chồi',
  GROWTH_MILESTONE: 'Ra lá',
  VINE_TRAINING: 'Quấn dây',
  TOPPING_PRUNING: 'Bấm ngọn',
  FLOWER_SELECTION: 'Tuyển bông',
  FRUIT_SELECTION: 'Tuyển trái',
  FRUIT_GROWTH_CHECK: 'Kiểm tra trái',
  NETTING: 'Lên lưới',
  SWEETENING_START: 'Bắt đầu tạo ngọt',
  POLLINATION_ISOLATION: 'Cách li',
  NOTE: 'Ghi chú',
  SOWING: 'Xuống giống',
  BRIX_MEASUREMENT: 'Đo Brix',
  HARVEST: 'Thu hoạch',
  TASK_ASSIGNED: 'Giao việc',
  EVENT_APPROVED: 'Duyệt',
  EVENT_REJECTED: 'Từ chối',
  QC: 'Kiểm định',
}

export const EVENT_TYPE_ICONS: Record<string, string> = {
  SOWING: 'seedling',
  POLLINATION: 'seedling',
  IRRIGATE: 'droplet',
  FERTILIZE_IRRIGATE: 'leaf',
  SPRAY_PESTICIDE: 'droplet',
  PRUNE_SHOOTS: 'scissors',
  GROWTH_MILESTONE: 'seedling',
  VINE_TRAINING: 'seedling',
  TOPPING_PRUNING: 'scissors',
  FLOWER_SELECTION: 'leaf',
  FRUIT_SELECTION: 'leaf',
  FRUIT_GROWTH_CHECK: 'clipboard-check',
  NETTING: 'leaf',
  SWEETENING_START: 'droplet',
  POLLINATION_ISOLATION: 'ban',
  BRIX_MEASUREMENT: 'clipboard-check',
  NOTE: 'pen-to-square',
}

export const REVIEW_STATUS_LABELS: Record<EventReviewStatus, string> = {
  UNREVIEWED: 'Chờ duyệt',
  APPROVED: 'Đã duyệt',
  REJECTED: 'Từ chối',
}

export const REVIEW_STATUS_TONES: Record<EventReviewStatus, Tone> = {
  UNREVIEWED: 'warning',
  APPROVED: 'success',
  REJECTED: 'danger',
}

export const CHAIN_STATUS_LABELS: Record<EventChainStatus, string> = {
  PENDING: 'Chờ ghi chuỗi',
  CONFIRMED: 'Đã ghi chuỗi',
  SUPERSEDED: 'Đã thay thế',
}

export const CHAIN_STATUS_TONES: Record<EventChainStatus, Tone> = {
  PENDING: 'muted',
  CONFIRMED: 'success',
  SUPERSEDED: 'muted',
}

export const EVENT_FIELDS: Record<
  string,
  { key: string; label: string; type: 'number' | 'text' | 'datetime-local' | 'select'; options?: string[] }[]
> = {
  SOWING: [
    { key: 'varietyId', label: 'Mã giống', type: 'number' },
    { key: 'sowDate', label: 'Ngày xuống giống', type: 'datetime-local' },
    { key: 'seedLot', label: 'Lô hạt giống', type: 'text' },
    { key: 'quantity', label: 'Số lượng hạt / cây', type: 'number' },
  ],
  POLLINATION: [
    { key: 'pollinationDate', label: 'Ngày thụ phấn', type: 'datetime-local' },
    { key: 'method', label: 'Phương pháp', type: 'select', options: ['manual', 'bee'] },
    { key: 'flowerCount', label: 'Số hoa', type: 'number' },
  ],
  IRRIGATE: [
    { key: 'waterLiters', label: 'Lượng nước (lít)', type: 'number' },
    { key: 'appliedAt', label: 'Thời điểm', type: 'datetime-local' },
  ],
  FERTILIZE_IRRIGATE: [
    { key: 'fertilizerName', label: 'Loại phân', type: 'text' },
    { key: 'amountKg', label: 'Khối lượng', type: 'number' },
    { key: 'unit', label: 'Đơn vị', type: 'select', options: ['kg', 'l'] },
    { key: 'appliedAt', label: 'Thời điểm', type: 'datetime-local' },
  ],
  SPRAY_PESTICIDE: [
    { key: 'pesticideName', label: 'Tên thuốc', type: 'text' },
    { key: 'dosage', label: 'Liều lượng', type: 'number' },
    { key: 'unit', label: 'Đơn vị', type: 'select', options: ['ml', 'g'] },
    { key: 'appliedAt', label: 'Thời điểm phun', type: 'datetime-local' },
  ],
  PRUNE_SHOOTS: [
    { key: 'shootsRemoved', label: 'Số chồi đã tỉa', type: 'number' },
    { key: 'note', label: 'Ghi chú', type: 'text' },
  ],
  POLLINATION_ISOLATION: [
    { key: 'stoppedAt', label: 'Thời điểm ngừng', type: 'datetime-local' },
    { key: 'isolationDays', label: 'Số ngày cách li', type: 'number' },
    { key: 'reason', label: 'Lý do', type: 'text' },
  ],
  BRIX_MEASUREMENT: [
    { key: 'brix', label: 'Độ Brix (°Bx)', type: 'number' },
    { key: 'sampleCount', label: 'Số mẫu đo', type: 'number' },
    { key: 'measuredAt', label: 'Thời điểm đo', type: 'datetime-local' },
  ],
  NOTE: [{ key: 'text', label: 'Nội dung ghi chú', type: 'text' }],
  GROWTH_MILESTONE: [
    { key: 'stage', label: 'Giai đoạn', type: 'select', options: ['TWO_LEAVES', 'SIX_LEAVES'] },
    { key: 'observedAt', label: 'Thời điểm quan sát', type: 'datetime-local' },
  ],
  VINE_TRAINING: [
    { key: 'method', label: 'Phương pháp', type: 'text' },
    { key: 'completedAt', label: 'Hoàn thành', type: 'datetime-local' },
  ],
  TOPPING_PRUNING: [
    { key: 'nodeCount', label: 'Số nút', type: 'number' },
    { key: 'completedAt', label: 'Hoàn thành', type: 'datetime-local' },
  ],
  FLOWER_SELECTION: [
    { key: 'selectedCount', label: 'Số lượng chọn', type: 'number' },
    { key: 'rejectedCount', label: 'Số lượng loại', type: 'number' },
    { key: 'completedAt', label: 'Hoàn thành', type: 'datetime-local' },
  ],
  FRUIT_SELECTION: [
    { key: 'selectedCount', label: 'Số lượng chọn', type: 'number' },
    { key: 'rejectedCount', label: 'Số lượng loại', type: 'number' },
    { key: 'completedAt', label: 'Hoàn thành', type: 'datetime-local' },
  ],
  FRUIT_GROWTH_CHECK: [
    { key: 'avgDiameterCm', label: 'Đường kính TB (cm)', type: 'number' },
    { key: 'avgWeightGrams', label: 'Khối lượng TB (g)', type: 'number' },
    { key: 'observedAt', label: 'Thời điểm kiểm tra', type: 'datetime-local' },
  ],
  NETTING: [
    { key: 'nettingType', label: 'Loại lưới', type: 'text' },
    { key: 'completedAt', label: 'Hoàn thành', type: 'datetime-local' },
  ],
  SWEETENING_START: [
    { key: 'startDate', label: 'Ngày bắt đầu', type: 'datetime-local' },
    { key: 'expectedDays', label: 'Số ngày dự kiến', type: 'number' },
  ],
}

export const FIELD_OPTION_LABELS: Record<string, string> = {
  TWO_LEAVES: '2 lá thật',
  SIX_LEAVES: '6 lá thật',
  manual: 'Thủ công',
  bee: 'Ong thụ phấn',
  kg: 'kg',
  l: 'lít',
  ml: 'ml',
  g: 'g',
}

const FERTILIZABLE = new Set<BatchStatus>([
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
])

const ACTIVE_CULTIVATION = new Set<BatchStatus>([
  ...FERTILIZABLE,
  'QUARANTINE',
  'SAMPLE_TESTING',
])

export const allowedEventTypesForStatus = (status: BatchStatus): EventType[] => {
  const allowed: EventType[] = []
  if (status === 'DRAFT') allowed.push('SOWING')
  if (status === 'SEEDED' || status === 'TWO_LEAVES') allowed.push('GROWTH_MILESTONE')
  if (status === 'SIX_LEAVES') allowed.push('VINE_TRAINING')
  if (status === 'VINE_TRAINING') allowed.push('TOPPING_PRUNING')
  if (status === 'TOPPING') allowed.push('FLOWER_SELECTION')
  if (status === 'FLOWER_SELECTION' || status === 'POLLINATED') allowed.push('POLLINATION')
  if (status === 'POLLINATED') allowed.push('FRUIT_SELECTION')
  if (status === 'FRUIT_SELECTION' || status === 'FRUIT_GROWING') allowed.push('FRUIT_GROWTH_CHECK')
  if (status === 'FRUIT_GROWING') allowed.push('NETTING')
  if (status === 'NETTING') allowed.push('SWEETENING_START')
  if (ACTIVE_CULTIVATION.has(status)) allowed.push('IRRIGATE', 'PRUNE_SHOOTS')
  if (FERTILIZABLE.has(status)) allowed.push('FERTILIZE_IRRIGATE', 'SPRAY_PESTICIDE')
  if (status === 'SWEETENING' || status === 'QUARANTINE') allowed.push('POLLINATION_ISOLATION')
  allowed.push('NOTE')
  return allowed
}

export const isAmendableEvent = (event: CultivationEvent | null | undefined): boolean => {
  if (!event || event.status === 'SUPERSEDED') return false
  if (event.reviewStatus === 'APPROVED' || event.reviewStatus === 'REJECTED') return false
  if (event.status === 'CONFIRMED') return false
  return event.eventType in EVENT_FIELDS
}

export const formatEventTime = (value: string | number | null | undefined): string =>
  value ? new Date(value).toLocaleString('vi-VN') : '—'
