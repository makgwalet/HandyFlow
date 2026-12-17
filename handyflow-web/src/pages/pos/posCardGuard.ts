// Full card numbers are never captured or stored. The server refuses them; this warns before the sale is sent.
const CARD_LIKE = /(?<!\d)(?:\d[ -]?){12,18}\d(?!\d)/

export const CARD_NUMBER_WARNING =
  "That looks like a card number. Do not type it here. Use the approval code from the card machine slip."

export function looksLikeCardNumber(text: string | null | undefined): boolean {
  return !!text && CARD_LIKE.test(text)
}

/** The warning to show under a reference box, or null when the text is fine. */
export function referenceWarning(text: string | null | undefined): string | null {
  return looksLikeCardNumber(text) ? CARD_NUMBER_WARNING : null
}
