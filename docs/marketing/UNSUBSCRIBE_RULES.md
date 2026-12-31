# Unsubscribe, import and coming back (31 December 2026, V1543)

## The rules
| What happens | Result |
|---|---|
| A person unsubscribes (link in the email, one-click, preference page, or the email provider reports it) | The contact is switched off, waiting email is stopped, and the address goes on the suppression list as `UNSUBSCRIBED` |
| A file is imported, or staff opt someone in, and the address is on the list | Never reversed. The import leaves it out and says why; staff get an error that says how the person can come back |
| The person fills in a public form and confirms it by email | New consent. The entry is lifted with the reason "asked by the person" |
| The same, but the address bounced, complained, or was put on the list by staff | Nothing happens, as before. The form does not say so, because that would tell a stranger something about the address |
| A complaint or bounce arrives after the unsubscribe | It takes the place of the unsubscribe, so the form no longer opens it |
| The confirmation link is older than the unsubscribe | Refused: the person must sign up again |

An administrator can still lift any entry by hand, with a written reason. That was so before and has not changed.

Every import is recorded in `mkt_contact_imports`: who, file name, rows, what was left out, and the declaration as it stood on the screen.

## Past cases: two steps
1. Run `UNSUBSCRIBED_BUT_SWITCHED_ON.sql`. It only reads. After V1543 these people are already blocked and their waiting email is stopped.
2. After the owner agrees, run `SWITCH_OFF_AFTER_APPROVAL.sql`. It ends in ROLLBACK, so the first run is a trial.

People who unsubscribed before the consent record existed (V788) are found through the campaign that they left. If that campaign was deleted, nothing is left to find them by.

## Questions for the lawyer
HandyFlow has not written any legal text. The wording of the declaration on the import screen was there before.

1. Is the wording of the import declaration right, and must it name the person who makes it?
2. Existing customers: may a business email its own customers about similar products without a new opt-in? If so, under which conditions, and must HandyFlow record them?
3. Must a business tell people who were emailed after they had unsubscribed? Must anyone else be told?
4. For those emails, what is the responsibility of the business, and what is HandyFlow's?
5. After an unsubscribe, may we send one email that confirms it? We send one today.
6. When someone who unsubscribed fills in a public form, may we send the email that asks them to confirm?
7. How long must the suppression list, the consent record and the record of imports be kept, also after a company leaves HandyFlow?
8. May an administrator lift an unsubscribe on a written or spoken request, or must the person always do it?

## Message for customers (draft, to be approved)
> **Your marketing list may be a little shorter**
>
> We found that importing a contact list could switch people back on after they had unsubscribed. We have fixed this. People who unsubscribed now stay unsubscribed, and no longer get your campaigns.
>
> You may therefore see fewer contacts under "Eligible". Nobody was deleted. After each import you now see who was left out and why.
>
> Someone who wants your emails again can sign up through one of your public forms and confirm by email.
