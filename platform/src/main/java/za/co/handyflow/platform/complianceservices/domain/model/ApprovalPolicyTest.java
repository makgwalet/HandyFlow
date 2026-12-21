package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ApprovalPolicyTest {

    @Test
    void ownerCanApproveAnyLevel() {
        for (String a : new String[]{"CONSULTANT", "COMPLIANCE_MANAGER", "PRACTICE_OWNER", "PRACTICE_OWNER_WITH_EXCEPTION"})
            assertThat(ApprovalPolicy.levelProblem(a, true)).isNull();
    }

    @Test
    void managerCanApproveOnlyUpToTheManagerLimit() {
        assertThat(ApprovalPolicy.levelProblem("COMPLIANCE_MANAGER", false)).isNull();
        assertThat(ApprovalPolicy.levelProblem("CONSULTANT", false)).isNull();
        assertThat(ApprovalPolicy.levelProblem("PRACTICE_OWNER", false)).contains("practice owner");
        assertThat(ApprovalPolicy.levelProblem("PRACTICE_OWNER_WITH_EXCEPTION", false)).contains("practice owner");
    }

    @Test
    void strictRefusesTheWriterAndTheSenderButNotSomeoneElse() {
        UUID writer = UUID.randomUUID(), sender = UUID.randomUUID(), other = UUID.randomUUID();
        assertThat(ApprovalPolicy.selfApprovalProblem(true, writer, writer, sender)).isNotNull();
        assertThat(ApprovalPolicy.selfApprovalProblem(true, sender, writer, sender)).isNotNull();
        assertThat(ApprovalPolicy.selfApprovalProblem(true, other, writer, sender)).isNull();
        assertThat(ApprovalPolicy.selfApprovalProblem(true, writer, writer, null)).isNotNull();
    }

    @Test
    void notStrictNeverBlocks() {
        UUID writer = UUID.randomUUID();
        assertThat(ApprovalPolicy.selfApprovalProblem(false, writer, writer)).isNull();
    }
}
