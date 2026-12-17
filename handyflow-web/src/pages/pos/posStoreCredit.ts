// Refunding a gift-card sale as store credit (G5b on the server). The till only offers it where the server would accept it.

export interface CreditSource { paymentMethod: string; customerId?: string | null }

/** Offered only when gift cards are on, the sale was paid with a card (stored as VOUCHER) and it has a customer to hold the credit. */
export function storeCreditOffered(t: CreditSource | null | undefined, cardsOn: boolean): boolean {
  return !!t && cardsOn && t.paymentMethod === "VOUCHER" && !!t.customerId
}

export function storeCreditNote(canIssue: boolean, number: string): string {
  return canIssue
    ? `Refund ${number} is recorded as store credit. Issue the credit now to get the code for the customer.`
    : `Refund ${number} is recorded as store credit. A person with the right to issue cards must issue the credit before the customer has it.`
}
