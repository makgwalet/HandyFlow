package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyCvReaderTest {

    private static final String CV = """
            THABO MOKOENA
            Johannesburg, Gauteng
            Cell: 082 555 1234 | thabo.mokoena@example.com
            linkedin.com/in/thabo-mokoena

            Profile
            Accountant with 8 years of experience in retail finance.

            Key Skills
            • Pastel Partner, Excel
            • Bookkeeping; Payroll
            • Customer Service

            Education
            BCom Accounting (Honours) - University of Pretoria, 2014
            Matric - Parktown High, 2008

            Work Experience
            Senior Accountant, Acme Retail, 2016 - 2024
            """;

    @Test
    void picksOutTheContactDetails() {
        var s = RecAgencyCvReader.read(CV);
        assertThat(s.fullName()).isEqualTo("Thabo Mokoena");
        assertThat(s.email()).isEqualTo("thabo.mokoena@example.com");
        assertThat(s.phone()).isEqualTo("082 555 1234");
        assertThat(s.linkedinUrl()).isEqualTo("https://linkedin.com/in/thabo-mokoena");
    }

    @Test
    void picksOutPlaceQualificationAndExperience() {
        var s = RecAgencyCvReader.read(CV);
        assertThat(s.city()).isEqualTo("Johannesburg");
        assertThat(s.province()).isEqualTo("Gauteng");
        assertThat(s.highestQualification()).contains("BCom Accounting (Honours)");
        assertThat(s.yearsExperience()).isEqualTo(8);
    }

    @Test
    void readsTheSkillsListAndAddsKnownNamesWithoutRepeats() {
        var s = RecAgencyCvReader.read(CV);
        assertThat(s.skills()).contains("Pastel Partner", "Excel", "Bookkeeping", "Payroll", "Customer Service");
        assertThat(s.skills().stream().filter(x -> x.equalsIgnoreCase("Excel")).count()).isEqualTo(1);
        // "Pastel" is a synonym of "Pastel Partner", so it is not listed twice
        assertThat(s.skills().stream().filter(x -> x.toLowerCase().startsWith("pastel")).count()).isEqualTo(1);
    }

    @Test
    void aCityAloneGivesItsProvince() {
        var s = RecAgencyCvReader.read("Sipho Dlamini\nDurban\n0731234567\n");
        assertThat(s.city()).isEqualTo("Durban");
        assertThat(s.province()).isEqualTo("KwaZulu-Natal");
        assertThat(s.phone()).isEqualTo("0731234567");
    }

    @Test
    void internationalPhoneFormatIsRead() {
        assertThat(RecAgencyCvReader.read("Ann Smith\n+27 82 555 1234\n").phone()).isEqualTo("+27 82 555 1234");
    }

    @Test
    void aHeadingIsNotTakenForAName() {
        assertThat(RecAgencyCvReader.read("Curriculum Vitae\nMary Jane Botha\n").fullName()).isEqualTo("Mary Jane Botha");
        assertThat(RecAgencyCvReader.read("CURRICULUM VITAE\nPersonal Details\n").fullName()).isNull();
    }

    @Test
    void yearsNeedTheWordExperienceOnTheLine() {
        assertThat(RecAgencyCvReader.read("Worked 5 years at Acme\n").yearsExperience()).isNull();
        assertThat(RecAgencyCvReader.read("Over 12+ years experience in sales\n").yearsExperience()).isEqualTo(12);
    }

    @Test
    void theHighestQualificationWins() {
        var s = RecAgencyCvReader.read("Matric\nNational Diploma: Engineering\nMasters in Engineering\n");
        assertThat(s.highestQualification()).containsIgnoringCase("Masters");
    }

    @Test
    void blankOrUnreadableTextGivesNothing() {
        assertThat(RecAgencyCvReader.read(null).isEmpty()).isTrue();
        assertThat(RecAgencyCvReader.read("   \n  ").isEmpty()).isTrue();
    }

    @Test
    void javaIsNotFoundInsideJavaScript() {
        var s = RecAgencyCvReader.read("Dev Person\nI know JavaScript well.\n");
        assertThat(s.skills()).contains("JavaScript").doesNotContain("Java");
    }

    @Test
    void neverLooksForIdNumbersOrPersonalCharacteristics() {
        var s = RecAgencyCvReader.read("Jo Nkosi\nID number: 8001015009087\nGender: Male\nMarital status: Married\n");
        assertThat(s.skills()).noneMatch(x -> x.contains("8001015009087") || x.toLowerCase().contains("married") || x.toLowerCase().contains("male"));
    }

    private static String[] job(String text) {
        var s = RecAgencyCvReader.read(text);
        return new String[] { s.currentTitle(), s.currentEmployer() };
    }

    @Test
    void readsTheCurrentJobFromTheFirstDatedEntry() {
        assertThat(job(CV)).containsExactly("Senior Accountant", "Acme Retail");
    }

    @Test
    void readsTheOtherCommonLayouts() {
        assertThat(job("Jo Doe\nExperience\nAcme Retail | Senior Accountant | Jan 2016 – Present\n")).containsExactly("Senior Accountant", "Acme Retail");
        assertThat(job("Jo Doe\nEmployment History\nBookkeeper at Mokoena Trading (2019-2023)\n")).containsExactly("Bookkeeper", "Mokoena Trading");
        assertThat(job("Jo Doe\nWork Experience\nSenior Accountant\nAcme Retail\n2016 - Present\n")).containsExactly("Senior Accountant", "Acme Retail");
        assertThat(job("Jo Doe\nWork Experience\n2016 - Present\nWarehouse Supervisor\nPick n Pay\n")).containsExactly("Warehouse Supervisor", "Pick n Pay");
    }

    @Test
    void whenItCannotTellTitleFromEmployerItSuggestsNeither() {
        assertThat(job("Jo Doe\nWork Experience\nAcme Retail, Cape Town, 2016 - 2024\n")).containsExactly(null, null);
        assertThat(job("Jo Doe\nSkills\nExcel\n")).containsExactly(null, null);
    }
}
