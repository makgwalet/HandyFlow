// src/pages/legal/legalText.ts — the wording of /terms and /privacy, and nothing else.
//
// To publish: paste the approved text into `body` and set `updated`. A blank line starts a new paragraph; a line starting with "# " is a
// heading. While `body` is empty the page says the text is not published yet. Do not write placeholder terms here: people may rely on them.

export interface LegalText { title: string; updated: string; body: string }

export const TERMS: LegalText = { title: 'Terms of Service', updated: '', body: `` }

export const PRIVACY: LegalText = { title: 'Privacy Policy', updated: '', body: `` }
