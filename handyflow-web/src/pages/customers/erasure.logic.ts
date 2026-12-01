/** The server's rule: the person must type the customer's current name; case and surrounding spaces do not matter. */
export function confirmsErasure(currentName: string | null | undefined, typed: string): boolean {
  return !!currentName && !!typed.trim() && currentName.trim().toLowerCase() === typed.trim().toLowerCase()
}
