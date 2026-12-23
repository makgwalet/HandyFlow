import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { INSURANCE_BROKERAGE_SECTIONS } from "../../navigation/moduleSections"
import PoliciesTab from "./PoliciesTab"
import ClientsTab from "./ClientsTab"
import InsurersTab from "./InsurersTab"
import CommissionTab from "./CommissionTab"
import RenewalsTab from "./RenewalsTab"
import LeadsTab from "./LeadsTab"
import EndorsementsTab from "./EndorsementsTab"
import ClaimsTab from "./ClaimsTab"
import FeesTab from "./FeesTab"
import QuotesTab from "./QuotesTab"
import Client360Tab from "./Client360Tab"
import IncomeTab from "./IncomeTab"
import StatementTab from "./StatementTab"
import RepresentativesTab from "./RepresentativesTab"
import ComplaintsTab from "./ComplaintsTab"

export function InsuranceBrokeragePage() {
  return (
    <SectionedModulePage config={INSURANCE_BROKERAGE_SECTIONS} render={id => {
      switch (id) {
        case "policies":   return <PoliciesTab />
        case "clients":    return <ClientsTab />
        case "insurers":   return <InsurersTab />
        case "leads":      return <LeadsTab />
        case "endorsements": return <EndorsementsTab />
        case "claims":     return <ClaimsTab />
        case "fees":       return <FeesTab />
        case "quotes":     return <QuotesTab />
        case "client360":  return <Client360Tab />
        case "income":     return <IncomeTab />
        case "adviserstatement": return <StatementTab />
        case "representatives": return <RepresentativesTab />
        case "complaints": return <ComplaintsTab />
        case "renewals":   return <RenewalsTab />
        case "commission": return <CommissionTab />
        default:           return null
      }
    }} />
  )
}
