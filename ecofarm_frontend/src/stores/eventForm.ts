import { defineStore } from 'pinia'
import { ref } from 'vue'
import type { EventType } from '@/api/types/event'

export const useEventFormStore = defineStore('eventForm', () => {
  const eventType = ref<EventType | ''>('')
  const occurredAt = ref('')
  const data = ref<Record<string, unknown>>({})
  const notes = ref('')

  const reset = () => {
    eventType.value = ''
    occurredAt.value = ''
    data.value = {}
    notes.value = ''
  }

  const setEventType = (type: EventType) => {
    eventType.value = type
    data.value = {}
  }

  return { eventType, occurredAt, data, notes, reset, setEventType }
})
