// src/pages/hr/sdlBase.logic.ts
//
// The company's choice of what SDL is worked on. The server does the sums; this is the settings body and the words.
export const sdlBaseBody = (allowSelfApproval: boolean, wide: boolean) => ({ allowSelfApproval, sdlWideBase: wide })

export const SDL_BASE_HINT =
  "Off: SDL is worked on pay and bonuses. On: it also counts the taxable part of travel allowance and what the employer pays towards medical aid, retirement and other benefits, " +
  "so SDL goes up for people who get those. UIF and PAYE do not change. It applies to pay runs calculated after you switch it, not to runs already calculated. " +
  "Ask your payroll adviser which base your business should use before you turn it on."
