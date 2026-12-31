// Documents that no approval rule covers. HandyFlow asks nobody to approve these, and nothing else on the screen says so.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ErrorState } from "../../components/ui/ErrorState"
import { Skeleton } from "../../components/ui/Skeleton"
import { useTenantModules } from "../../hooks/useModule"
import { isModuleOn } from "../../navigation/moduleRules"

interface AutomaticApproval { module: string; entityType: string; label: string; always: boolean }

export default function AutomaticApprovalsSection() {
  const modules = useTenantModules()
  const q = useQuery({ queryKey: ["automatic-approvals"], queryFn: async () => (await apiClient.get("/api/v1/approvals/rules/automatic")).data as AutomaticApproval[] })
  if (q.isError) return <ErrorState title="The approval rules could not be loaded" error={q.error} retrying={q.isFetching} onRetry={() => void q.refetch()} />
  if (!q.data || modules.isLoading) return <Skeleton shape="form" count={2} label="Loading approval rules" />
  const mine = q.data.filter(a => isModuleOn(a.module, modules.rows)), always = mine.filter(a => a.always), some = mine.filter(a => !a.always)
  if (mine.length === 0) return <p className="help">Every kind of document has an approval rule.</p>
  const list = (rows: AutomaticApproval[]) => <ul>{rows.map(a => <li key={a.module + a.entityType}>{a.label}</li>)}</ul>
  return (
    <div>
      {always.length > 0 && <div className="hf-say warn"><p>No rule says who must approve these. They go through at once, or as soon as one person with the right presses Approve.</p>{list(always)}</div>}
      {some.length > 0 && <div className="hf-say info"><p>These have a rule for some documents only, for example above an amount. The others go through in the same way.</p>{list(some)}</div>}
    </div>
  )
}
