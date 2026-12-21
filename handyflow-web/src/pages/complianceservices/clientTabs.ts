// The client page has many tabs. They are grouped so the daily ones are close at hand. Tab ids are unchanged, so a link such as
// ?tab=requirements still opens the right tab, and the group is worked out from it.

export type ClientTab =
  | "overview" | "profile" | "parties" | "obligations" | "assessments" | "cases" | "quotes" | "agreements" | "portal" | "regulatory"
  | "quality" | "requests" | "time" | "providers" | "sms" | "registrations" | "documents" | "deadlines" | "tenders" | "requirements"

export interface TabGroup { id: string; label: string; tabs: ClientTab[] }

export const TAB_GROUPS: TabGroup[] = [
  { id: "overview", label: "Overview", tabs: ["overview"] },
  { id: "compliance", label: "Compliance", tabs: ["deadlines", "obligations", "registrations", "documents", "requirements", "assessments", "regulatory", "tenders"] },
  { id: "work", label: "Work", tabs: ["requests", "cases", "time", "quality", "providers"] },
  { id: "billing", label: "Billing", tabs: ["quotes", "agreements"] },
  { id: "client", label: "Client", tabs: ["profile", "parties", "portal", "sms"] },
]

export const ALL_TABS: ClientTab[] = TAB_GROUPS.flatMap(g => g.tabs)

export const isClientTab = (v: string | null | undefined): v is ClientTab => !!v && (ALL_TABS as string[]).includes(v)

export function groupOf(tab: ClientTab): TabGroup {
  return TAB_GROUPS.find(g => g.tabs.includes(tab)) ?? TAB_GROUPS[0]
}

/** A link's ?tab= value if it names a tab, otherwise the overview. */
export function startTab(wanted: string | null | undefined): ClientTab {
  return isClientTab(wanted) ? wanted : "overview"
}
