package za.co.handyflow.platform.measures.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.measures.application.Figures.Figure;
import za.co.handyflow.platform.measures.application.Figures.State;
import za.co.handyflow.platform.measures.application.HomePages;
import za.co.handyflow.platform.measures.application.MeasureDesk;
import za.co.handyflow.platform.measures.application.Periods;
import za.co.handyflow.platform.measures.application.Records;
import za.co.handyflow.platform.measures.application.Reports;
import za.co.handyflow.platform.measures.application.Schedules;
import za.co.handyflow.platform.measures.application.Viewer;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({MeasureController.class, HomeController.class, ReportDownloadController.class})
@Import(WebMvcTestSecuritySupport.class)
class MeasureControllerTest {

    static final UUID TENANT = UUID.randomUUID(), ME = UUID.randomUUID(), ID = UUID.randomUUID();
    static final String M = "/api/v1/measures", H = "/api/v1/home";
    static final LocalDate DAY = LocalDate.of(2026, 12, 27);

    @Autowired MockMvc mvc;
    @MockitoBean MeasureDesk desk;
    @MockitoBean HomePages pages;
    @MockitoBean Reports reports;
    @MockitoBean Schedules schedules;

    @BeforeEach void who() {
        TenantContext.setTenantId(TENANT.toString());
        TenantContext.setUserId(ME.toString());
        Figure none = new Figure("invoicing.sales", State.NO_DATA, null, null, null, 0, List.of(), "No data yet. Send your first invoice", DAY, DAY, "Today", null);
        when(desk.home(any(), any(), any())).thenReturn(new MeasureDesk.Page(new HomePages.Layout(HomePages.From.STANDARD, List.of(), List.of("invoicing.sales")), Periods.THIS_MONTH, DAY, List.of(none), List.of(), List.of()));
        when(desk.measure(any(), any())).thenReturn(new Measure("invoicing.sales", "Sales").question("How much did we sell?"));
        when(desk.figure(any(), any(), any())).thenReturn(none);
    }

