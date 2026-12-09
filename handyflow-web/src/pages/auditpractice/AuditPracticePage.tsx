import ClientsTab from "./ClientsTab"
import FirmTab from "./FirmTab"
import EngagementsTab from "./EngagementsTab"
import MethodologyTab from "./MethodologyTab"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { AUDIT_PRACTICE_SECTIONS } from "../../navigation/moduleSections"

export function AuditPracticePage() {
  return (
    <SectionedModulePage config={AUDIT_PRACTICE_SECTIONS}
      subtitle="Audit firm · Clients and entities · Staff and roles"
      render={(id) => {
        switch (id) {
          case "firm": return <FirmTab />
          case "engagements": return <EngagementsTab />
          case "methodology": return <MethodologyTab />
          default: return <ClientsTab />
        }
      }} />
  )
}
