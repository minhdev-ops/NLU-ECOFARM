import { useMutation, useQuery, useQueryClient } from '@tanstack/vue-query'
import { computed, type Ref } from 'vue'
import { batchService } from '@/api/services/batch.service'
import type { BatchCreateInput, BatchUpdateInput, TransitionBatchStatusInput } from '@/api/types/batch'

/**
 * Người được phân công vào lô.
 *
 * Cần cho trang ghi nhật ký: backend chỉ cho người **đã được phân công** tải ảnh
 * lên (`EventAttachmentFacadeImpl.requireAssigned`), nên UI phải biết trước để
 * không hiện nút chọn ảnh rồi trả 403.
 */
export const useAssignedWorkersQuery = (batchId: Ref<number>, role?: Ref<string | undefined>) =>
  useQuery({
    queryKey: computed(() => ['batches', batchId.value, 'assigned-workers', role?.value]),
    queryFn: () => batchService.listAssignedWorkers(batchId.value, { role: role?.value }),
    enabled: () => batchId.value > 0,
  })

export const useBatchQuery = (id: Ref<number>) =>
  useQuery({
    queryKey: ['batch', id],
    queryFn: () => batchService.getBatch(id.value),
    enabled: () => id.value > 0,
    refetchInterval: 10_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  })

export const useMyBatchesQuery = () =>
  useQuery({
    queryKey: ['batches', 'mine'],
    queryFn: () => batchService.listBatches({ mine: true }),
    staleTime: 0,
    refetchOnMount: 'always',
  })

export const useBatchLookupQuery = () =>
  useQuery({
    queryKey: ['batch-lookups'],
    queryFn: async () => {
      const [greenhouses, varieties] = await Promise.all([
        batchService.listGreenhouses(),
        batchService.listVarieties(),
      ])
      return { greenhouses, varieties }
    },
    staleTime: Infinity,
  })

export const useCreateBatchMutation = () => {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: (input: BatchCreateInput) => batchService.createBatch(input),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['batches'] })
    },
  })
}

export const useUpdateBatchMutation = (id: Ref<number>) => {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: BatchUpdateInput) => batchService.updateBatch(id.value, input),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['batch', id] })
      queryClient.invalidateQueries({ queryKey: ['batches'] })
    },
  })
}

export const useDeleteBatchMutation = () => {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => batchService.deleteBatch(id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['batches'] }),
  })
}

export const useTransitionBatchStatusMutation = (id: Ref<number>) => {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: TransitionBatchStatusInput) => batchService.transitionStatus(id.value, input),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['batch', id] })
      queryClient.invalidateQueries({ queryKey: ['batches'] })
    },
  })
}
