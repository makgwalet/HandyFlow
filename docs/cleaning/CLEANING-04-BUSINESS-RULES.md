# HandyFlow Cleaning: business rule catalogue (8 Dec 2026)

Status: planned. Merges doc 2 §6 with additions from this review (marked ★). Every rule is enforced in the application service or domain, never only in React. Every rule has a test named after its ID (e.g. `ROS_001_conflictingShiftRejected`).

Severity: **B** = block the action; **A** = allowed only with approval and a reason; **W** = warning shown and logged.

## Configuration (CFG)
| ID | Rule | Sev |
|---|---|---|
| CFG-001 | A service must be active before it can be quoted, contracted or scheduled | B |
| CFG-002 | A feature outside the tenant's tier cannot be switched on | B |
| CFG-003 | A site must belong to a branch the user can access | B |
| CFG-004 ★ | Every status field uses a fixed enum with a DB check constraint | B |
| CFG-005 | Changing business capabilities re-checks existing records and lists conflicts; nothing is deleted | W |
| CFG-006 | Switching a capability or service off hides it from new work; history stays readable | B |
| CFG-007 ★ | Switching approval rules off needs a second admin's confirmation | A |

## Sites (SITE)
| ID | Rule | Sev |
|---|---|---|
| SITE-001 | A site belongs to one client and one tenant | B |
| SITE-002 | A site needs a valid address and a time zone (default Africa/Johannesburg) | B |
| SITE-003 ★ | A site needs a wage area (A, B or C) derived from its municipality, overridable with a reason | A |
| SITE-004 | A closed site takes no new tasks, shifts or jobs; open items are listed for reassignment | B |
| SITE-005 ★ | A zone QR code is signed and tied to tenant and zone; a scanned code from another site is rejected | B |

## Costing (CST)
| ID | Rule | Sev |
|---|---|---|
| CST-001 | Labour cost uses the wage rule in force at the work site's area for each month of the contract | B |
| CST-002 | A wage assumption below the applicable floor blocks the costing | B |
| CST-003 | A costing using an unapproved (draft) rule version cannot be finally approved | B |
| CST-004 | Margin below target needs manager approval; below the minimum needs director approval and a reason | A |
| CST-005 | An approved costing version is immutable; changes make a new version | B |
| CST-006 | The approval snapshot stores every input, rule version, area, effective date and formula version | B |
| CST-007 | Margin and markup are labelled separately everywhere | B |
| CST-008 ★ | Headcount = posts × cover factor; a cover factor below 1.0 is blocked | B |
| CST-009 ★ | Annual bonus, provident fund and council levies are included when the applicable rule says so | B |
| CST-010 | An unpriced scope line blocks the final quote | B |
| CST-011 | Missing escalation terms on a contract longer than 12 months | W |
| CST-012 | The preparer cannot approve their own costing (unless tenant sole-approver policy, logged) | A |
| CST-013 ★ | Re-running an old costing with the same snapshot gives the same total to the cent | B |

## Tender support (TEN) (tender lifecycle rules live in Compliance & Tender)
| ID | Rule | Sev |
|---|---|---|
| TEN-001 | Only an approved costing version can be attached to a tender | B |
| TEN-002 | The priced schedule sent to the buyer shows sell rates only, never cost, overhead or profit (CT B2 lesson) | B |
| TEN-003 | An awarded tender creates a draft contract from the attached costing; nothing is re-typed | B |
| TEN-004 | A lost tender keeps its costing and the loss reason | B |

## Contracts (CON)
| ID | Rule | Sev |
|---|---|---|
| CON-001 | A contract has a client, at least one site, one service, a start date and billing terms | B |
| CON-002 | Activation needs approved scope and completed critical mobilisation items, or a director exception | A |
| CON-003 | Contract and scope changes create a version; variations need approval | A |
| CON-004 | A terminated or expired contract takes no new shifts or tasks | B |
| CON-005 | The financial baseline (approved costing) cannot be replaced, only compared | B |
| CON-006 | Renewal reminders at configurable days before end | W |
| CON-007 ★ | Ending a contract opens demobilisation: staff list (transfer under s197, redeploy or end), client assets, final report | B |
| CON-008 ★ | Each post names its site, zone, role, hours and days; posts drive rosters and costing | B |

## Workforce (WF)
| ID | Rule | Sev |
|---|---|---|
| WF-001 | Employee number unique per tenant (HR owns it) | B |
| WF-002 | Inactive, suspended or terminated workers cannot be rostered or clock in | B |
| WF-003 | Termination or suspension revokes field tokens at once and unassigns future shifts (flagged for supervisor) | B |
| WF-004 | A worker needs a site authorisation before assignment to that site | B |
| WF-005 | Restricted work (heights, chemicals, healthcare, machine) needs a valid competency on the shift date | B |
| WF-006 | Salary and bank data are never returned by Cleaning endpoints | B |
| WF-007 ★ | Uniform or PPE deductions only through HR with recorded written consent | B |

