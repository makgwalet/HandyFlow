import ClientsTab from "./ClientsTab"
import FirmTab from "./FirmTab"
import EngagementsTab from "./EngagementsTab"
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
          default: return <ClientsTab />
        }
      }} />
  )
}
