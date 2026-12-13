// How a queued contract email is shown. Pure.
export interface ContractEmailItem {
  id: string
  to: string
  subject: string
  status: 'PENDING' | 'SENT' | 'FAILED' | string
  attempts: number
  lastError: string | null
  createdAt: string
  sentAt: string | null
}

export function emailStatusLabel(e: Pick<ContractEmailItem, 'status' | 'attempts'>): string {
  if (e.status === 'SENT') return 'Sent'
  if (e.status === 'FAILED') return 'Could not be sent'
  return e.attempts > 0 ? `Waiting to try again (tried ${e.attempts})` : 'Waiting to be sent'
}

export function canTryAgain(e: Pick<ContractEmailItem, 'status'>): boolean {
  return e.status === 'FAILED'
}

/** Shown above the list when something needs a person. Null when everything is fine. */
export function emailProblem(items: ContractEmailItem[]): string | null {
  const failed = items.filter(canTryAgain).length
  if (failed === 0) return null
  return failed === 1 ? '1 email could not be sent.' : `${failed} emails could not be sent.`
}
