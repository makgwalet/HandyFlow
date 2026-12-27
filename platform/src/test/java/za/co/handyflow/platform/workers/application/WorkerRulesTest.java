package za.co.handyflow.platform.workers.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.*;

class WorkerRulesTest {

    @Test @DisplayName("A PIN has six digits and is not one that is guessed first")
    void pins() {
        for (String bad : new String[]{null, "", "12345", "1234567", "12a456", "111111", "123456", "987654", "123123", "121212", "112233", "１２３９８４"}) assertTrue(WorkerRules.weakPin(bad), String.valueOf(bad));
        for (String good : new String[]{"804716", "120938", "700401"}) assertFalse(WorkerRules.weakPin(good), good);
        SecureRandom r = new SecureRandom();
        for (int i = 0; i < 1000; i++) assertFalse(WorkerRules.weakPin(WorkerRules.newPin(r)));
    }

    @Test @DisplayName("A code can be read out and typed in any way")
    void codes() {
        String c = WorkerRules.newCode(new SecureRandom());
        assertTrue(c.matches("[2-9A-HJ-NP-Z]{8}"));
        assertEquals(c, WorkerRules.plainCode(" " + c.substring(0, 4).toLowerCase() + " - " + c.substring(4)));
        assertEquals("", WorkerRules.plainCode(null));
    }

    @Test @DisplayName("One phone number, however it was written")
    void phones() {
        for (String s : new String[]{"082 123 4567", "+27 82 123 4567", "0027821234567", "27821234567"}) assertEquals("27821234567", WorkerRules.phone(s));
        for (String s : new String[]{null, "", "D-7", "12345"}) assertNull(WorkerRules.phone(s));
    }

    @Test @DisplayName("Payments, approvals, rights and postings are never done offline")
    void neverOffline() {
        for (String s : new String[]{"INVOICE_PAYMENT", "PAY_BILL", "REFUND", "TIMESHEET_APPROVE", "APPROVAL_GIVE", "LEDGER_POST", "ROLE_GIVE", "PERMISSION_CHANGE", "SHIFT_SETTLE"}) assertTrue(WorkerRules.neverOffline(s), s);
        for (String s : new String[]{"LOAD_COMPLETE", "LOAD_PHOTO", "POSTPONE", "PAYLOAD_WEIGHT", "SHIFT_OPEN"}) assertFalse(WorkerRules.neverOffline(s), s);
    }

    @Test @DisplayName("Only the holder of the key can sign")
    void signatures() throws Exception {
        var pair = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        byte[] x = pair.getPublic().getEncoded();
        var b64 = java.util.Base64.getUrlEncoder().withoutPadding();
        String key = b64.encodeToString(java.util.Arrays.copyOfRange(x, x.length - 32, x.length)), text = WorkerRules.signed("RENEW", "d", 5, "t");
        var s = java.security.Signature.getInstance("Ed25519"); s.initSign(pair.getPrivate()); s.update(text.getBytes());
        String sig = b64.encodeToString(s.sign());
        assertTrue(WorkerRules.signedBy(key, text, sig));
        assertFalse(WorkerRules.signedBy(key, text + " ", sig));
        for (String bad : new String[]{null, "", "!!", "AAAA"}) { assertFalse(WorkerRules.signedBy(key, text, bad)); assertFalse(WorkerRules.signedBy(bad == null ? "" : bad, text, sig)); }
    }
}
