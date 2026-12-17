import { request } from '@/utils/request'

export const categories = ['ADVANCE', 'ARRIVAL', 'ACCEPTANCE', 'WARRANTY', 'OTHER'] as const
export type Category = (typeof categories)[number]
export const categoryNames: Record<Category, string> = {
  ADVANCE: '预付',
  ARRIVAL: '到货',
  ACCEPTANCE: '验收',
  WARRANTY: '质保金',
  OTHER: '其他',
}
export const directions = ['RECEIVE', 'PAY'] as const
export type Direction = (typeof directions)[number]
export const directionNames: Record<Direction, string> = { RECEIVE: '收客户', PAY: '付供应商' }
export const eventTypes = ['SIGN', 'ARRIVAL', 'ACCEPTANCE'] as const
export type EventType = (typeof eventTypes)[number]
export const eventNames: Record<EventType, string> = { SIGN: '签约', ARRIVAL: '到货', ACCEPTANCE: '验收' }
export type ActualKind = 'INVOICE' | 'RECEIPT' | 'PAYMENT'
export type WarrantyStatus =
  | 'DATA_MISSING'
  | 'PENDING_ACCEPTANCE'
  | 'IN_WARRANTY'
  | 'DUE_SOON'
  | 'DUE_TODAY'
  | 'OVERDUE'
  | 'PARTIAL_OVERDUE'
  | 'SETTLED'
export const statusNames: Record<WarrantyStatus, string> = {
  DATA_MISSING: '待补资料',
  PENDING_ACCEPTANCE: '待验收',
  IN_WARRANTY: '质保中',
  DUE_SOON: '即将到期',
  DUE_TODAY: '当日到期',
  OVERDUE: '已逾期',
  PARTIAL_OVERDUE: '部分逾期',
  SETTLED: '已结清',
}

export type Money = number | null
export interface Event {
  type: EventType
  planned: string | null
  actual: string | null
}
export interface Contract {
  code: string
  name: string
  amount: Money
  sign: Event | null
  arrival: Event | null
  acceptance: Event | null
}
export interface Node {
  id: string | null
  contractCode?: string
  subproject: string
  direction: Direction
  category: Category
  seq: number
  base: Money
  ratio: Money
  fixed: Money
  eventType: EventType | null
  invoicePlanned: string | null
  invoiceActual: string | null
  termMonths: number | null
  termDays: number | null
  warrantyMonths: number | null
  dueOverride: string | null
}
export interface Calculated {
  node: Node
  amount: Money
  received: Money
  remaining: Money
  ruleDue: string | null
  due: string | null
}
export interface ActualEntry {
  id: string
  nodeId: string
  kind: ActualKind
  date: string
  amount: number
}
export interface Warranty {
  node: Node
  amount: Money
  received: Money
  remaining: Money
  acceptanceDate: string | null
  ruleDue: string | null
  due: string | null
  daysToDue: number
  status: WarrantyStatus
}
export interface MonthlyBucket {
  month: string
  invoice: Money
  receive: Money
  pay: Money
}
export interface ContractSummary {
  id: string
  code: string
  name: string
  amount: Money
  pendingReceive: Money
  pendingPay: Money
  nearestDue: string | null
}
export interface ContractDetail {
  id: string
  contract: Contract
  calculated: Calculated[]
  actuals: ActualEntry[]
  warranties: Warranty[]
}
export interface Setting {
  prepayRatio: Money
  arrivalRatio: Money
  acceptanceRatio: Money
  warrantyRatio: Money
  accountMonths: number
  warrantyMonths: number
  dueSoonDays: number
}
export interface ContractCreate {
  code: string
  name: string
  subproject?: string
  amount: number
  prepayRatio: number
  arrivalRatio: number
  acceptanceRatio: number
  warrantyRatio: number
  accountMonths: number
  warrantyMonths: number
  signDate?: string | null
  arrivalDate?: string | null
  acceptanceDate?: string | null
  accepted?: boolean
}
export interface ContractReconcile {
  code: string
  forecastAmount: Money
  ledgerAmount: Money
  amountDiff: Money
  forecastReceive: Money
  ledgerReceivable: Money
  receiveDiff: Money
}
export interface ImportedContract {
  code: string
  name: string
  amount: Money
  sign: Event | null
  arrival: Event | null
  acceptance: Event | null
  nodes: Node[]
}
export interface ImportPreview {
  contracts: ImportedContract[]
  warnings: string[]
  nodeCount: number
  reconcile: ContractReconcile[]
}
export interface ImportResult {
  created: number
  updated: number
  skipped: number
  nodes: number
}
export interface WarrantyAlertItem {
  contractCode: string
  contractName: string
  nodeId: string | null
  amount: Money
  received: Money
  remaining: Money
  acceptanceDate: string | null
  dueDate: string | null
  daysToDue: number
  status: WarrantyStatus
}
export interface WarrantyAlertSummary {
  overdueCount: number
  overdueAmount: Money
  dueSoonCount: number
  dueSoonAmount: Money
  pendingCount: number
  items: WarrantyAlertItem[]
}
export interface ReminderRunResult {
  targetUsers: number
  overdueCount: number
  dueSoonCount: number
  notifiedNodes: number
  sent: boolean
  message: string
}

