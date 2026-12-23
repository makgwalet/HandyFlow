# Insurance Brokerage: API reference

*Generated from the controllers in `platform/.../insurancebrokerage/api`. Rights are shown without the `INSURANCEBROKERAGE_` prefix: `READ / MANAGE / ADMIN` means any one of them, `MANAGE / ADMIN` means manage or admin, `ADMIN only` means the admin permission, `ADMIN / VIEW_ALL` means admin or the see-all permission. Beyond the right, the adviser and branch limits (`IB_04`) decide which records a person may open; a record out of reach answers "not found".*

**160 endpoints in 28 controllers.** All are under `/api/v1/insurance-brokerage` except the two public client-link calls under `/api/public/brokerage-client`.

## InsBrokAdviceController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/clients/{clientId}/advice-records` | READ / MANAGE / ADMIN | `list` |
| POST | `/advice-records` | MANAGE / ADMIN | `create` |

## InsBrokAdviserStatementController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/adviser-statement` | READ / MANAGE / ADMIN / VIEW_ALL | `statement` |

## InsBrokAgreementController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/commission-agreements` | READ / MANAGE / ADMIN | `list` |
| POST | `/commission-agreements` | ADMIN only | `create` |
| POST | `/commission-agreements/{id}/end` | ADMIN only | `end` |
| GET | `/expected-commissions` | READ / MANAGE / ADMIN | `expected` |
| GET | `/expected-commissions/{id}/clawbacks` | READ / MANAGE / ADMIN | `clawbacks` |
| GET | `/expected-commissions/{id}/clawback-proposal` | MANAGE / ADMIN | `clawbackProposal` |
| POST | `/expected-commissions/{id}/clawbacks` | MANAGE / ADMIN | `addClawback` |
| DELETE | `/clawbacks/{clawbackId}` | MANAGE / ADMIN | `withdraw` |
| GET | `/commission-invoices-to-review` | READ / MANAGE / ADMIN | `toReview` |

## InsBrokBranchController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/branch-settings` | ADMIN only | `settings` |
| PUT | `/branch-settings` | ADMIN only | `setSwitch` |
| GET | `/client-branches` | ADMIN only | `clientBranches` |
| GET | `/user-branches` | ADMIN only | `userBranches` |
| PUT | `/clients/{id}/branch` | ADMIN only | `setClientBranch` |
| PUT | `/user-branches/{userId}` | ADMIN only | `setUserBranch` |

## InsBrokClaimController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/claims` | READ / MANAGE / ADMIN | `list` |
| GET | `/claim-policies` | MANAGE / ADMIN | `policies` |
| POST | `/claims` | MANAGE / ADMIN | `create` |
| PUT | `/claims/{id}` | MANAGE / ADMIN | `update` |
| POST | `/claims/{id}/move` | MANAGE / ADMIN | `move` |

## InsBrokClientController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/clients` | READ / MANAGE / ADMIN | `list` |
| GET | `/clients/all` | READ / MANAGE / ADMIN | `listAll` |
| GET | `/clients/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/clients` | MANAGE / ADMIN | `create` |
| PUT | `/clients/{id}` | MANAGE / ADMIN | `update` |
| PUT | `/clients/{id}/adviser` | ADMIN only | `assignAdviser` |
| POST | `/clients/{id}/deactivate` | MANAGE / ADMIN | `deactivate` |
| POST | `/clients/{id}/reactivate` | MANAGE / ADMIN | `reactivate` |

## InsBrokClientLinkController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/clients/{clientId}/portal-links` | MANAGE / ADMIN | `list` |
| POST | `/clients/{clientId}/portal-links` | MANAGE / ADMIN | `create` |
| POST | `/portal-links/{id}/revoke` | MANAGE / ADMIN | `revoke` |

## InsBrokClientOverviewController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/clients/{clientId}/overview` | READ / MANAGE / ADMIN | `overview` |

