export type QcStatus = 'QC_PASSED' | 'FAILED' | 'REJECTED' | 'PENDING_REVIEW' | 'SUPERSEDED'

export interface RecordQcRequest {
  brixSamples: number[]
  weightSamples: number[]
  passed?: boolean
  photoHashes?: string[]
  harvestDate?: number | null
  notes?: string | null
  occurredAt?: number | null
}

export interface ReviewQcRequest {
  decision: 'APPROVED' | 'REJECTED'
  notes: string
}

export interface HarvestRequest {
  harvestedAt?: number | null
  estimatedQuantity?: number | null
  area?: string | null
  notes?: string | null
}

export interface QcCriteriaEvaluation {
  brix?: {
    avgBrix?: number
    standardRange?: string
    passed?: boolean
  }
  weight?: {
    avgWeightKg?: number
    standardRange?: string
    passed?: boolean
  }
  quarantine?: {
    requiredDays?: number
    actualDays?: string | number
    deficitDays?: number
    passed?: boolean
  }
  [key: string]: unknown
}

export interface QcResponse {
  id: number
  eventId?: number | null
  batchId: number
  batchCode: string
  status: QcStatus
  sampleSize?: number | null
  passCount?: number | null
  failCount?: number | null
  avgBrix: number | null
  avgWeightKg: number | null
  minBrix?: number | null
  maxBrix?: number | null
  minWeight?: number | null
  maxWeight?: number | null
  minIsolationDays?: number | null
  toleranceMinBrix?: number | null
  toleranceMaxBrix?: number | null
  toleranceMinWeight?: number | null
  toleranceMaxWeight?: number | null
  passed: boolean | null
  attemptNumber: number | null
  failureReason?: string | null
  quarantineDaysActual?: number | null
  quarantineDaysRequired?: number | null
  quarantineDaysDeficit?: number | null
  brixSamples?: number[] | null
  weightSamples?: number[] | null
  photoHashes?: string[] | null
  inspectedBy?: number | null
  inspectedAt?: number | null
  actorRef?: string | null
  adminDecision?: string | null
  adminNote?: string | null
  reviewedBy?: number | null
  reviewedAt?: number | null
  systemSuggestedPassed?: boolean | null
  expectedHarvestDate?: number | null
  daysSinceSowing?: number | null
  criteriaEvaluation?: QcCriteriaEvaluation | null
  testResults?: Record<string, unknown> | null
  notes?: string | null
  message?: string | null
}

export interface HarvestResponse {
  batchId: number
  batchCode: string
  status: string
  actualHarvestDate?: number | null
  estimatedQuantity?: number | null
  area?: string | null
  eventHash?: string | null
  besuTxHash?: string | null
  besuBlockNumber?: number | null
  explorerUrl?: string | null
  message?: string | null
}
