@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {
                "shared",
                "identity",
                "billing",
                "approvals",
                "notifications",
                // Supply Chain -> AP hand-off (ApFacade.createBillFromSupplyChainInvoice)
                "ap",
                // PO commitments on a project (ProjectCosting)
                "projects",
                // ControlExceptionFacade
                "controls",
                // NEW (chunk 5): supplier compliance documents are stored through EvidenceFacade
                "evidence",
                // SC3: stock count approvals are written to the audit trail
                "audittrail", "audittrail::*"
        }
)
package za.co.handyflow.platform.supplychain;
