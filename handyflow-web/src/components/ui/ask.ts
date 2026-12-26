// src/components/ui/ask.ts — asks before something is done, in place of the browser's confirm box:
//   if (await ask({ title: 'Remove Fleet?', text: '…', yes: 'Remove Fleet', danger: true })) …
// Name what happens on the button ("Remove Fleet"), not "OK". AskHost, in App, shows the question.
import { create } from 'zustand'
import type { ReactNode } from 'react'

export interface Question {
  title: string
  text?: ReactNode
  /** The button that does it, with its object: "Deactivate Thandi". */
  yes: string
  no?: string
  danger?: boolean
}

interface AskState { question: Question | null; answer: ((yes: boolean) => void) | null }
export const useAskStore = create<AskState>(() => ({ question: null, answer: null }))

export function ask(question: Question): Promise<boolean> {
  useAskStore.getState().answer?.(false)   // a second question takes the place of one nobody answered
  return new Promise(resolve => useAskStore.setState({
    question, answer: yes => { useAskStore.setState({ question: null, answer: null }); resolve(yes) },
  }))
}
