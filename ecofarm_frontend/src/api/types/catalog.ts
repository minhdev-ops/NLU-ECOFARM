export type GreenhouseStatus = 'ACTIVE' | 'INACTIVE' | 'MAINTENANCE'

export interface CursorPageResponse<T> {
  content: T[]
  lastIndex: number | null
  hasMore: boolean
}

export interface GreenhouseQuery {
  status?: string
  keyword?: string
  active?: string
  lastIndex?: number
}

export interface VarietyQuery {
  keyword?: string
  active?: string
  lastIndex?: number
}

export interface CertificateQuery {
  greenhouseId?: number
  expiringInDays?: number
  lastIndex?: number
}

export interface Greenhouse {
  id: number
  code: string | null
  name: string
  location: string | null
  gpsLat: number | null
  gpsLng: number | null
  areaSqm: number | null
  status: GreenhouseStatus
  active: boolean
  version: number
  batchCount: number
}

export interface GreenhouseInput {
  code: string
  name: string
  location?: string | null
  gpsLat?: number | null
  gpsLng?: number | null
  areaSqm?: number | null
  status?: GreenhouseStatus
  active?: boolean
  version?: number
}

export interface Variety {
  id: number
  code: string | null
  name: string
  description: string | null
  growthCycleDays: number | null
  minBrix: number | null
  maxBrix: number | null
  minWeight: number | null
  maxWeight: number | null
  minIsolationDays: number | null
  toleranceMinBrix: number | null
  toleranceMaxBrix: number | null
  toleranceMinWeight: number | null
  toleranceMaxWeight: number | null
  active: boolean
  version: number
  batchCount: number
  createdAt?: number | null
  updatedAt?: number | null
}

export interface VarietyInput {
  code: string
  name: string
  description?: string | null
  growthCycleDays?: number | null
  minBrix: number
  maxBrix: number
  minWeight: number
  maxWeight: number
  minIsolationDays?: number | null
  toleranceMinBrix?: number | null
  toleranceMaxBrix?: number | null
  toleranceMinWeight?: number | null
  toleranceMaxWeight?: number | null
  active?: boolean
  version?: number
}

export type CertType = 'VIETGAP' | 'GLOBALGAP' | 'ORGANIC_INTERNAL'

export interface Certificate {
  id: number
  greenhouseId: number | null
  certType: CertType | string
  certNo: string
  validFrom: string | null
  validTo: string | null
  fileKey: string | null
  active: boolean
  version: number
  createdAt: number
  updatedAt: number
  downloadUrl: string | null
}

export interface CertificateInput {
  greenhouseId: number | null
  certType: string
  certNo: string
  validFrom: string
  validTo: string
  fileKey?: string | null
  active?: boolean
  version?: number
}

export const CERT_TYPE_LABELS: Record<string, string> = {
  VIETGAP: 'VietGAP',
  GLOBALGAP: 'GlobalGAP',
  ORGANIC_INTERNAL: 'Organic (nội bộ)',
}

export const GREENHOUSE_STATUS_LABELS: Record<GreenhouseStatus, string> = {
  ACTIVE: 'Đang hoạt động',
  INACTIVE: 'Ngừng hoạt động',
  MAINTENANCE: 'Bảo trì',
}
