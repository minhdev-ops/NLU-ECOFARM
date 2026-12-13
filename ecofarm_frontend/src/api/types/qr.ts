/**
 * Kiểu dữ liệu cho màn hình "Danh sách mã QR đã tạo".
 * Khớp DTO `QrCodeListResponse` của backend.
 */

export interface QrCodeItem {
  id: number
  packageId: number
  serial: number
  qrCode: string
  status: 'GENERATED' | 'PRINTED' | 'SUPERSEDED' | string | null
  generatedAt: number | null
  activatedAt: number | null
  scanCount: number | null
  lastScannedAt: number | null
  traceUrl: string
}

export interface QrCodeListResponse {
  batchId: number
  batchCode: string
  /** Số tem khai báo ban đầu (unitCount). */
  declaredUnitCount: number
  /** Số tem thực có, gồm cả tem sinh thêm. */
  totalCodes: number
  printedCodes: number
  fromSerial: number
  toSerial: number
  totalScans: number
  page: {
    content: QrCodeItem[]
    page: number
    size: number
    totalElements: number
    totalPages: number
  }
}

/** Một dòng lịch sử thao tác trên lô (audit log). */
export interface BatchHistoryEntry {
  id: number
  actorId: number | null
  actorName: string | null
  actorEmail: string | null
  action: string
  entity: string
  entityId: number
  detail: string | null
  ipAddr: string | null
  createdAt: number | null
}

/** Nhãn tiếng Việt cho các thao tác đã ghi trên lô. */
export const BATCH_ACTION_LABELS: Record<string, string> = {
  BATCH_CREATE: 'Tạo lô',
  BATCH_UPDATE: 'Sửa thông tin lô',
  BATCH_DELETE: 'Xoá lô',
  BATCH_ADD_WORKERS: 'Phân công công nhân',
  BATCH_REMOVE_WORKERS: 'Bỏ phân công công nhân',
  BATCH_HARVEST: 'Ghi nhận thu hoạch',
  BATCH_ACTIVATE: 'Chốt dữ liệu để neo chuỗi',
  BATCH_ACTIVATED: 'Phát hành tem QR',
  QC_RECORD: 'Ghi kết quả kiểm định',
  QC_REVIEW: 'Duyệt kết quả kiểm định',
  QR_GENERATED: 'In tem QR',
  QR_REPRINT: 'In lại tem QR',
  QR_EXTRA_GENERATED: 'Tạo thêm tem QR',
  ANCHOR_CONFIRMED: 'Neo dữ liệu lên blockchain',
}

export const batchActionLabel = (action: string): string =>
  BATCH_ACTION_LABELS[action] ?? action
