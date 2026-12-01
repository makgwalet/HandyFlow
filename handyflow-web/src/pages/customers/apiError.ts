// Reading a message out of whatever an API call threw. Shared by the CRM panels.
interface ApiErrorShape { message?: string; response?: { data?: { message?: string } } }

/** The server's own message, if it sent one. */
export const responseMessage = (e: unknown): string | undefined => (e as ApiErrorShape | null)?.response?.data?.message
/** The server's message, else the error's own text. */
export const errorMessage = (e: unknown): string | undefined => responseMessage(e) ?? (e as ApiErrorShape | null)?.message

/** True when the server refused a new customer only because the name looks very like an existing one. The person may go on with "Create anyway". */
export const isSimilarNameWarning = (message: string | undefined | null): boolean =>
  !!message && message.startsWith("A customer named '") && message.includes("very similar")
