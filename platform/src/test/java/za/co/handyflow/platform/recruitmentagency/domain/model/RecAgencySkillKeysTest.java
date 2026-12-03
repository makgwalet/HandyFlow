package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencySkillKeysTest {

    private static boolean found(String stored, String filter) {
        return RecAgencySkills.indexKey(stored).contains("|" + RecAgencySkills.filterKey(filter) + "|");
    }

    @Test
    void javaDoesNotFindJavaScript() {
        assertThat(found("JavaScript, React", "Java")).isFalse();
        assertThat(found("Java, Spring Boot", "Java")).isTrue();
    }

    @Test
    void synonymsFindEachOther() {
        assertThat(found("JavaScript", "JS")).isTrue();
        assertThat(found("JS", "JavaScript")).isTrue();
        assertThat(found("Postgres", "PostgreSQL")).isTrue();
        assertThat(found("MS Excel", "Excel")).isTrue();
        assertThat(found("Code 14", "Code EC")).isTrue();
    }

    @Test
    void aMultiWordSkillIsFoundWholeAndByItsWords() {
        assertThat(found("Customer Service, Sales", "Customer Service")).isTrue();
        assertThat(found("Customer Service, Sales", "Customer Support")).isTrue();
        assertThat(found("Java 17", "Java")).isTrue();
        assertThat(found("Project Management", "Management")).isTrue();
    }

    @Test
    void mssqlIsNotSql() {
        assertThat(found("MSSQL", "SQL")).isFalse();
        assertThat(found("SQL, Excel", "SQL")).isTrue();
    }

    @Test
    void capitalsAndSpacingDoNotMatter() {
        assertThat(found("  power bi ,EXCEL", "PowerBI")).isTrue();
        assertThat(found("C#, C++", "c#")).isTrue();
    }

    @Test
    void nothingStoredMeansNothingFound() {
        assertThat(RecAgencySkills.indexKey(null)).isEmpty();
        assertThat(RecAgencySkills.indexKey("  ,  ")).isEmpty();
        assertThat(RecAgencySkills.filterKey("  ")).isEmpty();
    }

    @Test
    void keysOnlyHaveLettersAndDigits() {
        assertThat(RecAgencySkills.indexKey("100%; DROP-TABLE, a_b")).matches("\\|[a-z0-9|]+\\|");
    }

    @Test
    void theCandidateWorksOutItsOwnKeys() {
        var c = RecAgencyCandidate.create(java.util.UUID.randomUUID(), "Sam", null, null, null, null, "JavaScript, Excel", "MANUAL");
        c.reindexSkills();
        assertThat(c.getSkillsKey()).contains("|javascript|").contains("|excel|").doesNotContain("|java|");
    }
}