export function money(v: Money | undefined) {
  return v == null
    ? '—'
    : Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

const url = '/contract/forecast'
function fileForm(file: File, overwrite?: boolean) {
  const f = new FormData()
  f.append('file', file)
  if (overwrite !== undefined) f.append('overwrite', String(overwrite))
  return f
}

export const api = {
  setting: () => request<Setting>({ url: url + '/setting' }),
  contracts: () => request<ContractSummary[]>({ url: url + '/contracts' }),
  detail: (code: string) => request<ContractDetail>({ url: url + `/contract/${encodeURIComponent(code)}` }),
  saveContract: (code: string, edit: { name?: string; amount?: Money; sign?: string | null }) =>
    request<string>({ url: url + `/contract/${encodeURIComponent(code)}`, method: 'put', data: edit }),
  createContract: (data: ContractCreate) =>
    request<string>({ url: url + '/contract', method: 'post', data }),
  deleteContract: (code: string) =>
    request<void>({ url: url + `/contract/${encodeURIComponent(code)}`, method: 'delete' }),
  saveEvent: (code: string, edit: { type: EventType; planned: string | null; actual: string | null }) =>
    request<void>({ url: url + `/contract/${encodeURIComponent(code)}/event`, method: 'put', data: edit }),
  saveNode: (code: string, node: Node) =>
    request<string>({ url: url + `/contract/${encodeURIComponent(code)}/node`, method: 'put', data: node }),
  deleteNode: (id: string) => request<void>({ url: url + `/node/${id}`, method: 'delete' }),
  addActual: (nodeId: string, edit: { kind: ActualKind; date: string; amount: number }) =>
    request<string>({ url: url + `/node/${nodeId}/actual`, method: 'post', data: edit }),
  deleteActual: (id: string) => request<void>({ url: url + `/actual/${id}`, method: 'delete' }),
  monthly: (month: string, months = 2) =>
    request<MonthlyBucket[]>({ url: url + '/monthly', params: { month, months } }),
  warranties: () => request<Warranty[]>({ url: url + '/warranties' }),
  warrantyAlerts: () => request<WarrantyAlertSummary>({ url: url + '/warranties/alerts' }),
  sendWarrantyReminder: (force = true) =>
    request<ReminderRunResult>({ url: url + '/warranties/remind', method: 'post', params: { force } }),
  reconcile: () => request<ContractReconcile[]>({ url: url + '/reconcile' }),
  saveSetting: (s: Setting) => request<void>({ url: url + '/setting', method: 'put', data: s }),
  importPreview: (file: File) =>
    request<ImportPreview>({ url: url + '/import/preview', method: 'post', data: fileForm(file) }),
  importNow: (file: File, overwrite: boolean) =>
    request<ImportResult>({ url: url + '/import', method: 'post', data: fileForm(file, overwrite) }),
  template: () => request<Blob>({ url: url + '/import/template', responseType: 'blob' }),
}
