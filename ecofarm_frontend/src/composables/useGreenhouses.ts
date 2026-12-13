import { ref, type Ref } from 'vue'
import { useQueryClient } from '@tanstack/vue-query'
import { catalogService } from '@/api/services/catalog.service'
import type { GreenhouseInput, GreenhouseQuery } from '@/api/types/catalog'
import { useCursorList } from '@/composables/useCursorList'

export const useGreenhouseList = (params: Ref<GreenhouseQuery>) =>
  useCursorList((lastIndex) => catalogService.listGreenhouses({ ...params.value, lastIndex }))

export const useSaveGreenhouseMutation = () => {
  const queryClient = useQueryClient()
  const isSaving = ref(false)
  const saveError = ref<string | null>(null)

  const save = async ({ id, data }: { id?: number; data: GreenhouseInput }) => {
    isSaving.value = true
    saveError.value = null
    try {
      const saved =
        id == null
          ? await catalogService.createGreenhouse(data)
          : await catalogService.updateGreenhouse(id, data)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['greenhouses', 'count'] }),
        queryClient.invalidateQueries({ queryKey: ['batch-lookups'] }),
      ])
      return saved
    } catch (err) {
      saveError.value = err instanceof Error ? err.message : 'Đã xảy ra lỗi'
      throw err
    } finally {
      isSaving.value = false
    }
  }

  const resetSaveError = () => {
    saveError.value = null
  }

  return { save, isSaving, saveError, resetSaveError }
}

export const useDeleteGreenhouseMutation = () => {
  const queryClient = useQueryClient()
  const isDeleting = ref(false)
  const deleteError = ref<string | null>(null)

  const remove = async (id: number) => {
    isDeleting.value = true
    deleteError.value = null
    try {
      const removed = await catalogService.deleteGreenhouse(id)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['greenhouses', 'count'] }),
        queryClient.invalidateQueries({ queryKey: ['batch-lookups'] }),
      ])
      return removed
    } catch (err) {
      deleteError.value = err instanceof Error ? err.message : 'Đã xảy ra lỗi'
      throw err
    } finally {
      isDeleting.value = false
    }
  }

  const resetDeleteError = () => {
    deleteError.value = null
  }

  return { remove, isDeleting, deleteError, resetDeleteError }
}
