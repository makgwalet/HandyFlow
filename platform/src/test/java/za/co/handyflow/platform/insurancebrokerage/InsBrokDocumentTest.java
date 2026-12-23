package za.co.handyflow.platform.insurancebrokerage;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokDocumentRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class InsBrokDocumentTest {

    private static String src(String rel) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/" + rel)); }

    @Test void onlyTheListedTypesAreAccepted() {
        assertThat(InsBrokDocumentRules.problem("SCHEDULE", "a.pdf", 10)).isNull();
        assertThat(InsBrokDocumentRules.problem("OTHER", "a.pdf", 10)).isNull();
        assertThat(InsBrokDocumentRules.problem("SECRET", "a.pdf", 10) != null).isTrue();
        assertThat(InsBrokDocumentRules.problem(null, "a.pdf", 10) != null).isTrue();
        assertThat(InsBrokDocumentRules.DOC_TYPES.size()).isEqualTo(6);
    }

    @Test void theSizeLimitIsFifteenMegabytes() {
        assertThat(InsBrokDocumentRules.problem("OTHER", "a.pdf", 15L * 1024 * 1024)).isNull();
        assertThat(InsBrokDocumentRules.problem("OTHER", "a.pdf", 15L * 1024 * 1024 + 1) != null).isTrue();
        assertThat(InsBrokDocumentRules.problem("OTHER", "a.pdf", 0) != null).isTrue();
    }

    @Test void aFileNameHoldsNoIdentityNumber() {
        assertThat(InsBrokDocumentRules.problem("OTHER", "8001015009087.pdf", 10) != null).isTrue();
        assertThat(InsBrokDocumentRules.problem("OTHER", "id 8001015009087 copy.pdf", 10) != null).isTrue();
        assertThat(InsBrokDocumentRules.problem("OTHER", "schedule-2026.pdf", 10)).isNull();
    }

    @Test void theNameLosesPathsAndControlCharacters() {
        assertThat(InsBrokDocumentRules.safeName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(InsBrokDocumentRules.safeName("C:\\x\\y.pdf")).isEqualTo("y.pdf");
        assertThat(InsBrokDocumentRules.safeName("a<b>.pdf")).isEqualTo("a_b_.pdf");
        assertThat(InsBrokDocumentRules.safeName("..")).isEqualTo("document");
        assertThat(InsBrokDocumentRules.safeName(null)).isEqualTo("document");
        assertThat(InsBrokDocumentRules.safeName("x".repeat(300)).length()).isEqualTo(200);
    }

    @Test void everyStaffActionChecksTheClientIsOneThePersonMaySee() throws Exception {
        String s = src("application/internal/InsBrokPolicyDocumentService.java");
        for (String m : new String[]{"public List<Doc> list(", "public Doc upload(", "public Download download(", "public Doc setShared(", "public void delete("}) {
            int i = s.indexOf(m); assertThat(i > 0).isTrue();
            String body = s.substring(i, Math.min(s.length(), i + 400));
            assertThat(body.contains("clientOf(t, policyId)")).isTrue();
        }
        assertThat(s.contains("access.requireClient(t, c.get(0))")).isTrue();
    }

    @Test void aFileIsPrivateUntilSharedAndTheFileSignatureIsChecked() throws Exception {
        String s = src("application/internal/InsBrokPolicyDocumentService.java");
        String ins = s.substring(s.indexOf("INSERT INTO insbrok_policy_documents"), s.indexOf("history.record(t, \"CLIENT\", clientId, \"DOCUMENT_ADDED\""));
        assertThat(ins.contains("shared_with_client")).isFalse();
        assertThat(s.contains("FileSignatureRules.problem(name")).isTrue();
        assertThat(s.contains("InsBrokDocumentRules.problem(docType, name, file.getSize())")).isTrue();
    }

    @Test void theClientCanOnlyGetASharedFileOfTheirOwnPolicy() throws Exception {
        String s = src("application/internal/InsBrokPolicyDocumentService.java");
        String d = s.substring(s.indexOf("public Download downloadShared"), s.indexOf("private Download read"));
        assertThat(d.contains("d.tenant_id = ? AND p.client_id = ? AND d.id = ? AND d.shared_with_client = true AND p.status <> 'QUOTE'")).isTrue();
        String p = src("application/internal/InsBrokClientPortalService.java");
        assertThat(p.contains("d.shared_with_client = true AND p.status <> 'QUOTE'")).isTrue();
        assertThat(p.contains("WHERE d.tenant_id = ? AND p.client_id = ?")).isTrue();
        assertThat(p.contains("storage_key")).isFalse();
        assertThat(p.contains("uploaded_name")).isFalse();
    }

    @Test void historyNamesTheTypeNeverTheFile() throws Exception {
        String s = src("application/internal/InsBrokPolicyDocumentService.java");
        int n = 0, i = 0;
        while ((i = s.indexOf("history.record(", i)) >= 0) {
            int end = s.indexOf(");", i);
            String call = s.substring(i, end);
            assertThat(java.util.regex.Pattern.compile("(?i)\\bname\\b|fileName|\\.name\\(\\)|key|storage").matcher(call).find()).isFalse();
            assertThat(call.contains("docType") || call.contains(".type()")).isTrue();
            i = end; n++;
        }
        assertThat(n).isEqualTo(3);
    }

    @Test void downloadsAreAttachmentsNeverSniffedNeverCached() throws Exception {
        String c = src("api/InsBrokPolicyDocumentController.java");
        assertThat(c.contains("ContentDisposition.attachment()")).isTrue();
        assertThat(c.contains("\"X-Content-Type-Options\", \"nosniff\"")).isTrue();
        assertThat(c.contains("\"Cache-Control\", \"no-store\").body(d.bytes())")).isTrue();
        assertThat(src("api/InsBrokClientPortalController.java").contains("InsBrokPolicyDocumentController.file(portal.download(portal.resolve(token, req.getRemoteAddr()), docId))")).isTrue();
    }

    @Test void changesNeedManageOrAdminAndReadingNeedsReadManageOrAdmin() throws Exception {
        String c = src("api/InsBrokPolicyDocumentController.java");
        assertThat(c.split("hasAnyAuthority\\('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN'\\)", -1).length - 1).isEqualTo(3);
        assertThat(c.split("hasAnyAuthority\\('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN'\\)", -1).length - 1).isEqualTo(2);
    }

    @Test void theRateLimitCoversTheDownloadPath() throws Exception {
        String f = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/config/RateLimitFilter.java"));
        assertThat(f.contains("brokerage-client/[^/]+(/documents/[^/]+)?$")).isTrue();
    }
}
