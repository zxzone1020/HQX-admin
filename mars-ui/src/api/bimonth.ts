import { request } from '@/utils/request'

export const kinds = ['INVOICE', 'PAY', 'RECEIVE'] as const
export type Kind = (typeof kinds)[number]
export const kindNames: Record<Kind, string> = { INVOICE: '开票', PAY: '付供应商', RECEIVE: '收客户款' }
export type Money = number | null
export interface Balance {
  code: string
  name: string
  sourceRow: number
  amount: Money
  unbilled: Money
  payable: Money
  receivable: Money
  rawInvoice: string
  rawPay: string
  rawReceipt: string
}
export interface Actual {
  date: string | null
  amount: Money
}
export interface Plan {
  kind: Kind
  percent: number | null
  due: string | null
  actuals: Actual[]
}
export interface Batch {
  id: string
  asOf: string
  filename: string
}
export interface Row {
  balance: Balance
  plans: Plan[]
  figures: Money[]
  firstIssued: boolean
  secondIssued: boolean
}
export interface Report {
  batch: Batch | null
  activeId: string | null
  revision: string
  batches: Batch[]
  first: string
  second: string
  rows: Row[]
  total: Money[]
}
export interface Comparison {
  current: Balance
  previous: Balance | null
  pendingBefore: Money[]
  pendingAfter: Money[]
  absorbedActuals: number
  warnings: string[]
  conflict: string | null
}
export interface Preview {
  digest: string
  existing: string | null
  revision: string
  contracts: Comparison[]
  notices: string[]
}
export interface ContractSavePayload {
  batchId?: string | null
  revision: string
  asOf?: string | null
  code: string
  name: string
  amount: Money
  unbilled: Money
  payable: Money
  receivable: Money
}
export function amount(v: Money | undefined) {
  return v == null
    ? '—'
    : Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
export function pool(b: Balance, k: Kind) {
  return k === 'INVOICE' ? b.unbilled : k === 'PAY' ? b.payable : b.receivable
}
const url = '/contract/bimonth'
function form(file: File, asOf: string) {
  const f = new FormData()
  f.append('file', file)
  f.append('asOf', asOf)
  return f
}
export const api = {
  report: (month?: string, batch?: string) =>
    request<Report>({ url: url + '/report', params: { month, batch } }),
  preview: (file: File, asOf: string) =>
    request<Preview>({ url: url + '/preview', method: 'post', data: form(file, asOf) }),
  import: (file: File, asOf: string, p: Preview, absorbed: boolean) => {
    const f = form(file, asOf)
    f.append('digest', p.digest)
    f.append('revision', String(p.revision))
    f.append('absorbed', String(absorbed))
    return request<string>({ url: url + '/import', method: 'post', data: f })
  },
  save: (batchId: string, revision: string, code: string, plans: Plan[]) =>
    request({ url: url + '/plan', method: 'put', params: { code }, data: { batchId, revision, plans } }),
  createContract: (data: ContractSavePayload) =>
    request<string>({ url: url + '/contract', method: 'post', data }),
  updateContract: (data: ContractSavePayload) =>
    request<void>({ url: url + '/contract', method: 'put', data }),
  deleteContract: (batchId: string, revision: string, code: string) =>
    request<void>({ url: url + '/contract', method: 'delete', params: { batchId, revision, code } }),
  deleteBatch: (batchId: string, revision: string) =>
    request<void>({ url: `${url}/batch/${batchId}`, method: 'delete', params: { revision } }),
  export: (r: Report) =>
    request<Blob>({
      url: url + '/export',
      params: { month: r.first, batch: r.batch?.id, revision: r.revision },
      responseType: 'blob',
    }),
}