## Rostering (ROS)
| ID | Rule | Sev |
|---|---|---|
| ROS-001 | A worker cannot hold overlapping shifts (any site, any module) | B |
| ROS-002 | Posts without a person at publication are flagged | W |
| ROS-003 | Required skills must match the post | B |
| ROS-004 | Weekly ordinary-hour and overtime limits from the wage rule are checked | A |
| ROS-005 | Daily and weekly rest periods are checked | A |
| ROS-006 | Approved leave cannot be rostered without an exception | A |
| ROS-007 | Publishing notifies affected workers; changes after publishing are logged and re-notified | B |
| ROS-008 | Relief must pass ROS-001 to ROS-006 and WF-004/005 | B |
| ROS-009 ★ | A shift not covered N minutes before start raises an alert (N per site, default 30) | W |

## Attendance (ATT)
| ID | Rule | Sev |
|---|---|---|
| ATT-001 | One valid clock-in per shift assignment; repeats return the first | B |
| ATT-002 | Clock-out needs a clock-in | B |
| ATT-003 | All submissions are idempotent by client UUID | B |
| ATT-004 | Offline records keep device time and server receipt time; gaps over 24 h are flagged | W |
| ATT-005 | Corrections need a reason and keep the original | B |
| ATT-006 | Approved attendance is never overwritten; a correction after approval reopens the timesheet with approval | A |
| ATT-007 | Geofence result follows the site policy (off, record, require) | B/W |
| ATT-008 | Missing clock-outs flagged at shift end + grace | W |
| ATT-009 | Timesheets need approval before going to payroll | B |
| ATT-010 | Hours sent to payroll keep links to the source clock events | B |
| ATT-011 ★ | Identity comes from the token or the supervisor's session, never from the request body | B |
| ATT-012 ★ | Hours are classified as ordinary, overtime, Sunday, public holiday, night by the rule for the work date and site | B |
| ATT-013 ★ | The same shift cannot be sent to payroll twice | B |

## Tasks and jobs (OPS)
| ID | Rule | Sev |
|---|---|---|
| OPS-001 | Tasks belong to an active site and a plan or job | B |
| OPS-002 | Task generation is idempotent (unique plan item + due time) | B |
| OPS-003 | Completion records who, when, how (scan, tap, supervisor) | B |
| OPS-004 | Critical tasks need their configured evidence before COMPLETED; otherwise EVIDENCE_PENDING | B |
| OPS-005 | Missed tasks raise an exception or corrective action | B |
| OPS-006 | Reassignment keeps history | B |
| OPS-007 | A job cannot be invoiced before sign-off, unless the tenant allows it, logged | A |
| OPS-008 | Extra work on a job needs customer approval before it is billable | B |

## Quality and SLA (QUA, SLA)
| ID | Rule | Sev |
|---|---|---|
| QUA-001 | Inspection templates are versioned; an inspection keeps its version | B |
| QUA-002 | Any critical item failed = inspection FAILED whatever the score | B |
| QUA-003 | A failed inspection creates corrective actions with an owner and due time | B |
| QUA-004 | Closing a corrective action needs evidence; closing a critical one needs `CLEANING_INSPECTION_APPROVE` | B |
| QUA-005 | Client-made inspection templates are copies the tenant approves (decision C12) | A |
| SLA-001 | SLA windows and targets are set per contract | B |
| SLA-002 | Pausing an SLA timer needs a reason | A |
| SLA-003 | Breaches are recorded automatically | B |
| SLA-004 | Service credits need financial approval | A |

## Resources and safety (INV, SAF)
| ID | Rule | Sev |
|---|---|---|
| INV-001 | Every stock movement has source, destination, quantity, user and reason | B |
| INV-002 | Negative site stock only if the tenant allows it | B |
| INV-003 | Expired chemicals cannot be issued | B |
| INV-004 | A chemical without a current SDS cannot be issued | B |
| INV-005 | Restricted chemicals need a chemical-handling competency | B |
| INV-006 | Adjustments need reason and approval | A |
| SAF-001 | High-risk tasks need a current risk assessment for the site | B |
| SAF-002 | Incidents can be reported offline and are never lost | B |
| SAF-003 | Serious incidents notify the safety officer at once (in-app, email, SMS) | B |

## Finance (FIN)
| ID | Rule | Sev |
|---|---|---|
| FIN-001 | Billing follows the contract's billing plan; no duplicate period billing | B |
| FIN-002 | Costs are allocated to a valid contract and site | B |
| FIN-003 | VAT treatment comes from Invoicing | B |
| FIN-004 | Reports for past periods use the snapshot of that period | B |
| FIN-005 | Nothing is invoiced beyond approved scope and approved variations | B |

## Regulatory rules (REG) (shared wage-rule table)
| ID | Rule | Sev |
|---|---|---|
| REG-001 | Rules have an instrument, area, category, effective from/to, source document and version | B |
| REG-002 | A rule version is DRAFT until two different people approve it | B |
| REG-003 | Publishing a new version never changes past costings, timesheets or payslips | B |
| REG-004 | Impact report before publishing: affected workers, contracts and the monthly cost change | B |
| REG-005 | From 1 February, alert platform admins if next year's rules (1 March) are not loaded (HR 2.5 lesson) | W |
| REG-006 | Uploaded compliance evidence is PENDING until verified; uploaded ≠ compliant | B |

## AI (AI)
| ID | Rule | Sev |
|---|---|---|
| AI-001 | AI answers read only data the user may see | B |
| AI-002 | AI cannot approve, change wages, terminate staff or change money; it can draft and recommend | B |
| AI-003 | AI answers that include numbers show how they were calculated | B |
