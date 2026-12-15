import type { BatchStatus } from './batch'
import { allowedEventTypesForStatus } from './event'

export type TaskStatus = 'ASSIGNED' | 'COMPLETED' | 'UNCOMPLETED' | 'CANCELLED'

export type TaskType =
  | 'SOWING'
  | 'POLLINATION'
  | 'IRRIGATE'
  | 'FERTILIZE_IRRIGATE'
  | 'SPRAY_PESTICIDE'
  | 'PRUNE_SHOOTS'
  | 'POLLINATION_ISOLATION'
  | 'GROWTH_MILESTONE'
  | 'VINE_TRAINING'
  | 'TOPPING_PRUNING'
  | 'FLOWER_SELECTION'
  | 'FRUIT_SELECTION'
  | 'FRUIT_GROWTH_CHECK'
  | 'NETTING'
  | 'SWEETENING_START'
  | 'NOTE'
  | 'START_SAMPLE_TESTING'
  | 'HARVEST'

export const FARMER_TASK_TYPES: TaskType[] = [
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
  'POLLINATION_ISOLATION',
  'IRRIGATE',
  'FERTILIZE_IRRIGATE',
  'SPRAY_PESTICIDE',
  'PRUNE_SHOOTS',
  'NOTE',
]

export const QC_TASK_TYPES: TaskType[] = ['START_SAMPLE_TESTING', 'HARVEST']

export const allowedTaskTypesForStatus = (
  status: BatchStatus | undefined,
  role: 'FARMER' | 'QUALITY_CONTROL',
): TaskType[] => {
  if (!status) {
    return role === 'FARMER' ? FARMER_TASK_TYPES : QC_TASK_TYPES
  }
  if (role === 'QUALITY_CONTROL') {
    if (status === 'QUARANTINE') return ['START_SAMPLE_TESTING']
    if (status === 'SAMPLE_TESTING') return ['START_SAMPLE_TESTING', 'HARVEST']
    return []
  }
  const allowed = new Set<string>(allowedEventTypesForStatus(status))
  return FARMER_TASK_TYPES.filter((t) => allowed.has(t))
}

export interface BatchTask {
  id: number
  batchId: number
  workerId: number | null
  workerName: string | null
  taskType: string
  description: string | null
  assignedById: number | null
  assignedAt: number | null
  dueDate: number | null
  completedAt: number | null
  status: TaskStatus
  eventId: number | null
  completionEventId: number | null
}

export interface CreateTaskInput {
  workerId: number
  taskType: TaskType
  dueDate?: number | null
  description?: string
}

export interface CompleteTaskInput {
  occurredAt: string
  data: Record<string, unknown>
  notes?: string
}

export const TASK_TYPE_LABELS: Record<string, string> = {
  SOWING: 'Xuống giống',
  POLLINATION: 'Thụ phấn',
  IRRIGATE: 'Tưới nước',
  FERTILIZE_IRRIGATE: 'Bón phân',
  SPRAY_PESTICIDE: 'Phun thuốc',
  PRUNE_SHOOTS: 'Tỉa chồi',
  POLLINATION_ISOLATION: 'Cách li',
  GROWTH_MILESTONE: 'Ra lá',
  VINE_TRAINING: 'Quấn dây',
  TOPPING_PRUNING: 'Bấm ngọn',
  FLOWER_SELECTION: 'Tuyển bông',
  FRUIT_SELECTION: 'Tuyển trái',
  FRUIT_GROWTH_CHECK: 'Kiểm tra trái',
  NETTING: 'Lên lưới',
  SWEETENING_START: 'Bắt đầu tạo ngọt',
  NOTE: 'Ghi chú',
  START_SAMPLE_TESTING: 'Bắt đầu lấy mẫu kiểm định',
  HARVEST: 'Thu hoạch',
}

export const TASK_STATUS_LABELS: Record<TaskStatus, string> = {
  ASSIGNED: 'Đang thực hiện',
  COMPLETED: 'Hoàn thành',
  UNCOMPLETED: 'Chưa hoàn thành',
  CANCELLED: 'Đã hủy',
}

export const TASK_STATUS_TONES: Record<TaskStatus, 'success' | 'warning' | 'danger' | 'info' | 'muted'> = {
  ASSIGNED: 'warning',
  COMPLETED: 'success',
  UNCOMPLETED: 'danger',
  CANCELLED: 'muted',
}

export const TASK_FIELDS: Record<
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
    { key: 'amountKg', label: 'Khối lượng (kg)', type: 'number' },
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
  START_SAMPLE_TESTING: [],
  HARVEST: [],
}
