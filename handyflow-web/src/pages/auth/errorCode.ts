/** The server's own name for what went wrong, such as MFA_START_AGAIN. */
export const codeOf = (e: unknown) => (e as { response?: { data?: { errorCode?: string } } })?.response?.data?.errorCode
