import { useMutation, useQuery, useQueryClient } from '@tanstack/vue-query'
import type { Ref } from 'vue'
import { batchService } from '@/api/services/batch.service'
import type { ActivateBatchRequest, ExtraQrRequest, ExportQrParams } from '@/api/types/batch'

export const useAnchorStatusQuery = (batchId: Ref<number>) =>
  useQuery({
    queryKey: ['anchor-status', batchId],
    queryFn: () => batchService.getAnchorStatus(batchId.value).then((r) => r.data),
    refetchInterval: (query) => {
      const data = query.state.data
      const status = data?.batchStatus
      const pub = data?.publicChain
      const hasPendingPublicTx =
        Boolean(pub?.blockchainTxHash || pub?.txHash) &&
        (pub?.status === 'SUBMITTED' || pub?.status === 'PENDING')
      return status === 'ANCHORING' || hasPendingPublicTx ? 3000 : false
    },
  })

export const useProofBundleQuery = (batchId: Ref<number>) =>
  useQuery({
    queryKey: ['proof-bundle', batchId],
    queryFn: () => batchService.getProofBundle(batchId.value).then((r) => r.data),
  })

export const useQrLabelQuery = (batchId: Ref<number>, enabled: () => boolean = () => true) =>
  useQuery({
    queryKey: ['qr-label', batchId],
    queryFn: () => batchService.getQrLabel(batchId.value, 1),
    enabled,
  })

export const useQrCodesQuery = (batchId: Ref<number>, enabled: () => boolean = () => true) =>
  useQuery({
    queryKey: ['qr-codes', batchId],
    queryFn: () => batchService.listQrLabels(batchId.value),
    enabled,
  })

export const useQrExportHistoryQuery = (
  batchId: Ref<number>,
  enabled: () => boolean = () => true,
) =>
  useQuery({
    queryKey: ['qr-export-history', batchId],
    queryFn: () => batchService.listQrExportHistory(batchId.value),
    enabled,
  })

/*
 * Truy xuất công khai chỉ tồn tại sau khi lô đã chốt dữ liệu. Gọi khi lô còn Nháp
 * chỉ nhận 404 — trước đây trang kích hoạt bắn 4 request 404 mỗi lần mở.
 */
export const usePublicTraceQuery = (code: Ref<string>, enabled: () => boolean = () => true) =>
  useQuery({
    queryKey: ['public-trace', code],
    queryFn: () => batchService.getPublicTrace(code.value).then((r) => r.data),
    enabled: () => !!code.value && enabled(),
  })

export const useVerifyTraceQuery = (code: Ref<string>, enabled: () => boolean = () => true) =>
  useQuery({
    queryKey: ['verify-trace', code],
    queryFn: () => batchService.verifyTrace(code.value).then((r) => r.data),
    enabled: () => !!code.value && enabled(),
  })

export const useVerifyTraceMutation = () =>
  useMutation({
    mutationFn: (code: string) => batchService.verifyTrace(code).then((r) => r.data),
  })

export const useActivateBatchMutation = () => {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ batchId, data }: { batchId: number; data: ActivateBatchRequest }) =>
      batchService.activateBatch(batchId, data).then((r) => r.data.data),
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['anchor-status', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['proof-bundle', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-label', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-codes', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-codes-page', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-export-history', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['batches'] })
      queryClient.invalidateQueries({ queryKey: ['batch', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['exported-batches'] })
    },
  })
}

export const useExportQrMutation = () => {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ batchId, params }: { batchId: number; params?: ExportQrParams }) =>
      batchService.exportQrLabels(batchId, params).then((r) => r.data),
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['qr-label', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-codes', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-codes-page', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-export-history', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['exported-batches'] })
    },
  })
}

export const useExtraQrMutation = () => {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ batchId, data }: { batchId: number; data: ExtraQrRequest }) =>
      batchService.generateExtraQrCodes(batchId, data).then((r) => r.data.data),
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['anchor-status', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-codes', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-codes-page', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['qr-export-history', variables.batchId] })
      queryClient.invalidateQueries({ queryKey: ['exported-batches'] })
    },
  })
}
