import axios from '@/api/clients/axios'
import { API_V1 } from '@/api/constants'
import type { ApiResponse } from '@/api/types/common'
import type { EventAttachment } from '@/api/types/event'

export interface CreateAttachmentInput {
  eventId: number
  file: File
  description?: string
}

export const attachmentService = {
  createAttachment: (input: CreateAttachmentInput) => {
    const formData = new FormData()
    formData.append('eventId', input.eventId.toString())
    if (input.description?.trim()) {
      formData.append('description', input.description.trim())
    }
    formData.append('file', input.file)

    return axios
      .post<ApiResponse<boolean>>(`${API_V1}/event-attachments`, formData, {
        headers: {
          'Content-Type': undefined,
        },
      })
      .then((r) => r.data.data)
  },

  listByEvent: (eventId: number) =>
    axios
      .get<ApiResponse<EventAttachment[]>>(`${API_V1}/event-attachments`, {
        params: { eventId },
      })
      .then((r) => r.data.data),
}
