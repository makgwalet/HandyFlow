package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockMultipartFile;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.repository.DeskCommentRepository;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.documents.application.DocumentScanner;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Every file passes the same gate; customers see only what is shared with them (patch 0280). Mocks only. */
class DeskAttachmentServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskTicketRepository tickets = mock(DeskTicketRepository.class);
    DeskCommentRepository comments = mock(DeskCommentRepository.class);
    FileStorageService storage = mock(FileStorageService.class);
    DocumentScanner scanner = mock(DocumentScanner.class);
    AuditTrailFacade audit = mock(AuditTrailFacade.class);
    DeskAttachmentService service;
    TenantId tenant = TenantId.generate();
    DeskTicket ticket;

    @BeforeEach
    void setUp() throws Exception {
        service = new DeskAttachmentService(jdbc, tickets, comments, storage, scanner, audit);
        ticket = DeskTicket.create(tenant, "TKT-0001", "HELPDESK", "Ann", "ann@example.com", null, null, "S", "D", null, "NORMAL", null, null);
        when(tickets.findByIdAndTenantId(ticket.getId(), tenant)).thenReturn(Optional.of(ticket));
        when(tickets.findByPublicToken(ticket.getPublicToken())).thenReturn(Optional.of(ticket));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        when(scanner.scan(anyString(), anyString(), any())).thenReturn(DocumentScanner.Result.clean());
        when(storage.store(anyString(), anyString(), anyString(), any())).thenReturn("key-1");
    }

    private static MockMultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf", "%PDF-1.4\n1 0 obj".getBytes(StandardCharsets.ISO_8859_1));
    }

    private static HandyFlowException thrown(Runnable r) {
        try { r.run(); } catch (HandyFlowException e) { return e; }
        throw new AssertionError("expected a HandyFlowException");
    }

    @Test
    void aCleanDocumentIsStoredScannedAndAudited() throws Exception {
        var saved = service.uploadAsStaff(tenant, ticket.getId(), pdf("../../quote.pdf"), "Sam", true);
        assertThat(saved.fileName()).isEqualTo("quote.pdf");
        assertThat(saved.scanStatus()).isEqualTo("CLEAN");
        assertThat(saved.contentType()).isEqualTo("application/pdf");
        verify(storage).store(contains(tenant.getValue().toString()), eq("quote.pdf"), eq("application/pdf"), any());
        verify(jdbc).update(startsWith("INSERT INTO desk_attachments"), any(Object[].class));
        verify(audit).record(eq(tenant), eq("DESK_ATTACHMENT_ADDED"), anyString(), eq(ticket.getId()), any(), any());
    }

    @Test
    void anInfectedFileIsRefusedAndNeverStored() throws Exception {
        when(scanner.scan(anyString(), anyString(), any())).thenReturn(new DocumentScanner.Result(DocumentScanner.Status.INFECTED, "Eicar"));
        HandyFlowException e = thrown(() -> service.uploadAsStaff(tenant, ticket.getId(), pdf("a.pdf"), "Sam", false));
        assertThat(e.getErrorCode()).isEqualTo("FILE_INFECTED");
        assertThat(e.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        verify(storage, never()).store(anyString(), anyString(), anyString(), any());
    }

    @Test
    void aProgramNamedLikeAPdfIsRefusedBeforeScanning() {
        var exe = new MockMultipartFile("file", "invoice.pdf", "application/pdf", "MZ\u0090\u0000program".getBytes(StandardCharsets.ISO_8859_1));
        HandyFlowException e = thrown(() -> service.uploadAsStaff(tenant, ticket.getId(), exe, "Sam", false));
        assertThat(e.getErrorCode()).isEqualTo("FILE_TYPE_NOT_ALLOWED");
        verifyNoInteractions(scanner);
    }

    @Test
    void whenScanningIsRequiredAnUnscannedFileIsRefused() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "scanRequired", true);
        when(scanner.scan(anyString(), anyString(), any())).thenReturn(DocumentScanner.Result.skipped("none"));
        HandyFlowException e = thrown(() -> service.uploadAsStaff(tenant, ticket.getId(), pdf("a.pdf"), "Sam", false));
        assertThat(e.getErrorCode()).isEqualTo("SCAN_UNAVAILABLE");
    }

    @Test
    void anUnscannedFileIsKeptAndMarkedWhenScanningIsNotRequired() {
        when(scanner.scan(anyString(), anyString(), any())).thenReturn(DocumentScanner.Result.skipped("none"));
        assertThat(service.uploadAsStaff(tenant, ticket.getId(), pdf("a.pdf"), "Sam", false).scanStatus()).isEqualTo("SKIPPED");
    }

    @Test
    void aCustomerCannotAddToAClosedRequest() {
        ticket.close();
        HandyFlowException e = thrown(() -> service.uploadAsCustomer(ticket.getPublicToken(), pdf("a.pdf")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_TICKET_CLOSED");
    }

    @Test
    void aCustomerIsStoppedAtTheirFileLimit() {
        when(jdbc.queryForObject(contains("uploaded_by_type = 'CUSTOMER'"), eq(Integer.class), any(Object[].class))).thenReturn(10);
        HandyFlowException e = thrown(() -> service.uploadAsCustomer(ticket.getPublicToken(), pdf("a.pdf")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_ATTACHMENT_LIMIT");
    }

    @Test
    void aCustomerUploadIsSharedAndAttributedToThem() {
        var saved = service.uploadAsCustomer(ticket.getPublicToken(), pdf("proof.pdf"));
        assertThat(saved.mine()).isTrue();
        assertThat(saved.fileName()).isEqualTo("proof.pdf");
    }

    @SuppressWarnings("unchecked")
    private void stubRow(UUID ticketId, boolean shared) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("ticket_id", UUID.class)).thenReturn(ticketId);
        when(rs.getString("file_name")).thenReturn("a.pdf");
        when(rs.getString("file_type")).thenReturn("application/pdf");
        when(rs.getString("storage_key")).thenReturn("key-1");
        when(rs.getBoolean("shared")).thenReturn(shared);
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(inv -> List.of(((RowMapper<?>) inv.getArgument(1)).mapRow(rs, 0)));
        when(storage.retrieve("key-1")).thenReturn("%PDF-1.4".getBytes());
    }

    @Test
    void aCustomerCannotFetchAFileStaffKeptInternal() throws Exception {
        stubRow(ticket.getId(), false);
        HandyFlowException e = thrown(() -> service.downloadForCustomer(ticket.getPublicToken(), UUID.randomUUID()));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(storage, never()).retrieve(anyString());
    }

    @Test
    void aCustomerCannotFetchAFileFromAnotherTicket() throws Exception {
        stubRow(UUID.randomUUID(), true);
        HandyFlowException e = thrown(() -> service.downloadForCustomer(ticket.getPublicToken(), UUID.randomUUID()));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void aCustomerCanFetchASharedFileOnTheirOwnTicket() throws Exception {
        stubRow(ticket.getId(), true);
        var f = service.downloadForCustomer(ticket.getPublicToken(), UUID.randomUUID());
        assertThat(f.fileName()).isEqualTo("a.pdf");
        assertThat(f.bytes()).isNotEmpty();
    }
}
