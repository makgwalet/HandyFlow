package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyErasureRulesTest {

    @Test
    void openWorkBlocksErasureAndSaysWhat() {
        assertThat(RecAgencyErasureRules.blocker(0, 0)).isNull();
        assertThat(RecAgencyErasureRules.blocker(2, 0)).contains("2 open applications");
        assertThat(RecAgencyErasureRules.blocker(1, 0)).contains("1 open application.");
        assertThat(RecAgencyErasureRules.blocker(0, 1)).contains("1 placement in progress");
        assertThatThrownBy(() -> RecAgencyErasureRules.checkCanComplete("PENDING", 1, 0)).isInstanceOf(HandyFlowException.class);
        RecAgencyErasureRules.checkCanComplete("PENDING", 0, 0);
    }

    @Test
    void aDecidedRequestCannotBeDecidedAgain() {
        assertThatThrownBy(() -> RecAgencyErasureRules.checkCanComplete("COMPLETED", 0, 0)).hasMessageContaining("completed");
        assertThatThrownBy(() -> RecAgencyErasureRules.checkCanRefuse("REFUSED", "x")).hasMessageContaining("refused");
    }

    @Test
    void refusingNeedsAReason() {
        assertThatThrownBy(() -> RecAgencyErasureRules.checkCanRefuse("PENDING", " ")).isInstanceOf(HandyFlowException.class);
        RecAgencyErasureRules.checkCanRefuse("PENDING", "Needed for a tax record");
    }

    @Test
    void aCandidateCanAskOnceAtATime() {
        RecAgencyErasureRules.checkCanRequest("ACTIVE", false);
        assertThatThrownBy(() -> RecAgencyErasureRules.checkCanRequest("ACTIVE", true)).hasMessageContaining("already asked");
        assertThatThrownBy(() -> RecAgencyErasureRules.checkCanRequest("ERASED", false)).hasMessageContaining("already been erased");
    }

    @Test
    void erasingClearsEverythingThatIdentifiesTheCandidate() {
        RecAgencyCandidate c = RecAgencyCandidate.create(UUID.randomUUID(), "Thandi Nkosi", "t@example.com", "0820000000", "Engineer", "Acme", "java", "REFERRAL");
        c.update("Thandi Nkosi", "t@example.com", "0820000000", "Engineer", "Acme", "java", "Strong candidate");
        c.attachCvEvidence(UUID.randomUUID(), "cv.pdf");
        c.erase();
        assertThat(c.getFullName()).isEqualTo("Erased candidate");
        assertThat(c.getEmail()).isNull();
        assertThat(c.getPhone()).isNull();
        assertThat(c.getSkills()).isNull();
        assertThat(c.getNotes()).isNull();
        assertThat(c.getCurrentEmployer()).isNull();
        assertThat(c.getCvEvidenceId()).isNull();
        assertThat(c.getCvFileName()).isNull();
        assertThat(c.getStatus()).isEqualTo("ERASED");
    }

    @Test
    void cvFilesAreLimitedToPdfOrWordAndTenMegabytes() {
        RecCandidatePortalRules.checkCvFile("My CV.PDF", 1000);
        RecCandidatePortalRules.checkCvFile("cv.docx", 10L * 1024 * 1024);
        assertThatThrownBy(() -> RecCandidatePortalRules.checkCvFile("cv.exe", 1000)).hasMessageContaining("PDF or Word");
        assertThatThrownBy(() -> RecCandidatePortalRules.checkCvFile("cv", 1000)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> RecCandidatePortalRules.checkCvFile("cv.pdf", 0)).hasMessageContaining("empty");
        assertThatThrownBy(() -> RecCandidatePortalRules.checkCvFile("cv.pdf", 10L * 1024 * 1024 + 1)).hasMessageContaining("10 MB");
        assertThatThrownBy(() -> RecCandidatePortalRules.checkCvFile(null, 10)).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void aReplacementCarriesNoFeeButKeepsItsOwnGuarantee() {
        var r = RecAgencyFeeRules.replacement(90);
        assertThat(r.pct()).isEqualByComparingTo("0");
        assertThat(r.guaranteeDays()).isEqualTo(90);
        assertThat(r.source()).isEqualTo("REPLACEMENT");
        assertThat(r.agreementId()).isNull();
    }
}
