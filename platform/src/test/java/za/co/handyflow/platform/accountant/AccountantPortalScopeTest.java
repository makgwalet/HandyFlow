package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-text checks that every portal read and write is scoped to the grant's practice and the one client (patch 1027). */
class AccountantPortalScopeTest {
    private static final String BASE = "src/main/java/za/co/handyflow/platform/accountant/";

    private static String svc() throws Exception {
        return Files.readString(Path.of(BASE + "application/internal/AccountantPortalDataService.java"))
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    private static String method(String s, String signature) {
        int i = s.indexOf(signature);
        assertTrue(i >= 0, signature);
        int j = s.indexOf("\n    }\n", i);
        return s.substring(i, j);
    }

    @Test void theSharedAccessCheckAlsoRequiresTheClientToBelongToTheGrantsPractice() throws Exception {
        String m = method(svc(), "private AccPortalAccessGrant requireAccess(");
        assertTrue(m.contains("grantRepo.findActiveGrant(portalUserId, clientId)"));
        assertTrue(m.contains("clientInTenant(grant.getTenantId(), clientId).isEmpty()"));
        assertEquals(2, m.split("HttpStatus.FORBIDDEN, \"NO_PORTAL_ACCESS\"", -1).length - 1);
        assertTrue(m.indexOf("clientInTenant") < m.indexOf("return grant;"));
        String c = method(svc(), "private java.util.Optional<AccClient> clientInTenant(");
        assertTrue(c.contains("tenantId.equals(c.getTenantId().getValue())"));
    }

    @Test void everyClientEndpointStartsWithTheSharedCheck() throws Exception {
        String s = svc();
        for (String sig : new String[]{"getMyFeeNotes(", "getMyFicaDocuments(", "uploadMyFicaDocument(", "downloadMyFeeNotePdf(",
                "downloadMyFicaDocument(", "getMyDocumentRequests(", "markMySubmission(", "getMyTaxDeadlines("}) {
            int i = s.indexOf(sig);
            assertTrue(i >= 0, sig);
            int k = s.indexOf("requireAccess(portalUserId, clientId)", i);
            int next = s.indexOf("\n    @Transactional", i + 5);
            assertTrue(k > 0 && (next < 0 || k < next), sig + " must call requireAccess");
        }
    }

    @Test void everyLookupByIdIsScopedToTheGrantsPracticeAndChecksTheClient() throws Exception {
        String s = svc();
        assertTrue(s.contains("feeNoteRepo.findByTenantIdAndId(grant.getTenantId(), feeNoteId)"));
        assertTrue(s.contains("ficaDocRepo.findByTenantIdAndId(grant.getTenantId(), docId)"));
        assertTrue(s.contains("requestRepo.findByTenantIdAndId(grant.getTenantId(), requestId)"));
        assertTrue(s.contains("!feeNote.getClientId().equals(clientId)"));
        assertTrue(s.contains("!doc.getClientId().equals(clientId)"));
        assertTrue(s.contains("!request.getClientId().equals(clientId)"));
        assertFalse(s.contains("feeNoteRepo.findById("));
        assertFalse(s.contains("ficaDocRepo.findById("));
        assertFalse(s.contains("requestRepo.findById("));
        assertEquals(1, s.split("clientRepo\\.findById\\(", -1).length - 1);
    }

    @Test void draftFeeNotesNeverReachTheClient() throws Exception {
        String s = svc();
        assertTrue(s.contains(".filter(f -> !\"DRAFT\".equals(f.getStatus()))"));
        assertTrue(s.contains("|| \"DRAFT\".equals(feeNote.getStatus())"));
    }
}
