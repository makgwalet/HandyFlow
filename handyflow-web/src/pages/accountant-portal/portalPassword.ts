/** Checks for the portal "set a new password" form. Returns a message, or null when fine. */
export function newPasswordProblem(password: string, confirm: string): string | null {
  if (password.length < 8) return "Password must be at least 8 characters"
  if (password !== confirm) return "Passwords don't match"
  return null
}
