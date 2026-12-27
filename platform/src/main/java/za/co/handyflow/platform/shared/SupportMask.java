package za.co.handyflow.platform.shared;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import za.co.handyflow.platform.shared.SupportGate.Hidden;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Takes sensitive values out of an answer before HandyFlow staff see it. It goes by the name of a field, at any depth, and it removes identity numbers from every text.
 * A number becomes null and a text becomes "Hidden", so that a page can still be drawn.
 */
public final class SupportMask {

    public static final String HIDDEN = "Hidden";

    private static final Pattern ALWAYS = Pattern.compile("password|secret|apikey|privatekey|pinhash|otpcode|signingkey|recoverycode|^pin$|^token$|(access|refresh|invite|portal|public|api|webhook|unsubscribe|signing)token");
    private static final Map<Hidden, Pattern> KINDS = Map.of(
            Hidden.IDENTITY, Pattern.compile("idnumber|idno$|identitynumber|identityno|nationalid|passport|taxnumber|incometaxno|taxref|dateofbirth|birthdate|^dob$|bankaccount|accountnumber|accountno$|iban|"
                    + "^race$|^gender$|ethnic|disabilit|religio|unionmember|biometric|fingerprint"),
            Hidden.PAYROLL, Pattern.compile("salar|wage|payslip|remuneration|netpay|nettpay|grosspay|grossearning|totalearning|hourlyrate|dailyrate|payrate|^paye|uifamount|garnish|bonus|takehome|costtocompany|deductions?$"),
            Hidden.HEALTH, Pattern.compile("diagnos|allerg|chronic|medication|prescri|bloodtype|pregnan|symptom|icd10|medicalaid|medicalscheme|membernumber|clinicalnote|labresult|parsedmarkers|markersjson|interpretation|"
                    + "vitals|bodymass|injur|illness|sicknote|hivstatus|treatment|consultationnote|triage"));

    private SupportMask() {}

    public static JsonNode mask(JsonNode node, Set<Hidden> hidden) {
        if (node instanceof ObjectNode o) {
            List<String> names = new ArrayList<>();
            o.fieldNames().forEachRemaining(names::add);
            for (String name : names) o.set(name, covers(name, hidden) ? covered(o.get(name)) : mask(o.get(name), hidden));
            return o;
        }
        if (node instanceof ArrayNode a) {
            for (int i = 0; i < a.size(); i++) a.set(i, mask(a.get(i), hidden));
            return a;
        }
        if (node.isTextual() && hidden.contains(Hidden.IDENTITY)) return TextNode.valueOf(SaIdNumber.replaceIn(node.textValue(), HIDDEN));
        return node;
    }

    static boolean covers(String field, Set<Hidden> hidden) {
        String f = field.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (ALWAYS.matcher(f).find()) return true;
        for (Hidden h : hidden) if (KINDS.get(h).matcher(f).find()) return true;
        return false;
    }

    /** A yes or no says whether something is there, such as hasAllergies; it stays hidden too. */
    private static JsonNode covered(JsonNode value) {
        if (value.isTextual()) return TextNode.valueOf(HIDDEN);
        if (value.isArray()) return JsonNodeFactory.instance.arrayNode();
        return JsonNodeFactory.instance.nullNode();
    }
}
