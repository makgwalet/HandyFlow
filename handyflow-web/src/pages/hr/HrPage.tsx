// src/pages/hr/HrPage.tsx
//
// Sections are routes (/hr/:section) with navigation in the sidebar (see
// navigation/moduleSections.ts and components/shell/SectionedModulePage).
// HR opens on the employee register (/hr redirects to /hr/employees).
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { HR_SECTIONS } from "../../navigation/moduleSections"
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const HrDashboard = lazyPage(() => import("./HrDashboard"), "default")
const EmployeesTab = lazyPage(() => import("./EmployeesTab"), "default")
const LeaveTab = lazyPage(() => import("./LeaveTab"), "default")
const PayrollTab = lazyPage(() => import("./PayrollTab"), "default")
const EmployeeRelationsTab = lazyPage(() => import("./EmployeeRelationsTab"), "default")
const LettersTab = lazyPage(() => import("./LettersTab"), "default")
const PerformanceTab = lazyPage(() => import("./PerformanceTab"), "default")
const ReportsTab = lazyPage(() => import("./ReportsTab"), "default")
const ComplianceTab = lazyPage(() => import("./ComplianceTab"), "default")
const PayrollChecksTab = lazyPage(() => import("./PayrollChecksTab"), "default")
const TaxCertificatesTab = lazyPage(() => import("./TaxCertificatesTab"), "default")
const OnboardingTab = lazyPage(() => import("./OnboardingTab"), "default")
const AttendanceTab = lazyPage(() => import("./AttendanceTab"), "default")
const MyTraining = lazyPage(() => import("./MyTraining"), "default")
const MyTaxCertificates = lazyPage(() => import("./MyTaxCertificates"), "default")
const MyPay = lazyPage(() => import("./MyPay"), "default")
const MyLeave = lazyPage(() => import("./MyLeave"), "default")
const MyProfile = lazyPage(() => import("./MyProfile"), "default")
const TeamTraining = lazyPage(() => import("./TeamTraining"), "default")

export function HrPage() {
  return (
    <SectionedModulePage config={HR_SECTIONS}
      subtitle="Employee register · Leave management · PAYE/UIF/SDL payroll · SARS EMP201 compliance"
      render={(id, goTo) => {
        switch (id) {
          case "dashboard":    return <HrDashboard onNavigate={goTo} />
          case "employees":    return <EmployeesTab />
          case "leave":        return <LeaveTab />
          case "payroll":      return <PayrollTab />
          case "payroll-checks": return <PayrollChecksTab />
          case "tax-certificates": return <TaxCertificatesTab />
          case "onboarding":   return <OnboardingTab />
          case "attendance":   return <AttendanceTab />
          case "disciplinary": return <EmployeeRelationsTab />
          case "letters":      return <LettersTab />
          case "performance":  return <PerformanceTab />
          case "my-training":  return <MyTraining />
          case "my-profile": return <MyProfile />
          case "my-pay": return <MyPay />
          case "my-leave": return <MyLeave />
          case "my-tax-certificates": return <MyTaxCertificates />
          case "team-training": return <TeamTraining />
          case "hr-reports":   return <ReportsTab />
          case "compliance":   return <ComplianceTab />
          default:             return null
        }
      }} />
  )
}