    @AfterEach void clear() { TenantContext.clear(); }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b) { return b.contentType(MediaType.APPLICATION_JSON).content("{}"); }

    private static Viewer me() { return argThat(v -> v.tenant().getValue().equals(TENANT) && v.person().equals(ME)); }

    @Test @DisplayName("Nobody without a sign-in")
    void signIn() throws Exception {
        for (MockHttpServletRequestBuilder b : new MockHttpServletRequestBuilder[]{get(H), get(M), get(M + "/invoicing.sales"), get(M + "/invoicing.sales/records"), get(M + "/reports"), post(M + "/invoicing.sales/reports"), get(M + "/schedules")}) mvc.perform(json(b)).andExpect(status().isUnauthorized());
        verifyNoInteractions(desk, reports, schedules);
    }

    @Test @WithMockUser(authorities = "INVOICE_READ") @DisplayName("The company, the person and the rights come from the sign-in; no data is not zero")
    void home() throws Exception {
        mvc.perform(get(H).param("period", "THIS_MONTH")).andExpect(status().isOk()).andExpect(jsonPath("$.data.tiles[0].state").value("NO_DATA")).andExpect(jsonPath("$.data.tiles[0].value").isEmpty()).andExpect(jsonPath("$.data.periods[0].key").value("TODAY"));
        verify(desk).home(argThat(v -> v.tenant().getValue().equals(TENANT) && v.person().equals(ME) && v.held().contains("INVOICE_READ")), eq("THIS_MONTH"), eq(null));
        mvc.perform(json(put(H + "/layout")).content("{\"tiles\":[\"invoicing.sales\"]}")).andExpect(status().isOk());
        verify(pages).save(me(), eq(List.of("invoicing.sales")));
        mvc.perform(delete(H + "/layout")).andExpect(status().isOk());
        verify(pages).forget(me());
    }

    @Test @WithMockUser(authorities = "INVOICE_READ") @DisplayName("Pages of roles, and the names of colleagues, are for those who manage the settings")
    void administratorsOnly() throws Exception {
        for (MockHttpServletRequestBuilder b : new MockHttpServletRequestBuilder[]{get(H + "/roles"), put(H + "/roles/" + ID), delete(H + "/roles/" + ID), get(M + "/schedules/people").param("measure", "invoicing.sales")}) mvc.perform(json(b)).andExpect(status().isForbidden());
        verifyNoInteractions(pages, schedules);
    }

    @Test @WithMockUser(authorities = "SETTINGS_MANAGE") @DisplayName("An administrator sets the page of a role")
    void rolePage() throws Exception {
        mvc.perform(json(put(H + "/roles/" + ID)).content("{\"tiles\":[]}")).andExpect(status().isOk());
        verify(pages).saveRole(me(), eq(ID), eq(List.of()));
        mvc.perform(get(M + "/schedules/people").param("measure", "invoicing.sales")).andExpect(status().isOk());
    }

    @Test @WithMockUser(authorities = "INVOICE_READ") @DisplayName("A figure, its records and the refusals of the service")
    void figure() throws Exception {
        mvc.perform(get(M + "/invoicing.sales").param("from", "2026-12-01").param("to", "2026-12-27")).andExpect(status().isOk()).andExpect(jsonPath("$.data.definition.question").value("How much did we sell?")).andExpect(jsonPath("$.data.currency").value("ZAR"));
        verify(desk).figure(me(), eq("invoicing.sales"), eq(new MeasureDesk.Pick(null, LocalDate.of(2026, 12, 1), DAY, null)));
        when(desk.records(any(), any(), any(), any(), any())).thenReturn(new ListPage<>(List.of(new Records.Line("1", DAY, "Main", Map.of("amount", "10.00"), "/invoices/1")), "next", 7L));
        mvc.perform(get(M + "/invoicing.sales/records").param("size", "50").param("part", "Main")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].values.amount").value("10.00")).andExpect(jsonPath("$.data.nextCursor").value("next")).andExpect(jsonPath("$.data.total").value(7));

        when(desk.measure(any(), eq("fuel.margin"))).thenThrow(new AccessDeniedException("no"));
        mvc.perform(get(M + "/fuel.margin")).andExpect(status().isForbidden());
        when(desk.records(any(), any(), argThat(p -> p != null && ID.equals(p.unit())), any(), any())).thenThrow(new HandyFlowException("Branch not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(get(M + "/invoicing.sales/records").param("unit", ID.toString())).andExpect(status().isNotFound());
    }

    @Test @WithMockUser(authorities = "INVOICE_READ") @DisplayName("200 when the report is there, 202 when it is made in the background")
    void report() throws Exception {
        when(desk.report(any(), any(), any(), any())).thenReturn(report("READY"), report("WAITING"));
        mvc.perform(json(post(M + "/invoicing.sales/reports"))).andExpect(status().isOk());
        mvc.perform(json(post(M + "/invoicing.sales/reports"))).andExpect(status().isAccepted()).andExpect(jsonPath("$.data.state").value("WAITING"));
        when(reports.link(any(), eq(ID))).thenThrow(new HandyFlowException("Report not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(json(post(M + "/reports/" + ID + "/link"))).andExpect(status().isNotFound());
        mvc.perform(get(M + "/reports")).andExpect(status().isOk());
        verify(reports).list(me());
        mvc.perform(json(post(M + "/schedules")).content("{\"name\":\"Sales\",\"measure\":\"invoicing.sales\",\"period\":\"LAST_MONTH\",\"frequency\":\"MONTHLY\",\"day\":1}")).andExpect(status().isCreated());
        verify(schedules).add(me(), argThat(s -> s.frequency() == Schedules.Frequency.MONTHLY && s.people() == null));
    }

    @Test @DisplayName("The download needs a link that is still good, and no sign-in")
    void download() throws Exception {
        when(reports.open("old")).thenThrow(new HandyFlowException("too old", HttpStatus.NOT_FOUND, "LINK_EXPIRED"));
        mvc.perform(get("/api/v1/public/measure-reports/old")).andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("LINK_EXPIRED"));
    }

    private static Reports.Report report(String state) { return new Reports.Report(ID, "invoicing.sales", "Sales", DAY, DAY, null, null, state, false, null, null, null, 1L, 1L, null); }
}