## InsBrokClientPortalController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/public/brokerage-client/{token}` | **none (public; the link's secret is the credential)** | `overview` |
| GET | `/api/public/brokerage-client/{token}/documents/{docId}` | **none (public; the link's secret is the credential)** | `document` |

## InsBrokClientProfileController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/client-labels` | READ / MANAGE / ADMIN | `labels` |
| POST | `/client-labels` | ADMIN only | `addLabel` |
| POST | `/client-labels/{id}/retire` | ADMIN only | `retireLabel` |
| GET | `/clients/{clientId}/profile` | READ / MANAGE / ADMIN | `profile` |
| PUT | `/clients/{clientId}/stage` | MANAGE / ADMIN | `setStage` |
| POST | `/clients/{clientId}/segments` | MANAGE / ADMIN | `addSegment` |
| DELETE | `/clients/{clientId}/segments/{labelId}` | MANAGE / ADMIN | `removeSegment` |
| GET | `/clients/{clientId}/communications` | READ / MANAGE / ADMIN | `comms` |
| POST | `/clients/{clientId}/communications` | MANAGE / ADMIN | `addComm` |
| POST | `/communications/{id}/follow-up-done` | MANAGE / ADMIN | `followUpDone` |

## InsBrokCommissionInvoiceController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/commission-invoices` | READ / MANAGE / ADMIN | `listAll` |
| GET | `/clients/{clientId}/commission-invoices` | READ / MANAGE / ADMIN | `listForClient` |
| GET | `/commission-invoices/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/commission-invoices/{id}/payments` | MANAGE / ADMIN | `recordPayment` |
| GET | `/commission-invoice-bank-accounts` | MANAGE / ADMIN | `bankAccounts` |
| GET | `/commission-invoices/{id}/payments` | READ / MANAGE / ADMIN | `payments` |
| POST | `/commission-invoices/{id}/credit-notes` | MANAGE / ADMIN | `credit` |
| GET | `/commission-invoices/{id}/credit-notes` | READ / MANAGE / ADMIN | `creditNotes` |

## InsBrokComplaintController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/complaints` | READ / MANAGE / ADMIN | `list` |
| POST | `/complaints` | MANAGE / ADMIN | `create` |
| PUT | `/complaints/{id}` | MANAGE / ADMIN | `update` |
| PUT | `/complaints/{id}/handler` | MANAGE / ADMIN | `handler` |
| POST | `/complaints/{id}/move` | MANAGE / ADMIN | `move` |

## InsBrokEndorsementController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/endorsements` | READ / MANAGE / ADMIN | `list` |
| GET | `/endorsement-policies` | MANAGE / ADMIN | `policies` |
| POST | `/endorsements` | MANAGE / ADMIN | `create` |
| PUT | `/endorsements/{id}` | MANAGE / ADMIN | `update` |
| POST | `/endorsements/{id}/move` | MANAGE / ADMIN | `move` |

## InsBrokFeeController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/client-fees` | READ / MANAGE / ADMIN | `list` |
| GET | `/clients/{clientId}/fee-policies` | MANAGE / ADMIN | `policies` |
| POST | `/client-fees` | MANAGE / ADMIN | `create` |
| PUT | `/client-fees/{id}` | MANAGE / ADMIN | `update` |
| POST | `/client-fees/{id}/move` | MANAGE / ADMIN | `move` |

## InsBrokGovernanceController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/representatives` | READ / MANAGE / ADMIN | `list` |
| POST | `/representatives` | MANAGE / ADMIN | `create` |
| PUT | `/representatives/{id}` | MANAGE / ADMIN | `update` |
| POST | `/representatives/{id}/move` | MANAGE / ADMIN | `move` |
| GET | `/representatives/{id}/training` | READ / MANAGE / ADMIN | `training` |
| POST | `/representatives/{id}/training` | MANAGE / ADMIN | `addTraining` |
| POST | `/training/{id}/void` | MANAGE / ADMIN | `voidTraining` |
| GET | `/governance-settings` | READ / MANAGE / ADMIN | `settings` |
| PUT | `/governance-settings` | ADMIN only | `saveSettings` |

## InsBrokHistoryController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/history` | MANAGE / ADMIN | `list` |

## InsBrokIncomeController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/income-report` | ADMIN / VIEW_ALL | `report` |

## InsBrokInsurerController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/insurers` | READ / MANAGE / ADMIN | `list` |
| GET | `/insurers/all` | READ / MANAGE / ADMIN | `listAll` |
| GET | `/insurers/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/insurers` | MANAGE / ADMIN | `create` |
| PUT | `/insurers/{id}` | MANAGE / ADMIN | `update` |
| POST | `/insurers/{id}/deactivate` | MANAGE / ADMIN | `deactivate` |
| POST | `/insurers/{id}/reactivate` | MANAGE / ADMIN | `reactivate` |

## InsBrokLeadController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/leads` | READ / MANAGE / ADMIN | `list` |
| POST | `/leads` | MANAGE / ADMIN | `create` |
| PUT | `/leads/{id}` | MANAGE / ADMIN | `update` |
| PUT | `/leads/{id}/stage` | MANAGE / ADMIN | `stage` |
| POST | `/leads/{id}/lost` | MANAGE / ADMIN | `lost` |
| POST | `/leads/{id}/won` | MANAGE / ADMIN | `won` |

## InsBrokOnboardingController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/onboarding-templates` | READ / MANAGE / ADMIN | `templates` |
| POST | `/onboarding-templates` | ADMIN only | `addTemplate` |
| POST | `/onboarding-templates/{id}/retire` | ADMIN only | `retireTemplate` |
| GET | `/clients/{clientId}/onboarding` | READ / MANAGE / ADMIN | `forClient` |
| POST | `/clients/{clientId}/onboarding/start` | MANAGE / ADMIN | `start` |
| POST | `/clients/{clientId}/onboarding/items` | MANAGE / ADMIN | `addItem` |
| POST | `/onboarding-items/{itemId}/status` | MANAGE / ADMIN | `status` |
| POST | `/clients/{clientId}/onboarding/decision` | ADMIN only | `decide` |

## InsBrokPolicyController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/policies` | READ / MANAGE / ADMIN | `search` |
| GET | `/policies/clients/{clientId}` | READ / MANAGE / ADMIN | `listForClient` |
| GET | `/policies/{id}` | READ / MANAGE / ADMIN | `get` |
| GET | `/policies/{id}/renewal-chain` | READ / MANAGE / ADMIN | `renewalChain` |
| POST | `/policies` | MANAGE / ADMIN | `create` |
| PUT | `/policies/{id}` | MANAGE / ADMIN | `update` |
| POST | `/policies/{id}/bind` | MANAGE / ADMIN | `bind` |
| POST | `/policies/{id}/activate` | MANAGE / ADMIN | `activate` |
| POST | `/policies/{id}/lapse` | MANAGE / ADMIN | `markLapsed` |
| POST | `/policies/{id}/reinstate` | MANAGE / ADMIN | `reinstate` |
| POST | `/policies/{id}/cancel` | MANAGE / ADMIN | `cancel` |
| POST | `/policies/{id}/renew` | MANAGE / ADMIN | `renew` |

## InsBrokPolicyDocumentController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/policies/{policyId}/documents` | READ / MANAGE / ADMIN | `list` |
| POST | `/policies/{policyId}/documents` | MANAGE / ADMIN | `upload` |
| GET | `/policies/{policyId}/documents/{docId}` | READ / MANAGE / ADMIN | `download` |
| PUT | `/policies/{policyId}/documents/{docId}/shared` | MANAGE / ADMIN | `share` |
| DELETE | `/policies/{policyId}/documents/{docId}` | MANAGE / ADMIN | `delete` |

## InsBrokPolicySplitController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/policies/{id}/splits` | READ / MANAGE / ADMIN | `get` |
| GET | `/policies/{id}/splits/versions` | READ / MANAGE / ADMIN | `versions` |
| DELETE | `/policies/{id}/splits` | ADMIN only | `remove` |
| PUT | `/policies/{id}/splits` | ADMIN only | `set` |

## InsBrokQuoteController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/products` | READ / MANAGE / ADMIN | `listProducts` |
| POST | `/products` | MANAGE / ADMIN | `createProduct` |
| PUT | `/products/{id}` | MANAGE / ADMIN | `updateProduct` |
| POST | `/products/{id}/on` | MANAGE / ADMIN | `productOn` |
| POST | `/products/{id}/off` | MANAGE / ADMIN | `productOff` |
| GET | `/quote-requests` | READ / MANAGE / ADMIN | `list` |
| POST | `/quote-requests` | MANAGE / ADMIN | `create` |
| POST | `/quote-requests/{id}/move` | MANAGE / ADMIN | `move` |
| GET | `/quote-requests/{id}/quotes` | READ / MANAGE / ADMIN | `listQuotes` |
| POST | `/quote-requests/{id}/quotes` | MANAGE / ADMIN | `addQuote` |
| PUT | `/quotes/{id}` | MANAGE / ADMIN | `updateQuote` |
| GET | `/quote-requests/{id}/comparisons` | READ / MANAGE / ADMIN | `comparisons` |
| POST | `/quote-requests/{id}/comparisons` | MANAGE / ADMIN | `saveComparison` |

## InsBrokRelationshipController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/clients/{clientId}/people` | READ / MANAGE / ADMIN | `people` |
| POST | `/clients/{clientId}/people` | MANAGE / ADMIN | `addPerson` |
| PUT | `/people/{id}` | MANAGE / ADMIN | `updatePerson` |
| POST | `/people/{id}/end` | MANAGE / ADMIN | `endPerson` |
| GET | `/clients/{clientId}/groups` | READ / MANAGE / ADMIN | `groups` |
| POST | `/client-groups` | MANAGE / ADMIN | `createGroup` |
| POST | `/client-groups/{groupId}/members` | MANAGE / ADMIN | `addMember` |
| DELETE | `/client-groups/{groupId}/members/{clientId}` | MANAGE / ADMIN | `removeMember` |

## InsBrokRenewalController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/renewals` | READ / MANAGE / ADMIN | `list` |
| POST | `/renewals/{policyId}/outcome` | MANAGE / ADMIN | `outcome` |
| GET | `/renewal-settings` | READ / MANAGE / ADMIN | `settings` |
| PUT | `/renewal-settings` | ADMIN only | `saveSettings` |

## InsBrokSettingsController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/settings` | READ / MANAGE / ADMIN | `get` |
| PUT | `/settings` | ADMIN only | `update` |

## InsBrokStatementController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/statements` | READ / MANAGE / ADMIN | `list` |
| POST | `/statements` | MANAGE / ADMIN | `create` |
| GET | `/statements/{id}` | READ / MANAGE / ADMIN | `detail` |
| GET | `/statements/open-expected` | READ / MANAGE / ADMIN | `openExpected` |
| POST | `/statements/{id}/lines` | MANAGE / ADMIN | `addLine` |
| POST | `/statements/{id}/lines/bulk` | MANAGE / ADMIN | `addLines` |
| DELETE | `/statements/{id}/lines/{lineId}` | MANAGE / ADMIN | `deleteLine` |
| POST | `/statements/{id}/lines/{lineId}/match` | MANAGE / ADMIN | `match` |
| POST | `/statements/{id}/lines/{lineId}/unmatch` | MANAGE / ADMIN | `unmatch` |
| POST | `/statements/{id}/close` | MANAGE / ADMIN | `close` |
