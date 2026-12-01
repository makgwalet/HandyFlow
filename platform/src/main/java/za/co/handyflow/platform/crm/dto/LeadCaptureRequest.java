package za.co.handyflow.platform.crm.dto;

/**
 * What a website form or another system sends. name is required (the contact, or the company when company is empty).
 * source is optional (a lead source such as WEBSITE or REFERRAL; anything else uses the key's default).
 * fields are values for the account's custom fields, by field key; an account that marks a custom field required needs it here.
 * website is a trap for form-filling robots: people leave it empty, so a lead that has it filled in is quietly ignored.
 */
/**
 * A lead sent by a web form or the API. utmSource/utmMedium/utmCampaign/pageUrl say where it came from (kept on the lead's notes);
 * consent is the marketing tick-box: true only when the person ticked it themselves (it is recorded as consent given on a web form).
 */
public record LeadCaptureRequest(String name, String company, String email, String phone, String message, String source, java.util.Map<String, String> fields, String website,
                                 String utmSource, String utmMedium, String utmCampaign, String pageUrl, Boolean consent) {
    /** The original eight fields; no attribution, no consent. */
    public LeadCaptureRequest(String name, String company, String email, String phone, String message, String source, java.util.Map<String, String> fields, String website) {
        this(name, company, email, phone, message, source, fields, website, null, null, null, null, null);
    }
}
