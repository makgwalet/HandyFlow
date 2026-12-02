// Pure helpers for the public Desk portal pages (no React, so they are easy to test).

export const STATUS_LABELS: Record<string, string> = {
  OPEN: 'Received',
  IN_PROGRESS: 'In progress',
  WAITING_ON_CUSTOMER: 'Waiting for your reply',
  WAITING_ON_THIRD_PARTY: 'Waiting on a third party',
  RESOLVED: 'Resolved',
  CLOSED: 'Closed',
}

export function statusLabel(status: string | null | undefined): string {
  if (!status) return 'Unknown'
  return STATUS_LABELS[status] ?? status
}

/** A reply is always welcome: on a closed ticket it starts a linked follow-up request instead. */
export function canReply(_status: string | null | undefined): boolean {
  return true
}

/** Files are added to live tickets only; a closed one takes none. */
export function canAttach(status: string | null | undefined): boolean {
  return status !== 'CLOSED'
}

export interface ReplyResult { reopened: boolean; followUpCreated: boolean; followUpToken: string | null; followUpNumber: string | null }

/** What to tell the customer after their reply, or null when nothing special happened. */
export function replyNotice(r: Partial<ReplyResult> | null | undefined): string | null {
  if (!r) return null
  if (r.followUpCreated) return `Thank you. Because your earlier request was closed, we opened a new follow-up request${r.followUpNumber ? ` (${r.followUpNumber})` : ''} for this reply.`
  if (r.reopened) return 'Thank you. Your request has been reopened and the team has been told.'
  return null
}

export const LIMITS = { name: 200, email: 254, phone: 50, subject: 200, description: 10000, reply: 10000 }

export interface NewTicketForm { name: string; email: string; phone: string; subject: string; description: string }

/** Returns an error message for the form, or null when it can be sent. Mirrors the server rules. */
export function validateNewTicket(f: NewTicketForm): string | null {
  if (!f.name.trim()) return 'Please enter your name.'
  if (f.name.trim().length > LIMITS.name) return `Name is too long (maximum ${LIMITS.name} characters).`
  const email = f.email.trim()
  if (email) {
    if (email.length > LIMITS.email) return 'Email address is too long.'
    if (!/^[^@\s<>"]+@[^@\s<>"]+\.[^@\s<>"]+$/.test(email)) return 'Please enter a valid email address.'
  }
  if (f.phone.trim().length > LIMITS.phone) return `Phone number is too long (maximum ${LIMITS.phone} characters).`
  if (!f.subject.trim()) return 'Please enter a subject.'
  if (f.subject.trim().length > LIMITS.subject) return `Subject is too long (maximum ${LIMITS.subject} characters).`
  if (!f.description.trim()) return 'Please describe the problem.'
  if (f.description.trim().length > LIMITS.description) return `Description is too long (maximum ${LIMITS.description} characters).`
  if (!email && !f.phone.trim()) return 'Please give an email address or phone number so we can reach you.'
  return null
}

export function validateReply(body: string): string | null {
  if (!body.trim()) return 'Please write a reply.'
  if (body.trim().length > LIMITS.reply) return `Reply is too long (maximum ${LIMITS.reply} characters).`
  return null
}

/** The address a customer can bookmark for a ticket. */
export function trackingPath(token: string): string {
  return `/support/${encodeURIComponent(token)}`
}

export const RATING_WORDS: Record<number, string> = { 1: 'Very unhappy', 2: 'Unhappy', 3: 'Okay', 4: 'Happy', 5: 'Very happy' }

/** The rating chosen in an emailed link such as ?rating=4, or null when absent or not 1 to 5. */
export function ratingFromQuery(search: string | null | undefined): number | null {
  const v = new URLSearchParams(search ?? '').get('rating')
  if (v === null || !/^[1-5]$/.test(v)) return null
  return Number(v)
}

/** Text shown for a rating a customer already gave. */
export function ratingSummary(rating: number | null | undefined): string {
  return rating && RATING_WORDS[rating] ? `You rated this request ${rating} out of 5 (${RATING_WORDS[rating].toLowerCase()}).` : ''
}
