import axios from '@/api/clients/axios'
import { API_V1 } from '@/api/constants'
import type {
  AnchorAdminRow,
  AnchorPageResponse,
  ChainNodeStatus,
  DailyAnchorRunResponse,
  OutboxProcessResponse,
  ReconciliationPageResponse,
} from '@/api/types/blockchain'

export const blockchainService = {
  getBesuStatus: (): Promise<ChainNodeStatus> =>
    axios
      .get<ChainNodeStatus>(`${API_V1}/block-chain/admin/besu/status`)
      .then((r) => r.data),

  getPolygonStatus: (): Promise<ChainNodeStatus> =>
    axios
      .get<ChainNodeStatus>(`${API_V1}/block-chain/admin/polygon/status`)
      .then((r) => r.data),

  getAnchors: (page = 0, size = 20): Promise<AnchorPageResponse> =>
    axios
      .get<AnchorPageResponse>(`${API_V1}/block-chain/admin/anchors`, {
        params: { page, size },
      })
      .then((r) => r.data),

  retryAnchor: (anchorId: number): Promise<AnchorAdminRow> =>
    axios
      .post<AnchorAdminRow>(`${API_V1}/block-chain/admin/anchors/${anchorId}/retry`)
      .then((r) => r.data),

  getReconciliation: (
    page = 0,
    size = 20,
    onlyMismatch = false,
  ): Promise<ReconciliationPageResponse> =>
    axios
      .get<ReconciliationPageResponse>(`${API_V1}/block-chain/admin/reconciliation`, {
        params: { page, size, onlyMismatch },
      })
      .then((r) => r.data),

  triggerOutboxProcess: (): Promise<OutboxProcessResponse> =>
    axios
      .post<OutboxProcessResponse>(`${API_V1}/block-chain/admin/outbox/process`)
      .then((r) => r.data),

  triggerDailyAnchor: (): Promise<DailyAnchorRunResponse> =>
    axios
      .post<DailyAnchorRunResponse>(`${API_V1}/block-chain/admin/daily-anchor/run`)
      .then((r) => r.data),
}
