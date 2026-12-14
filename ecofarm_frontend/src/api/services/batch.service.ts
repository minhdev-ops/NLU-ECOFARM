import axios from '@/api/clients/axios'
import { API_V1,API_V2 } from '@/api/constants'
import type { ApiResponse } from '@/api/types/common'
import type {
  ActivateBatchRequest,
  ActivateResponse,
  AnchorStatus,
  Batch,
  BatchCreateInput,
  BatchDetail,
  BatchListParams,
  BatchUpdateInput,
  CursorPageResponse,
  ExportQrParams,
  ExportedBatch,
  ExportedBatchParams,
  ExtraQrRequest,
  ExtraQrResponse,
  OnChainLedgerData,
  ProofBundle,
  PublicTrace,
  QrExportHistory,
  QrLabelPreview,
  TraceLedgerResponse,
  TransitionBatchStatusInput,
  VerifyResult,
  WorkerSummary,
} from '@/api/types/batch'
import { catalogService } from '@/api/services/catalog.service'
import type { BatchHistoryEntry, QrCodeListResponse } from '@/api/types/qr'

export const batchService = {
  activateBatch: (batchId: number, data: ActivateBatchRequest) =>
    axios.post<ApiResponse<ActivateResponse>>(`${API_V2}/batches/${batchId}/activate`, data),

  exportQrLabels: (batchId: number, params?: ExportQrParams) =>
    axios.get(`${API_V1}/batches/${batchId}/qr`, {
      params,
      responseType: 'blob',
    }),

  getQrLabel: (batchId: number, serial = 1) =>
    axios
      .get<ApiResponse<QrLabelPreview>>(`${API_V1}/batches/${batchId}/qr/label`, {
        params: { serial },
      })
      .then((r) => r.data.data),

  generateExtraQrCodes: (batchId: number, data: ExtraQrRequest) =>
    axios.post<ApiResponse<ExtraQrResponse>>(`${API_V1}/batches/${batchId}/qr/extra`, data),

  listQrLabels: (batchId: number) =>
    axios
      .get<ApiResponse<QrLabelPreview[]>>(`${API_V2}/batches/${batchId}/qr/codes`)
      .then((r) => r.data.data),

  listQrExportHistory: (batchId: number) =>
    axios
      .get<ApiResponse<QrExportHistory[]>>(`${API_V1}/batches/${batchId}/qr/export-history`)
      .then((r) => r.data.data),

  /** Danh sách tem QR đã tạo — có phân trang, KHÔNG tự sinh tem. */
  listQrCodesPage: (batchId: number, params: { page?: number; size?: number; keyword?: string }) =>
    axios
      .get<ApiResponse<QrCodeListResponse>>(`${API_V1}/batches/${batchId}/qr/codes/page`, { params })
      .then((r) => r.data.data),

  /** Lịch sử thao tác trên lô (audit log): ai làm gì, khi nào. */
  listBatchHistory: (batchId: number) =>
    axios
      .get<ApiResponse<BatchHistoryEntry[]>>(`${API_V1}/batches/${batchId}/history`)
      .then((r) => r.data.data),

  listExportedBatches: (params: ExportedBatchParams) =>
    axios
      .get<ApiResponse<CursorPageResponse<ExportedBatch>>>(`${API_V1}/batches/exported`, { params })
      .then((r) => r.data.data),

  getAnchorStatus: (batchId: number) =>
    axios.get<AnchorStatus>(`${API_V1}/block-chain/batches/${batchId}/anchor-status`),

  getProofBundle: (batchId: number) =>
    axios.get<ProofBundle>(`${API_V1}/block-chain/batches/${batchId}/proof-bundle`),

  getPublicTrace: (code: string) =>
    axios.get<PublicTrace>(`${API_V1}/block-chain/public/trace/${code}`),

  verifyTrace: (code: string) =>
    axios.post<VerifyResult>(`${API_V1}/block-chain/public/trace/${code}/verify`),

  getTraceLedger: (code: string) =>
    axios.get<TraceLedgerResponse>(`${API_V1}/block-chain/public/trace/${code}/ledger`),

  getLedgerTransaction: (txHash: string, chain: 'besu' | 'polygon' = 'besu') =>
    axios.get<OnChainLedgerData>(`${API_V1}/block-chain/public/ledger/tx/${txHash}`, {
      params: { chain },
    }),

  listBatches: (params: BatchListParams) =>
    axios
      .get<ApiResponse<CursorPageResponse<Batch>>>(`${API_V1}/batches`, { params })
      .then((r) => r.data.data),

  /** Tổng số lô khớp bộ lọc (không phân trang) — cho dải số liệu tổng. */
  countBatches: (params: BatchListParams = {}) =>
    axios
      .get<ApiResponse<number>>(`${API_V1}/batches/statistics`, { params })
      .then((r) => r.data.data),

  getBatch: (id: number) =>
    axios.get<ApiResponse<BatchDetail>>(`${API_V1}/batches/${id}`).then((r) => r.data.data),

  createBatch: (input: BatchCreateInput) =>
    axios.post<ApiResponse<BatchDetail>>(`${API_V1}/batches`, input).then((r) => r.data.data),

  updateBatch: (id: number, input: BatchUpdateInput) =>
    axios.patch<ApiResponse<BatchDetail>>(`${API_V1}/batches/${id}`, input).then((r) => r.data.data),

  deleteBatch: (id: number) =>
    axios.delete<ApiResponse<boolean>>(`${API_V1}/batches/${id}`).then((r) => r.data.data),

  transitionStatus: (id: number, input: TransitionBatchStatusInput) =>
    axios
      .post<ApiResponse<BatchDetail>>(`${API_V1}/batches/${id}/status`, input)
      .then((r) => r.data.data),

  addWorkers: (batchId: number, userIds: number[]) =>
    axios
      .post<ApiResponse<boolean>>(`${API_V1}/batches/${batchId}/workers`, { userIds })
      .then((r) => r.data.data),

  removeWorkers: (batchId: number, userIds: number[]) =>
    axios
      .delete<ApiResponse<boolean>>(`${API_V1}/batches/${batchId}/workers`, { data: { userIds } })
      .then((r) => r.data.data),

  listWorkers: (params?: { lastIndex?: number; role?: string }) =>
    axios
      .get<ApiResponse<CursorPageResponse<WorkerSummary>>>(`${API_V1}/batches/workers`, { params })
      .then((r) => r.data.data),

  listAssignedWorkers: (batchId: number, params?: { lastIndex?: number; role?: string }) =>
    axios
      .get<ApiResponse<CursorPageResponse<WorkerSummary>>>(`${API_V1}/batches/${batchId}/workers`, {
        params,
      })
      .then((r) => r.data.data),

  listGreenhouses: () => catalogService.fetchAllGreenhouses(),

  listVarieties: () => catalogService.fetchAllVarieties(),
}
