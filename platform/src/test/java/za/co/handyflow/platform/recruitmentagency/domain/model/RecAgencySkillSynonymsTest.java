package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencySkillSynonymsTest {

    @Test
    void sameSkillWrittenDifferentlyIsTheSame() {
        assertThat(RecAgencySkills.sameSkill("MS Excel", "Excel")).isTrue();
        assertThat(RecAgencySkills.sameSkill("Microsoft Excel", "excel")).isTrue();
        assertThat(RecAgencySkills.sameSkill("Power BI", "PowerBI")).isTrue();
        assertThat(RecAgencySkills.sameSkill("Power-BI", "power bi")).isTrue();
        assertThat(RecAgencySkills.sameSkill("C#", "c sharp")).isTrue();
        assertThat(RecAgencySkills.sameSkill(".NET", "dotnet")).isTrue();
    }

    @Test
    void listedSynonymsMatch() {
        assertThat(RecAgencySkills.sameSkill("JS", "JavaScript")).isTrue();
        assertThat(RecAgencySkills.sameSkill("Postgres", "PostgreSQL")).isTrue();
        assertThat(RecAgencySkills.sameSkill("Sage Pastel", "Pastel")).isTrue();
        assertThat(RecAgencySkills.sameSkill("PrDP", "Professional Driving Permit")).isTrue();
        assertThat(RecAgencySkills.sameSkill("Code 14", "Code EC")).isTrue();
        assertThat(RecAgencySkills.sameSkill("MSSQL", "SQL Server")).isTrue();
    }

    @Test
    void differentSkillsAreNotMerged() {
        assertThat(RecAgencySkills.sameSkill("Java", "JavaScript")).isFalse();
        assertThat(RecAgencySkills.sameSkill("MSSQL", "SQL")).isFalse();
        assertThat(RecAgencySkills.sameSkill("Excel", "Word")).isFalse();
        assertThat(RecAgencySkills.sameSkill("", "Excel")).isFalse();
        assertThat(RecAgencySkills.sameSkill(null, null)).isFalse();
    }

    @Test
    void aSynonymCountsInMatching() {
        RecAgencyMatchMath.RoleFacts role = new RecAgencyMatchMath.RoleFacts("JavaScript, Postgres", null, null, null, null, null, null, null, null, true);
        RecAgencyMatchMath.CandidateFacts person = new RecAgencyMatchMath.CandidateFacts("JS, PostgreSQL", null, null, null, false, null, null, "SA_CITIZEN", null);
        assertThat(RecAgencyMatchMath.match(role, person, java.time.LocalDate.of(2026, 12, 2)).score()).isEqualTo(100);
    }

    @Test
    void qualificationIsScoredAgainstTheRolesMinimum() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 2);
        RecAgencyMatchMath.RoleFacts degreeRole = new RecAgencyMatchMath.RoleFacts(null, null, null, null, null, null, null, null, null, true, "Degree in Accounting");
        assertThat(RecAgencyMatchMath.hasCriteria(degreeRole)).isTrue();

        RecAgencyMatchMath.Match meets = RecAgencyMatchMath.match(degreeRole, withQualification("BCom Honours"), today);
        assertThat(meets.score()).isEqualTo(100);
        assertThat(meets.reasons().get(0)).contains("meets the minimum");

        RecAgencyMatchMath.Match oneBelow = RecAgencyMatchMath.match(degreeRole, withQualification("National Diploma"), today);
        assertThat(oneBelow.score()).isEqualTo(50);
        assertThat(oneBelow.reasons().get(0)).contains("one level below");

        RecAgencyMatchMath.Match farBelow = RecAgencyMatchMath.match(degreeRole, withQualification("Matric"), today);
        assertThat(farBelow.score()).isZero();
        assertThat(farBelow.reasons().get(0)).contains("below the minimum");
    }

    @Test
    void anUnknownQualificationIsFlaggedNotPenalised() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 2);
        RecAgencyMatchMath.RoleFacts role = new RecAgencyMatchMath.RoleFacts("Excel", null, null, null, null, null, null, null, null, true, "Diploma");
        RecAgencyMatchMath.CandidateFacts blank = new RecAgencyMatchMath.CandidateFacts("Excel", null, null, null, false, null, null, "SA_CITIZEN", null, null);
        RecAgencyMatchMath.Match m = RecAgencyMatchMath.match(role, blank, today);
        assertThat(m.warnings()).contains("Qualification not recorded");
        RecAgencyMatchMath.CandidateFacts odd = new RecAgencyMatchMath.CandidateFacts("Excel", null, null, null, false, null, null, "SA_CITIZEN", null, "Self taught");
        assertThat(RecAgencyMatchMath.match(role, odd, today).warnings()).anyMatch(w -> w.contains("could not be read"));
    }

    @Test
    void aRoleWithAnUnreadableMinimumIsNotScoredOnIt() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 2);
        RecAgencyMatchMath.RoleFacts role = new RecAgencyMatchMath.RoleFacts("Excel", null, null, null, null, null, null, null, null, true, "Relevant tertiary");
        assertThat(RecAgencyMatchMath.match(role, withQualification("Matric"), today).score()).isEqualTo(0);
        RecAgencyMatchMath.CandidateFacts skilled = new RecAgencyMatchMath.CandidateFacts("Excel", null, null, null, false, null, null, "SA_CITIZEN", null, "Matric");
        assertThat(RecAgencyMatchMath.match(role, skilled, today).score()).isEqualTo(100);
    }

    private static RecAgencyMatchMath.CandidateFacts withQualification(String q) {
        return new RecAgencyMatchMath.CandidateFacts(null, null, null, null, false, null, null, "SA_CITIZEN", null, q);
    }
}
