package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.clinic.application.internal.ClinicAccessLogService.Target;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A letter template filled in for a patient or a visit is a read of that record (0998). */
class ClinicAccessLogRenderTest {

    static final String T = "9ecb3dc7-75d4-4e56-b0a2-c95d3c7c584f", P = "11111111-2222-3333-4444-555555555555", C = "66666666-7777-8888-9999-000000000000";
    static final String PATH = "/api/v1/clinic/letter-templates/" + T + "/render";

    @Test
    void aPatientIdInTheQueryLogsThePatient() {
        List<Target> t = ClinicAccessLogService.classifyAll(PATH, "patientId=" + P);
        assertThat(t.size() == 1).isTrue();
        assertThat(t.get(0).resourceType()).isEqualTo("PATIENT");
        assertThat(t.get(0).patientId()).isEqualTo(UUID.fromString(P));
    }

    @Test
    void aVisitIdInTheQueryLogsTheConsultation() {
        List<Target> t = ClinicAccessLogService.classifyAll(PATH, "recipientName=Dr+X&consultationId=" + C);
        assertThat(t.size() == 1).isTrue();
        assertThat(t.get(0).resourceType()).isEqualTo("CONSULTATION");
        assertThat(t.get(0).resourceId()).isEqualTo(UUID.fromString(C));
    }

    @Test
    void bothIdsLogBothRecords() {
        List<Target> t = ClinicAccessLogService.classifyAll(PATH, "consultationId=" + C + "&patientId=" + P);
        assertThat(t.size() == 2).isTrue();
    }

    @Test
    void aTemplateWithNoPatientOrVisitIsNotLogged() {
        assertThat(ClinicAccessLogService.classifyAll(PATH, null).isEmpty()).isTrue();
        assertThat(ClinicAccessLogService.classifyAll(PATH, "recipientName=Dr+X").isEmpty()).isTrue();
        assertThat(ClinicAccessLogService.classifyAll(PATH, "patientId=not-an-id").isEmpty()).isTrue();
    }

    @Test
    void theQueryIsOnlyReadForTheRenderPath() {
        assertThat(ClinicAccessLogService.classifyAll("/api/v1/clinic/letter-templates", "patientId=" + P).isEmpty()).isTrue();
        assertThat(ClinicAccessLogService.classifyAll("/api/v1/clinic/medications", "patientId=" + P).isEmpty()).isTrue();
        assertThat(ClinicAccessLogService.classifyAll("/api/v1/clinic/letter-templates/" + T + "/render/x", "patientId=" + P).isEmpty()).isTrue();
    }

    @Test
    void aPathRecordStillWinsAndTheQueryIsNotAddedToIt() {
        List<Target> t = ClinicAccessLogService.classifyAll("/api/v1/clinic/patients/" + P + "/observations/latest", "patientId=" + C);
        assertThat(t.size() == 1).isTrue();
        assertThat(t.get(0).patientId()).isEqualTo(UUID.fromString(P));
    }

    @Test
    void anotherParameterNamedLikeAnIdDoesNotCount() {
        assertThat(ClinicAccessLogService.classifyAll(PATH, "xpatientId=" + P).isEmpty()).isTrue();
        assertThat(ClinicAccessLogService.classifyAll(PATH, "xconsultationId=" + C).isEmpty()).isTrue();
    }
}
