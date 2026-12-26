package za.co.handyflow.platform.billing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The two access rules the owner has not switched on yet (docs/commercial/11_ACCESS_ROLLOUT.md). Both default to off, which keeps today's behaviour.
 *
 * @param stages   handyflow.entitlement.stages: use the 7 + 30 day stages. Off = open while on trial, active or past due, otherwise every module answers 402
 * @param freeCore handyflow.entitlement.free-core-rule: CRM, Invoicing and Catalogue need an active priced module. Off = they are on while the account is open
 */
@Component
public record EntitlementSwitches(@Value("${handyflow.entitlement.stages:false}") boolean stages,
                                  @Value("${handyflow.entitlement.free-core-rule:false}") boolean freeCore) {
}
