package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the source to make sure the rules are really used where the audit said they were missing. */
class InsBrokWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/insurancebrokerage/";

    private static String src(String rel) throws IOException { return Files.readString(Path.of(BASE + rel)); }

    /** The text of one method, from its signature to the next method at the same indent. */
    private static String method(String file, String signature) throws IOException {
        String s = src(file);
        int at = s.indexOf(signature);
        assertThat(at).as("method " + signature).isGreaterThan(-1);
        int end = s.indexOf("\n    @", at + signature.length());
        int end2 = s.indexOf("\n    public ", at + signature.length());
        int stop = Math.min(end < 0 ? s.length() : end, end2 < 0 ? s.length() : end2);
        return s.substring(at, stop);
    }

    @Test
    void createQuoteChecksTheDetailsAndOwnership() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy createQuote(");
        assertThat(m).contains("InsBrokRules.requirePolicy(");
        assertThat(m).contains("requireOwnClientAndInsurer(");
    }

    @Test
    void updateChecksTheDetailsAndAChangedInsurer() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy update(");
        assertThat(m).contains("InsBrokRules.requirePolicy(");
        assertThat(m).contains("insurerService.findActive(");
    }

    @Test
    void renewChecksItsFigures() throws IOException {
        assertThat(method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy renew(")).contains("InsBrokRules.requireRenewal(");
    }

    @Test
    void theOwnershipCheckRefusesSwitchedOffRecords() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "private void requireOwnClientAndInsurer(");
        assertThat(m).contains("clientService.findActive(").contains("insurerService.findActive(");
        assertThat(m).contains(".isActive()");
    }

    @Test
    void theRenewalChainWalksTheWholeHistory() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "public List<InsBrokPolicy> renewalChain(");
        assertThat(m).contains("InsBrokRules.chainRoot(").contains("MAX_CHAIN");
    }

    @Test
    void clientsAreChecked() throws IOException {
        String s = src("application/internal/InsBrokClientService.java");
        assertThat(s.split("InsBrokRules.requireClient\\(", -1).length - 1).isEqualTo(2);
    }

    @Test
    void aPaymentIsGuardedAndKept() throws IOException {
        String m = method("application/internal/InsBrokCommissionInvoiceService.java",
                "public InsBrokCommissionInvoice recordPayment(TenantId tenantId, UUID id, BigDecimal amount, UUID recordedBy, UUID bankAccountId)");
        assertThat(m).contains("InsBrokRules.requirePayment(");
        assertThat(m).contains("INSERT INTO insbrok_commission_payments");
        assertThat(m).contains("tenant_id");
    }

    @Test
    void thePaymentListIsTenantScopedAndReadable() throws IOException {
        String m = method("application/internal/InsBrokCommissionInvoiceService.java", "public List<java.util.Map<String, Object>> payments(");
        assertThat(m).contains("findActive(tenantId, id)").contains("WHERE tenant_id = ?");
        String c = src("api/InsBrokCommissionInvoiceController.java");
        int at = c.indexOf("\"/commission-invoices/{id}/payments\")\n    @PreAuthorize(\"hasAnyAuthority('INSURANCEBROKERAGE_READ'");
        assertThat(at).isGreaterThan(-1);
    }

    @Test
    void theControllerPassesWhoRecordedIt() throws IOException {
        assertThat(src("api/InsBrokCommissionInvoiceController.java")).contains("TenantContext.getCurrentUserId()");
    }

    @Test
    void theMigrationKeepsPaymentsPerTenant() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1372__insbrok_commission_payments.sql"));
        assertThat(s).contains("tenant_id").contains("CHECK (amount > 0)").contains("IF NOT EXISTS");
    }

    @Test
    void theInvoiceTakesItsVatFromTheCompanySetting() throws IOException {
        String m = method("application/internal/InsBrokCommissionInvoiceService.java", "public InsBrokCommissionInvoice issueForPolicy(");
        assertThat(m).contains("InsBrokRules.vat(commission, settingsService.vatRatePct(tenantId))");
        assertThat(m).doesNotContain("vatAmount = BigDecimal.ZERO");
    }

    @Test
    void theSettingIsPerCompanyAndCheckedBeforeSaving() throws IOException {
        String s = src("application/internal/InsBrokSettingsService.java");
        assertThat(s).contains("WHERE tenant_id = ?").contains("InsBrokRules.requireVatRate(").contains("ON CONFLICT (tenant_id)");
        assertThat(s).contains("return rows.isEmpty() ? BigDecimal.ZERO");
    }

    @Test
    void onlyAnAdminMayChangeTheSetting() throws IOException {
        String c = src("api/InsBrokSettingsController.java");
        int put = c.indexOf("@PutMapping");
        assertThat(c.substring(put, put + 120)).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')");
    }

    @Test
    void theSettingsMigrationDefaultsToZero() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1373__insbrok_settings.sql"));
        assertThat(s).contains("DEFAULT 0").contains("tenant_id").contains("IF NOT EXISTS");
    }

    @Test
    void activationAndRenewalRecordExpectedCommissionAndRespectTheInvoiceSetting() throws IOException {
        String s = src("application/internal/InsBrokPolicyService.java");
        assertThat(s.split("issueCommission\\(", -1).length - 1).isEqualTo(3); // two calls and the method itself
        String m = method("application/internal/InsBrokPolicyService.java", "private void issueCommission(");
        assertThat(m).contains("expectedCommissionService.recordForPolicy(");
        assertThat(m).contains("if (settingsService.clientInvoiceOnActivation(tenantId))");
        assertThat(m).contains("commissionInvoiceService.issueForPolicy(");
        assertThat(s.indexOf("commissionInvoiceService.issueForPolicy(")).isEqualTo(s.lastIndexOf("commissionInvoiceService.issueForPolicy("));
    }

    @Test
    void theClientInvoiceStaysOnUnlessSwitchedOff() throws IOException {
        String s = src("application/internal/InsBrokSettingsService.java");
        assertThat(s).contains("return rows.isEmpty() || rows.get(0)");
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1374__insbrok_agreements_expected.sql"));
        assertThat(sql).contains("client_invoice_on_activation BOOLEAN NOT NULL DEFAULT true");
    }

    @Test
    void cancellingAPolicyVoidsItsExpectedCommission() throws IOException {
        assertThat(method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy cancel(")).contains("voidForPolicy(");
        String v = method("application/internal/InsBrokExpectedCommissionService.java", "public void voidForPolicy(");
        assertThat(v).contains("tenant_id = ?").contains("'VOID'");
    }

    @Test
    void agreementsAreTenantScopedCheckedAndNeverEdited() throws IOException {
        String s = src("application/internal/InsBrokCommissionAgreementService.java");
        assertThat(s).contains("InsBrokRules.requireAgreement(").contains("insurerService.findActive(").contains("InsBrokRules.overlaps(");
        assertThat(s).doesNotContain("SET rate_pct");
        assertThat(s.split("tenant_id = \\?", -1).length - 1).isGreaterThanOrEqualTo(4);
    }

    @Test
    void onlyAnAdminMayChangeAgreements() throws IOException {
        String c = src("api/InsBrokAgreementController.java");
        for (String route : new String[] {"@PostMapping(\"/commission-agreements\")", "@PostMapping(\"/commission-agreements/{id}/end\")"}) {
            int at = c.indexOf(route);
            assertThat(at).as(route).isGreaterThan(-1);
            assertThat(c.substring(at, at + 130)).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')");
        }
    }

    @Test
    void expectedCommissionPostsNothingToAccounting() throws IOException {
        String s = src("application/internal/InsBrokExpectedCommissionService.java");
        assertThat(s).doesNotContain("AccountingFacade").doesNotContain("journal");
    }

    private static final String STM = "application/internal/InsBrokStatementService.java";

    @Test
    void everyChangeToAStatementRequiresItToBeOpen() throws IOException {
        for (String sig : new String[] {"public UUID addLine(", "public void deleteLine(", "public void match(", "public void unmatch(", "public void close("}) {
            assertThat(method(STM, sig)).as(sig).contains("requireOpen(");
        }
        assertThat(method(STM, "private UUID requireOpen(")).contains("IllegalStateException");
    }

    @Test
    void aMatchMustBeThisInsurersOpenExpectedCommission() throws IOException {
        String m = method(STM, "public void match(");
        assertThat(m).contains("insurer_id = ?").contains("status = 'EXPECTED'").contains("tenant_id = ?");
        assertThat(m).contains("matched_by");
    }

    @Test
    void theSystemOnlySuggestsAndNeverMatchesByItself() throws IOException {
        String d = method(STM, "public Map<String, Object> detail(");
        assertThat(d).contains("suggestedExpectedId").contains("InsBrokRules.suggestMatch(");
        assertThat(d).doesNotContain("UPDATE");
    }

    @Test
    void statementsAreTenantScopedAndPostNothingToAccounting() throws IOException {
        String s = src(STM);
        assertThat(s).doesNotContain("AccountingFacade").doesNotContain("journal");
        assertThat(s.split("tenant_id = \\?", -1).length - 1).isGreaterThanOrEqualTo(10);
        assertThat(method(STM, "public UUID create(")).contains("insurerService.findActive(").contains("InsBrokRules.requireStatement(");
    }

    @Test
    void statementWritesNeedManageOrAdmin() throws IOException {
        String c = src("api/InsBrokStatementController.java");
        int writes = 0, at = 0;
        while ((at = c.indexOf("@PostMapping", at)) > -1 || false) {
            assertThat(c.substring(at, at + 200)).contains("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')");
            writes++;
            at += 10;
        }
        int del = c.indexOf("@DeleteMapping");
        assertThat(c.substring(del, del + 160)).contains("INSURANCEBROKERAGE_MANAGE");
        assertThat(writes).isEqualTo(6);
    }

    @Test
    void theExpectedListShowsWhatWasReceived() throws IOException {
        assertThat(method("application/internal/InsBrokExpectedCommissionService.java", "public List<Map<String, Object>> list(")).contains("AS received");
    }

    @Test
    void theStatementMigrationForbidsZeroLinesAndDuplicateReferences() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1375__insbrok_statements.sql"));
        assertThat(s).contains("CHECK (amount <> 0)").contains("uq_insbrok_statement_ref").contains("lower(reference)").contains("IF NOT EXISTS");
    }

    private static final String EXP = "application/internal/InsBrokExpectedCommissionService.java";

    @Test
    void aClawbackIsCheckedAgainstWhatWasExpectedAndNeverDeleted() throws IOException {
        String add = method(EXP, "public UUID addClawback(");
        assertThat(add).contains("InsBrokRules.requireClawback(").contains("tenant_id = ?").contains("IllegalStateException");
        String w = method(EXP, "public void withdrawClawback(");
        assertThat(w).contains("'WITHDRAWN'").contains("tenant_id = ?").contains("status = 'ACTIVE'");
        assertThat(src(EXP)).doesNotContain("DELETE FROM insbrok_clawbacks");
        assertThat(src(EXP)).doesNotContain("UPDATE insbrok_clawbacks SET amount");
    }

    @Test
    void clawbacksReduceWhatIsStillOutstandingOnAStatement() throws IOException {
        String s = src(STM);
        assertThat(s.split("c.expected_id = e.id AND c.status = 'ACTIVE'", -1).length - 1).isEqualTo(2);
        assertThat(method(STM, "public List<Map<String, Object>> openExpected(")).contains("c.expected_id = e.id AND c.status = 'ACTIVE'");
        assertThat(method(EXP, "public List<Map<String, Object>> list(")).contains("clawedBack").contains("policyStatus");
    }

    @Test
    void cancellingOrLapsingDoesNotChangeInvoicesOrVoidOnLapse() throws IOException {
        String ps = src("application/internal/InsBrokPolicyService.java");
        String cancel = method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy cancel(");
        // since 0934 a cancel credits open balances only when the company switched it on, and only through the one dedicated method
        assertThat(cancel).contains("settingsService.creditOnCancel(tenantId) ? commissionInvoiceService.creditOpenBalancesForPolicy(").doesNotContain("repository.save(invoice");
        assertThat(cancel.split("commissionInvoiceService", -1).length - 1).isEqualTo(1);
        assertThat(method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy markLapsed(")).doesNotContain("voidForPolicy").doesNotContain("commissionInvoiceService");
        assertThat(ps.split("voidForPolicy\\(", -1).length - 1).isEqualTo(1);
    }

    @Test
    void clawbackWritesNeedManageOrAdminAndReviewListIsReadable() throws IOException {
        String c = src("api/InsBrokAgreementController.java");
        for (String route : new String[] {"@PostMapping(\"/expected-commissions/{id}/clawbacks\")", "@DeleteMapping(\"/clawbacks/{clawbackId}\")"}) {
            int at = c.indexOf(route);
            assertThat(at).as(route).isGreaterThan(-1);
            assertThat(c.substring(at, at + 200)).contains("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')");
        }
        assertThat(method(EXP, "public List<Map<String, Object>> invoicesToReview(")).contains("tenant_id = ?").contains("'CANCELLED', 'LAPSED'");
    }

    @Test
    void theClawbackMigrationKeepsAmountsPositiveAndTenantScoped() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1376__insbrok_clawbacks.sql"));
        assertThat(s).contains("CHECK (amount > 0)").contains("tenant_id").contains("WITHDRAWN").contains("IF NOT EXISTS");
    }

    private static final String POL = "application/internal/InsBrokPolicyService.java";

    @Test
    void everyPolicyStepIsRecorded() throws IOException {
        for (String sig : new String[] {"public InsBrokPolicy createQuote(", "public InsBrokPolicy update(", "public InsBrokPolicy bind(", "public InsBrokPolicy activate(",
                "public InsBrokPolicy markLapsed(", "public InsBrokPolicy reinstate(", "public InsBrokPolicy cancel(", "public InsBrokPolicy renew("}) {
            assertThat(method(POL, sig)).as(sig).contains("history.record(");
        }
    }

    @Test
    void aPolicyEditRecordsWhatChangedWithValues() throws IOException {
        String m = method(POL, "public InsBrokPolicy update(");
        assertThat(m).contains("snapshot(policy)").contains("InsBrokRules.changeSummary(before, snapshot(saved), true)");
    }

    @Test
    void personalDetailsAreRecordedAsFieldNamesOnly() throws IOException {
        String c = method("application/internal/InsBrokClientService.java", "public InsBrokClient update(");
        assertThat(c).contains("changeSummary(before, snapshot(saved), false)");
        String i = method("application/internal/InsBrokInsurerService.java", "public InsBrokInsurer update(");
        assertThat(i).contains("snapshot(saved), false)");
    }

    @Test
    void theHistoryIsAppendOnlyAndNeverBlocksAScheduledJob() throws IOException {
        String s = src("application/internal/InsBrokHistoryService.java");
        assertThat(s).doesNotContain("UPDATE insbrok_history").doesNotContain("DELETE FROM insbrok_history");
        assertThat(s).contains("catch (IllegalStateException e)").contains("return null");
        assertThat(method("application/internal/InsBrokHistoryService.java", "public List<Map<String, Object>> list(")).contains("h.tenant_id = ?");
    }

    @Test
    void moneyAndSettingsAndCommissionRecordsAreRecorded() throws IOException {
        assertThat(method("application/internal/InsBrokCommissionInvoiceService.java", "public InsBrokCommissionInvoice recordPayment(TenantId tenantId, UUID id, BigDecimal amount, UUID recordedBy, UUID bankAccountId)")).contains("history.record(");
        assertThat(method("application/internal/InsBrokCommissionInvoiceService.java", "public InsBrokCommissionInvoice issueForPolicy(")).contains("history.record(");
        assertThat(method("application/internal/InsBrokSettingsService.java", "public void update(")).contains("history.record(");
        assertThat(src("application/internal/InsBrokCommissionAgreementService.java").split("history.record\\(", -1).length - 1).isEqualTo(2);
        assertThat(src("application/internal/InsBrokExpectedCommissionService.java").split("history.record\\(", -1).length - 1).isEqualTo(2);
        assertThat(src(STM).split("history.record\\(", -1).length - 1).isEqualTo(3);
    }

    @Test
    void onlyManagersMayReadTheHistory() throws IOException {
        String c = src("api/InsBrokHistoryController.java");
        int at = c.indexOf("@GetMapping");
        assertThat(c.substring(at, at + 140)).contains("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')");
        assertThat(c.contains("INSURANCEBROKERAGE_READ'")).isFalse();
    }

    @Test
    void theHistoryMigrationIsPerTenantAndIndexed() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1377__insbrok_history.sql"));
        assertThat(s).contains("tenant_id").contains("idx_insbrok_history_entity").contains("IF NOT EXISTS");
    }

    @Test
    void invoiceNumbersCountPerCompanyNotPerClient() throws IOException {
        String g = src("application/internal/InsBrokNumberGenerator.java");
        assertThat(g).contains("nextCommissionInvoiceNumber(TenantId tenantId)").contains("\"IB_INV\"");
        assertThat(g.contains("clientId")).isFalse();
        assertThat(method("application/internal/InsBrokCommissionInvoiceService.java", "public InsBrokCommissionInvoice issueForPolicy("))
                .contains("nextCommissionInvoiceNumber(tenantId)");
    }

    @Test
    void theNumberingMigrationOnlyRaisesTheCompanySequence() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1378__insbrok_invoice_numbering.sql"));
        assertThat(s).contains("'IB_INV'").contains("GREATEST(").contains("GROUP BY tenant_id").contains("ON CONFLICT (tenant_id, sequence_name)");
        assertThat(s.contains("UPDATE insbrok_commission_invoices")).isFalse();
    }

    @Test
    void adviserAccessIsOffByDefaultAndMigrationOnlyAddsColumns() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1379__insbrok_adviser_access.sql"));
        assertThat(s).contains("adviser_user_id UUID").contains("adviser_scope_on BOOLEAN NOT NULL DEFAULT FALSE");
        assertThat(s.contains("UPDATE ")).isFalse();
        assertThat(s.contains("DROP ")).isFalse();
    }

    @Test
    void everySingleRecordReadGoesThroughTheAccessCheck() throws IOException {
        assertThat(method("application/internal/InsBrokPolicyService.java", "private InsBrokPolicy findActive(")).contains("access.requireClient(");
        assertThat(method("application/internal/InsBrokCommissionInvoiceService.java", "private InsBrokCommissionInvoice findActive(")).contains("access.requireClient(");
        assertThat(method("application/internal/InsBrokPolicyService.java", "public Page<InsBrokPolicy> listForClient(")).contains("access.requireClient(");
        assertThat(method("application/internal/InsBrokCommissionInvoiceService.java", "public Page<InsBrokCommissionInvoice> listForClient(")).contains("access.requireClient(");
        assertThat(method("application/internal/InsBrokPolicyService.java", "private void requireOwnClientAndInsurer(")).contains("access.requireClient(");
        for (String m : new String[]{"public InsBrokClient get(", "public InsBrokClient update(", "public InsBrokClient deactivate(", "public InsBrokClient reactivate("}) {
            assertThat(method("application/internal/InsBrokClientService.java", m)).contains("access.requireClient(");
        }
    }

    @Test
    void listsSwitchToTheAdviserQueryWhenRestricted() throws IOException {
        assertThat(method("application/internal/InsBrokClientService.java", "public Page<InsBrokClient> list(")).contains("access.scope(tenantId)").contains("findAllActiveInScope(");
        assertThat(method("application/internal/InsBrokClientService.java", "public List<InsBrokClient> listAll(")).contains("access.scope(tenantId)").contains("findAllActiveListInScope(");
        assertThat(method("application/internal/InsBrokPolicyService.java", "public Page<InsBrokPolicy> search(")).contains("access.scope(tenantId)").contains("searchInScope(");
        assertThat(method("application/internal/InsBrokCommissionInvoiceService.java", "public Page<InsBrokCommissionInvoice> listAll(")).contains("access.scope(tenantId)").contains("findAllInScope(");
    }

    @Test
    void accessServiceUnlimitsAdminsAndSwitchOffAndRefusesWithNotFound() throws IOException {
        String a = src("application/internal/InsBrokAccessService.java");
        assertThat(method("application/internal/InsBrokAccessService.java", "public ClientScope scope(")).contains("if (user == null || seesEverything()) return new ClientScope(null, null)")
                .contains("scopeOn(tenantId) ? user : null").contains("if (branchScopeOn(tenantId))").contains("InsBrokRules.NO_BRANCH");
        assertThat(method("application/internal/InsBrokAccessService.java", "public static boolean seesEverything(")).contains("has(\"INSURANCEBROKERAGE_ADMIN\") || has(\"INSURANCEBROKERAGE_VIEW_ALL\")");
        assertThat(a).contains("ResourceNotFoundException(\"InsBrokClient\"").contains("InsBrokRules.withinScope(").contains("adviser_scope_on").contains("branch_scope_on");
    }

    @Test
    void adviserIsSetByAdminsOnlyChecksTheUserBelongsToTheCompanyAndIsRecorded() throws IOException {
        String c = src("api/InsBrokClientController.java");
        int at = c.indexOf("@PutMapping(\"/{id}/adviser\")");
        assertThat(at).isGreaterThan(0);
        assertThat(c.substring(at, at + 200)).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')");
        String m = method("application/internal/InsBrokClientService.java", "public InsBrokClient assignAdviser(");
        assertThat(m).contains("tenant_id = ?").contains("history.record(").contains("ADVISER_CHANGED");
        assertThat(method("application/internal/InsBrokClientService.java", "public InsBrokClient create(")).contains("assignAdviser(InsBrokAccessService.currentUser())");
    }

    @Test
    void adviserSwitchIsSavedAndRecordedWithTheOtherSettings() throws IOException {
        String m = method("application/internal/InsBrokSettingsService.java", "public void update(");
        assertThat(m).contains("adviser_scope_on").contains("\"adviser access\"");
        assertThat(src("dto/InsBrokSettingsRequest.java")).contains("Boolean adviserScopeOn");
    }

    @Test
    void expectedCommissionAndClawbacksFollowTheClientAccess() throws IOException {
        String f = "application/internal/InsBrokExpectedCommissionService.java";
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("access.clientScope(tenantId, \"c\", scopeArgs)").contains("AND p.client_id IN (SELECT c.id FROM insbrok_clients c WHERE c.tenant_id = ? \" + scope");
        assertThat(src(f).contains("CLIENT_SCOPE_POLICY") || src(f).contains("restrictedTo(")).isFalse();
        for (String m : new String[]{"public UUID addClawback(", "public List<Map<String, Object>> clawbacks("}) {
            assertThat(method(f, m)).contains("requireVisible(");
        }
        assertThat(method(f, "public void withdrawClawback(")).contains("requireVisible(");
        assertThat(method(f, "private void requireVisible(")).contains("access.requireClient(");
        String review = method(f, "public List<Map<String, Object>> invoicesToReview(");
        assertThat(review).contains("access.clientScope(tenantId, \"c\", scopeArgs)").contains("i.client_id IN (SELECT c.id FROM insbrok_clients c WHERE c.tenant_id = ? \" + scope");
    }

    @Test
    void statementsAreForAdminsOnlyWhileAdviserAccessIsOn() throws IOException {
        String f = "application/internal/InsBrokStatementService.java";
        for (String m : new String[]{"public List<Map<String, Object>> list(", "public UUID create(", "public Map<String, Object> detail(",
                "public List<Map<String, Object>> openExpected(", "public UUID addLine(", "public void deleteLine(", "public void match(",
                "public void unmatch(", "public void close("}) {
            assertThat(method(f, m)).contains("access.requireUnrestricted(tenantId)");
        }
        String a = method("application/internal/InsBrokAccessService.java", "public void requireUnrestricted(");
        assertThat(a).contains("scope(tenantId).limited()").contains("AccessDeniedException");
    }

    @Test
    void expiryReminderUsesStagesNamesTheClientAndAddsTheAdviser() throws IOException {
        String f = "application/internal/InsBrokNotificationScheduler.java";
        String send = method(f, "private void sendExpiringReminders(");
        assertThat(send).contains("InsBrokRules.dueReminderStage(").contains("markExpiryReminderSent(stage)").contains("if (stage == null) continue;");
        String n = src(f);
        assertThat(n).contains("clientLabel(client)");
        assertThat(n.contains("for client \" + policy.getClientId()")).isFalse();
        String rec = method(f, "private List<Recipient> recipientsFor(");
        assertThat(rec).contains("resolveTenantAdmins(").contains("client.getAdviserUserId()").contains("tenant_id = ?").contains("status = 'ACTIVE'");
        assertThat(method(f, "private void notifyExpired(")).contains("recipientsFor(");
        assertThat(method(f, "private static String clientLabel(")).contains("\"a client\"");
    }

    @Test
    void reminderStageMigrationBackfillsAlreadyRemindedPoliciesOnly() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1380__insbrok_expiry_reminder_stage.sql"));
        assertThat(s).contains("expiry_reminder_stage INTEGER").contains("expiry_reminder_sent_at IS NOT NULL AND expiry_reminder_stage IS NULL");
        assertThat(s.contains("DROP ")).isFalse();
        assertThat(src("domain/model/InsBrokPolicy.java")).contains("this.expiryReminderStage = null");
        assertThat(src("domain/repository/InsBrokPolicyRepository.java")).contains("p.expiryReminderStage > 7");
    }

    @Test
    void aPaymentWithABankAccountIsPostedOnceAndARepeatIsRefused() throws IOException {
        String f = "application/internal/InsBrokCommissionInvoiceService.java";
        String m = method(f, "public InsBrokCommissionInvoice recordPayment(TenantId tenantId, UUID id, BigDecimal amount, UUID recordedBy, UUID bankAccountId)");
        assertThat(m).contains("InsBrokRules.DUPLICATE_WINDOW_MINUTES").contains("InsBrokRules.DUPLICATE_PAYMENT").contains("amount = ?");
        assertThat(m).contains("resolveBankAccountGL(").contains(".orElseThrow(").contains("if (bankGl != null) postPaymentJournal(");
        assertThat(m.indexOf("DUPLICATE_PAYMENT") < m.indexOf("invoice.recordPayment(amount)")).isTrue();
        assertThat(m.indexOf("resolveBankAccountGL(") < m.indexOf("invoice.recordPayment(amount)")).isTrue();
        String j = method(f, "private void postPaymentJournal(");
        assertThat(j).contains("PostingKeys.of(\"insurancebrokerage\", \"commission-payment\", paymentId)").contains("postOnceOrRecord(")
                .contains("recordUnexpectedPostingFailure(").contains("AR_ACCOUNT_CODE");
        assertThat(j).contains("bankGl, memo, amount, null").contains("arAccountId, memo, null, amount");
        assertThat(src("dto/RecordCommissionInvoicePaymentRequest.java")).contains("UUID bankAccountId");
        assertThat(src("api/InsBrokCommissionInvoiceController.java")).contains("req.bankAccountId()").contains("/commission-invoice-bank-accounts");
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1381__insbrok_payment_bank_account.sql"));
        assertThat(mig).contains("bank_account_id UUID");
        assertThat(mig.contains("DROP ")).isFalse();
    }

    @Test
    void aZeroPremiumPolicyActivatesWithoutAnInvoiceOrExpectedCommission() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "private void issueCommission(");
        assertThat(m).contains("!InsBrokRules.hasPremium(policy.getPremiumAmount())").contains("NO_INVOICE").contains("return;");
        assertThat(m.indexOf("return;") < m.indexOf("expectedCommissionService.recordForPolicy(")).isTrue();
    }

    @Test
    void peopleAndGroupsFollowTheClientAccessAndKeepNoIdentityNumber() throws IOException {
        String f = "application/internal/InsBrokRelationshipService.java";
        for (String m : new String[]{"public List<Map<String, Object>> contacts(", "public UUID addContact(", "public void updateContact(", "public void endContact(",
                "public List<Map<String, Object>> groupsForClient(", "public UUID createGroup(", "public void addMember(", "public void removeMember("}) {
            assertThat(method(f, m)).contains("access.requireClient(");
        }
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1382__insbrok_client_relationships.sql"));
        assertThat(mig.toLowerCase().contains("id_number")).isFalse();
        assertThat(mig.toLowerCase().contains("passport")).isFalse();
        assertThat(mig.contains("DROP ")).isFalse();
        assertThat(src(f).toLowerCase().contains("idnumber")).isFalse();
    }

    @Test
    void everyPeopleQueryIsPerCompanyAndChangesAreRecorded() throws IOException {
        String f = src("application/internal/InsBrokRelationshipService.java");
        assertThat(method("application/internal/InsBrokRelationshipService.java", "public List<Map<String, Object>> contacts(")).contains("WHERE tenant_id = ?");
        assertThat(method("application/internal/InsBrokRelationshipService.java", "private UUID clientOf(")).contains("tenant_id = ?");
        for (String h : new String[]{"PERSON_ADDED", "PERSON_CHANGED", "PERSON_ENDED", "GROUP_STARTED", "GROUP_JOINED", "GROUP_LEFT"}) assertThat(f).contains("\"" + h + "\"");
        assertThat(method("application/internal/InsBrokRelationshipService.java", "public void endContact(")).contains("ended_on = ?").contains("is_primary = FALSE");
        assertThat(f.contains("DELETE FROM insbrok_client_contacts")).isFalse();
        // the history never carries a person's name
        assertThat(f.contains("history.record(tenantId, \"CLIENT\", clientId, \"PERSON_ADDED\", \"Person added (\" + role + \")\")")).isTrue();
    }

    @Test
    void onePrimaryPersonAndNoDuplicateGroupMembersAndEmptyGroupsGo() throws IOException {
        String f = "application/internal/InsBrokRelationshipService.java";
        assertThat(method(f, "public UUID addContact(")).contains("SET is_primary = FALSE");
        assertThat(method(f, "public void updateContact(")).contains("SET is_primary = FALSE").contains("id <> ?");
        assertThat(method(f, "public void addMember(")).contains("if (already != null && already > 0) throw").contains("already in this group");
        assertThat(method(f, "public void removeMember(")).contains("NOT EXISTS");
        assertThat(method(f, "public List<Map<String, Object>> groupsForClient(")).contains("access.clientScope(tenantId, \"c\", scopeArgs)").contains("OR (TRUE\" + scope + \")) ");
    }

    @Test
    void relationshipEndpointsAreReadForAllAndWriteForManagers() throws IOException {
        String c = src("api/InsBrokRelationshipController.java");
        assertThat(count(c, "@PostMapping") + count(c, "@PutMapping") + count(c, "@DeleteMapping")).isEqualTo(6);
        assertThat(count(c, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(6);
        assertThat(count(c, "@GetMapping")).isEqualTo(2);
        assertThat(count(c, "hasAnyAuthority('INSURANCEBROKERAGE_READ'")).isEqualTo(2);
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length())) n++;
        return n;
    }

    @Test
    void onboardingNeverPrefillsAChecklistAndKeepsDecisionsAppendOnly() throws IOException {
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1383__insbrok_onboarding.sql"));
        assertThat(mig.contains("INSERT INTO")).isFalse();                // nothing pre-filled
        assertThat(mig.contains("DROP ")).isFalse();
        String s = src("application/internal/InsBrokOnboardingService.java");
        assertThat(s.contains("UPDATE insbrok_onboarding_decisions")).isFalse();
        assertThat(s.contains("DELETE FROM insbrok_onboarding_decisions")).isFalse();
        assertThat(method("application/internal/InsBrokOnboardingService.java", "public void decide(")).contains("INSERT INTO insbrok_onboarding_decisions");
    }

    @Test
    void onboardingFollowsClientAccessAndTheAdminGates() throws IOException {
        String f = "application/internal/InsBrokOnboardingService.java";
        for (String m : new String[]{"public Map<String, Object> forClient(", "public int start(", "public UUID addItem(", "public void changeStatus(", "public void decide("}) {
            assertThat(method(f, m)).contains("access.requireClient(");
        }
        assertThat(method(f, "public void decide(")).contains("InsBrokAccessService.requireAdmin(");
        String c = method(f, "public void changeStatus(");
        assertThat(c).contains("InsBrokRules.itemChangeNeedsAdmin(from, status)").contains("InsBrokAccessService.requireAdmin(");
        assertThat(c.indexOf("requireItemChange(") < c.indexOf("requireAdmin(")).isTrue();
        String ctl = src("api/InsBrokOnboardingController.java");
        for (String r : new String[]{"@PostMapping(\"/onboarding-templates\")", "@PostMapping(\"/onboarding-templates/{id}/retire\")", "@PostMapping(\"/clients/{clientId}/onboarding/decision\")"}) {
            int at = ctl.indexOf(r);
            assertThat(at).isGreaterThan(0);
            assertThat(ctl.substring(at, at + 120)).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')");
        }
    }

    @Test
    void onboardingStartsOnlyFromCompanyItemsAndOnlyOnce() throws IOException {
        String m = method("application/internal/InsBrokOnboardingService.java", "public int start(");
        assertThat(m).contains("already started").contains("No checklist items are set up").contains("client_type = ?").contains("AND active");
        assertThat(method("application/internal/InsBrokOnboardingService.java", "public List<Map<String, Object>> templates(")).contains("tenant_id = ?").contains("AND active");
    }

    @Test
    void onboardingNeverBlocksAPolicyAndHoldsNoIdentityNumber() throws IOException {
        for (String f : new String[]{"application/internal/InsBrokPolicyService.java", "application/internal/InsBrokClientService.java"}) {
            assertThat(src(f).contains("Onboarding")).isFalse();
        }
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1383__insbrok_onboarding.sql")).toLowerCase();
        assertThat(mig.contains("id_number")).isFalse();
        assertThat(mig.contains("passport")).isFalse();
        assertThat(src("application/internal/InsBrokOnboardingService.java").contains("history.record(tenantId, \"CLIENT\", clientId, \"ONBOARDING_ITEM\", rows.get(0).get(\"item_name\")")).isTrue();
    }

    @Test
    void aVerificationIsStampedAndClearedWhenTakenBackAndEveryStepIsRecorded() throws IOException {
        String f = "application/internal/InsBrokOnboardingService.java";
        String c = method(f, "public void changeStatus(");
        assertThat(c).contains("verified_on = CASE WHEN ? = 'VERIFIED' THEN ? ELSE NULL END").contains("verified_by = CASE WHEN ? = 'VERIFIED' THEN ? ELSE NULL END")
                .contains("received_on = CASE WHEN ? = 'RECEIVED' THEN ? ELSE received_on END").contains("history.record(");
        assertThat(method(f, "public void decide(")).contains("\"ONBOARDING_DECISION\"");
        assertThat(method(f, "public int start(")).contains("\"ONBOARDING_STARTED\"");
        assertThat(method(f, "public UUID addItem(")).contains("\"ONBOARDING_ITEM_ADDED\"").contains("Start onboarding first");
        assertThat(method(f, "public void retireTemplate(")).contains("ITEM_RETIRED");
    }

    @Test
    void stagesSegmentsAndNotesNeverPrefillAndNotesAreOnlyAdded() throws IOException {
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1384__insbrok_client_labels_and_comms.sql"));
        assertThat(mig.toUpperCase().contains("INSERT INTO")).isFalse();
        String f = "application/internal/InsBrokClientProfileService.java";
        String s = src(f);
        assertThat(s.contains("UPDATE insbrok_client_comms SET summary")).isFalse();
        assertThat(s.contains("DELETE FROM insbrok_client_comms")).isFalse();
        assertThat(method(f, "public void followUpDone(")).contains("SET follow_up_done = TRUE").contains("access.requireClient(");
        assertThat(method(f, "public UUID addComm(")).contains("InsBrokRules.requireComm(").contains("access.requireClient(");
    }

    @Test
    void theHistoryKeepsTheChannelButNeverTheNoteText() throws IOException {
        String f = "application/internal/InsBrokClientProfileService.java";
        String m = method(f, "public UUID addComm(");
        assertThat(m).contains("\"CONTACT_NOTED\"");
        int h = m.indexOf("history.record(");
        assertThat(h > 0).isTrue();
        assertThat(m.substring(h).contains("summary")).isFalse();
    }

    @Test
    void everyClientLevelStepFollowsClientAccessAndSetupIsAdminOnly() throws IOException {
        String f = "application/internal/InsBrokClientProfileService.java";
        for (String sig : new String[]{"public Map<String, Object> profile(", "public void setStage(", "public void addSegment(", "public void removeSegment(", "public List<Map<String, Object>> comms(", "public UUID addComm("}) {
            assertThat(method(f, sig)).contains("access.requireClient(");
        }
        assertThat(method(f, "public void setStage(")).contains("requireActiveLabel(tenantId, labelId, \"STAGE\")");
        assertThat(method(f, "public void addSegment(")).contains("requireActiveLabel(tenantId, labelId, \"SEGMENT\")");
        String ctl = src("api/InsBrokClientProfileController.java");
        for (String r : new String[]{"@PostMapping(\"/client-labels\")", "@PostMapping(\"/client-labels/{id}/retire\")"}) {
            int i = ctl.indexOf(r);
            assertThat(i > 0).isTrue();
            assertThat(ctl.substring(i, i + 120)).contains("INSURANCEBROKERAGE_ADMIN").doesNotContain("MANAGE");
        }
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
    }

    @Test
    void stagesAndNotesNeverBlockAPolicyOrAnInvoice() throws IOException {
        for (String f : new String[]{"application/internal/InsBrokPolicyService.java", "application/internal/InsBrokClientService.java", "application/internal/InsBrokCommissionInvoiceService.java"}) {
            assertThat(src(f).contains("stage_label_id")).isFalse();
            assertThat(src(f).contains("insbrok_client_comms")).isFalse();
        }
    }

    @Test
    void renewalOutcomesAreOnlyAddedAndOnceForEachExpiryDate() throws IOException {
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1385__insbrok_renewals.sql"));
        assertThat(mig).contains("UNIQUE (policy_id, expiry_date)").contains("renewal_lookahead_days INTEGER NOT NULL DEFAULT 90");
        String f = "application/internal/InsBrokRenewalService.java";
        String s = src(f);
        assertThat(s.contains("UPDATE insbrok_renewal_outcomes")).isFalse();
        assertThat(s.contains("DELETE FROM insbrok_renewal_outcomes")).isFalse();
        String m = method(f, "public UUID recordOutcome(");
        assertThat(m).contains("access.requireClient(").contains("InsBrokRules.requireRenewalOutcome(").contains("if (already != null && already > 0) throw");
        assertThat(m).contains("\"ACTIVE\".equals(status) || \"EXPIRED\".equals(status)");
    }

    @Test
    void recordingAnOutcomeChangesNoPolicyAndTheHistoryKeepsNoNote() throws IOException {
        String f = "application/internal/InsBrokRenewalService.java";
        String s = src(f);
        assertThat(s.contains("UPDATE insbrok_policies")).isFalse();
        assertThat(s.contains("InsBrokCommissionInvoiceService")).isFalse();
        assertThat(s.contains("AccountingFacade")).isFalse();
        String m = method(f, "public UUID recordOutcome(");
        int h = m.indexOf("history.record(");
        assertThat(h > 0).isTrue();
        assertThat(m.substring(h)).contains("\"RENEWAL_OUTCOME\"").doesNotContain("note");
    }

    @Test
    void theRenewalListUsesTheLookaheadAdviserAccessAndOnlyOpenWorkWhenAsked() throws IOException {
        String f = "application/internal/InsBrokRenewalService.java";
        String m = method(f, "public List<Map<String, Object>> list(");
        assertThat(m).contains("access.clientScope(tenantId, \"c\", args)").contains("+ scope").contains("lookaheadDays(tenantId)")
                .contains("RENEWAL_GRACE_DAYS").contains("AND o.id IS NULL").contains("p.status IN ('ACTIVE','EXPIRED')");
        assertThat(m.indexOf("RENEWAL_GRACE_DAYS") < m.indexOf("access.clientScope(")).isTrue();
        assertThat(m.indexOf("access.clientScope(") < m.indexOf("jdbc.queryForList(sql, args.toArray())")).isTrue();
        assertThat(method(f, "public void setLookaheadDays(")).contains("InsBrokRules.requireLookahead(days)");
        String ctl = src("api/InsBrokRenewalController.java");
        int i = ctl.indexOf("@PutMapping(\"/renewal-settings\")");
        assertThat(i > 0).isTrue();
        assertThat(ctl.substring(i, i + 120)).contains("INSURANCEBROKERAGE_ADMIN").doesNotContain("MANAGE");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
    }

    @Test
    void winningALeadCreatesOnlyAClientFromNameAndContactDetails() throws IOException {
        String f = "application/internal/InsBrokLeadService.java";
        String m = method(f, "public UUID markWon(");
        assertThat(m).contains("clients.create(").contains("InsBrokRules.requireOpenLead(").contains("SET status = 'WON'").contains("converted_client_id = ?").contains("client.getId(), tenantId.getValue(), id");
        assertThat(m).doesNotContain("notes").doesNotContain("expected_premium");
        String s = src(f);
        assertThat(s.contains("InsBrokPolicyService")).isFalse();
        assertThat(s.contains("InsBrokCommissionInvoiceService")).isFalse();
        assertThat(s.contains("AccountingFacade")).isFalse();
        assertThat(s.contains("DELETE FROM insbrok_leads")).isFalse();
    }

    @Test
    void leadsFollowTheOwnerScopeAndTheHistoryKeepsNoPersonalText() throws IOException {
        String f = "application/internal/InsBrokLeadService.java";
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("access.leadScope(tenantId, \"l\", args)").doesNotContain("restrictedTo(");
        String r = method(f, "private Map<String, Object> require(");
        assertThat(r).contains("access.requireLeadOwner(tenantId, (UUID) rows.get(0).get(\"owner_user_id\"), id)").doesNotContain("restrictedTo(");
        for (String sig : new String[]{"public void update(", "public void setStage(", "public void markLost(", "public UUID markWon("}) {
            assertThat(method(f, sig)).contains("require(tenantId, id)").contains("InsBrokRules.requireOpenLead(");
        }
        assertThat(method(f, "public void markLost(")).contains("InsBrokRules.requireLostReason(").doesNotContain("\"Lead lost: ");
        String m = method(f, "public void markLost(");
        assertThat(m.substring(m.indexOf("history.record(")).contains("reason")).isFalse();
        String c = method(f, "public UUID create(");
        assertThat(c).contains("InsBrokRules.requireLead(");
        assertThat(c.substring(c.indexOf("history.record(")).contains("name")).isFalse();
        assertThat(method(f, "public void setStage(")).contains("kind = 'LEAD_STAGE' AND active");
        assertThat(Files.readString(Path.of("src/main/resources/db/migration/V1386__insbrok_leads.sql")).toUpperCase().contains("INSERT INTO")).isFalse();
        String ctl = src("api/InsBrokLeadController.java");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
    }

    @Test
    void endorsementsChangeNothingOnThePolicyAndAreNeverDeleted() throws IOException {
        String f = "application/internal/InsBrokEndorsementService.java";
        String s = src(f);
        assertThat(s.contains("UPDATE insbrok_policies")).isFalse();
        assertThat(s.contains("InsBrokCommissionInvoiceService")).isFalse();
        assertThat(s.contains("InsBrokPolicyService")).isFalse();
        assertThat(s.contains("AccountingFacade")).isFalse();
        assertThat(s.contains("DELETE FROM insbrok_endorsements")).isFalse();
        for (String other : new String[]{"InsBrokPolicyService.java", "InsBrokCommissionInvoiceService.java", "InsBrokExpectedCommissionService.java"}) {
            assertThat(src("application/internal/" + other).contains("insbrok_endorsements")).isFalse();
        }
    }

    @Test
    void endorsementsAreEditedOnlyWhileRequestedAndMoveOnlyByTheRules() throws IOException {
        String f = "application/internal/InsBrokEndorsementService.java";
        String u = method(f, "public void update(");
        assertThat(u).contains("if (!\"REQUESTED\".equals(String.valueOf(e.get(\"status\")))) throw new IllegalStateException").contains("AND status = 'REQUESTED'").contains("InsBrokRules.requireEndorsement(");
        String m = method(f, "public void move(");
        assertThat(m).contains("InsBrokRules.requireEndorsementMove(from, status, insurerReference, reason)").contains("AND status = ?");
        String c = method(f, "public UUID create(");
        assertThat(c).contains("InsBrokRules.requireEndorsement(").contains("access.requireClient(tenantId, clientId)").contains("\"ACTIVE\".equals(status) || \"BOUND\".equals(status)");
    }

    @Test
    void endorsementsFollowAdviserAccessAndTheHistoryKeepsNoText() throws IOException {
        String f = "application/internal/InsBrokEndorsementService.java";
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("access.clientScope(tenantId, \"c\", args)").doesNotContain("restrictedTo(");
        assertThat(method(f, "public List<Map<String, Object>> policyOptions(")).contains("access.clientScope(tenantId, \"c\", args)").doesNotContain("restrictedTo(").contains("p.status IN ('ACTIVE','BOUND')");
        assertThat(method(f, "private Map<String, Object> require(")).contains("access.requireClient(tenantId, (UUID) rows.get(0).get(\"client_id\"))");
        for (String sig : new String[]{"public UUID create(", "public void update(", "public void move("}) {
            String m = method(f, sig);
            String tail = m.substring(m.indexOf("history.record("));
            tail = tail.substring(0, tail.indexOf(");"));
            assertThat(tail.contains("description")).isFalse();
            assertThat(tail.contains("reason")).isFalse();
            assertThat(tail.contains("insurerReference")).isFalse();
        }
        assertThat(Files.readString(Path.of("src/main/resources/db/migration/V1387__insbrok_endorsements.sql")).toUpperCase().contains("INSERT INTO")).isFalse();
        String ctl = src("api/InsBrokEndorsementController.java");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(4);
    }

    @Test
    void claimsAreOnlyANoteAndPostNothing() throws IOException {
        String f = "application/internal/InsBrokClaimService.java";
        String s = src(f);
        for (String banned : new String[]{"UPDATE insbrok_policies", "InsBrokCommissionInvoiceService", "InsBrokPolicyService", "AccountingFacade", "insbrok_expected_commission", "DELETE FROM insbrok_claims"}) {
            assertThat(s.contains(banned)).as(banned).isFalse();
        }
        for (String other : new String[]{"InsBrokPolicyService.java", "InsBrokCommissionInvoiceService.java", "InsBrokExpectedCommissionService.java"}) {
            assertThat(src("application/internal/" + other).contains("insbrok_claims")).isFalse();
        }
        assertThat(Files.readString(Path.of("src/main/resources/db/migration/V1388__insbrok_claims.sql")).toUpperCase().contains("INSERT INTO")).isFalse();
    }

    @Test
    void claimsAreEditedOnlyWhileReportedAndMoveOnlyByTheRules() throws IOException {
        String f = "application/internal/InsBrokClaimService.java";
        String u = method(f, "public void update(");
        assertThat(u).contains("if (!\"REPORTED\".equals(String.valueOf(k.get(\"status\")))) throw new IllegalStateException").contains("AND status = 'REPORTED'").contains("InsBrokRules.requireClaim(");
        String m = method(f, "public void move(");
        assertThat(m).contains("InsBrokRules.requireClaimMove(from, status, insurerReference, amountSettled, note)").contains("AND status = ?").contains("WHEN ? = 'SETTLED' THEN ?");
        String c = method(f, "public UUID create(");
        assertThat(c).contains("InsBrokRules.requireClaim(").contains("access.requireClient(tenantId, clientId)").contains("\"QUOTE\".equals(");
    }

    @Test
    void claimsFollowAdviserAccessAndTheHistoryKeepsNoPersonalText() throws IOException {
        String f = "application/internal/InsBrokClaimService.java";
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("access.clientScope(tenantId, \"c\", args)").doesNotContain("restrictedTo(");
        assertThat(method(f, "public List<Map<String, Object>> policyOptions(")).contains("access.clientScope(tenantId, \"c\", args)").doesNotContain("restrictedTo(").contains("p.status <> 'QUOTE'");
        assertThat(method(f, "private Map<String, Object> require(")).contains("access.requireClient(tenantId, (UUID) rows.get(0).get(\"client_id\"))");
        for (String sig : new String[]{"public UUID create(", "public void update(", "public void move("}) {
            String m = method(f, sig);
            String tail = m.substring(m.indexOf("history.record("));
            tail = tail.substring(0, tail.indexOf(");"));
            for (String banned : new String[]{"description", "note", "insurerReference", "amount"}) assertThat(tail.contains(banned)).as(sig + " " + banned).isFalse();
        }
        String ctl = src("api/InsBrokClaimController.java");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(4);
    }

    @Test
    void complaintsAreOnlyARecordAndNeverDeleted() throws IOException {
        String f = "application/internal/InsBrokComplaintService.java";
        String s = src(f);
        for (String banned : new String[]{"UPDATE insbrok_policies", "InsBrokCommissionInvoiceService", "InsBrokPolicyService", "AccountingFacade", "DELETE FROM insbrok_complaints", "deadline"}) {
            assertThat(s.contains(banned)).as(banned).isFalse();
        }
        for (String other : new String[]{"InsBrokPolicyService.java", "InsBrokClientService.java", "InsBrokCommissionInvoiceService.java"}) {
            assertThat(src("application/internal/" + other).contains("insbrok_complaints")).isFalse();
        }
        assertThat(Files.readString(Path.of("src/main/resources/db/migration/V1389__insbrok_complaints.sql")).toUpperCase().contains("INSERT INTO")).isFalse();
    }

    @Test
    void complaintsAreEditedOnlyWhileReceivedAndMoveOnlyByTheRules() throws IOException {
        String f = "application/internal/InsBrokComplaintService.java";
        String u = method(f, "public void update(");
        assertThat(u).contains("if (!\"RECEIVED\".equals(String.valueOf(k.get(\"status\")))) throw new IllegalStateException").contains("AND status = 'RECEIVED'").contains("InsBrokRules.requireComplaint(");
        String m = method(f, "public void move(");
        assertThat(m).contains("InsBrokRules.requireComplaintMove(from, status, note)").contains("AND status = ?").contains("WHEN ? = 'RESOLVED' THEN CURRENT_DATE").contains("WHEN ? = 'CLOSED' THEN CURRENT_DATE");
        String h = method(f, "public void setHandler(");
        assertThat(h).contains("if (\"CLOSED\".equals(String.valueOf(k.get(\"status\")))) throw new IllegalStateException").contains("FROM users WHERE id = ? AND tenant_id = ?").contains("if (n == null || n == 0) throw new IllegalArgumentException(\"Choose a person from your company\")");
        assertThat(method(f, "public UUID create(")).contains("InsBrokRules.requireComplaint(").contains("access.requireClient(tenantId, clientId)");
    }

    @Test
    void complaintsFollowAdviserAccessAndTheHistoryKeepsNoPersonalText() throws IOException {
        String f = "application/internal/InsBrokComplaintService.java";
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("access.clientScope(tenantId, \"c\", args)").doesNotContain("restrictedTo(").contains("complaintDaysOpen(");
        assertThat(method(f, "private Map<String, Object> require(")).contains("access.requireClient(tenantId, (UUID) rows.get(0).get(\"client_id\"))");
        for (String sig : new String[]{"public UUID create(", "public void update(", "public void setHandler(", "public void move("}) {
            String m = method(f, sig);
            String tail = m.substring(m.indexOf("history.record("));
            tail = tail.substring(0, tail.indexOf(");"));
            for (String banned : new String[]{"subject", "details", "note"}) assertThat(tail.contains(banned)).as(sig + " " + banned).isFalse();
        }
        String ctl = src("api/InsBrokComplaintController.java");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(4);
    }

    @Test
    void feesAreOnlyARecordAndNeverDeleted() throws IOException {
        String s = src("application/internal/InsBrokFeeService.java");
        for (String banned : new String[]{"UPDATE insbrok_policies", "InsBrokCommissionInvoiceService", "InsBrokPolicyService", "AccountingFacade", "DELETE FROM insbrok_client_fees", "insbrok_expected_commission", "InsBrokNumberGenerator"}) {
            assertThat(s.contains(banned)).as(banned).isFalse();
        }
        for (String other : new String[]{"InsBrokPolicyService.java", "InsBrokClientService.java", "InsBrokCommissionInvoiceService.java", "InsBrokPaymentService.java"}) {
            java.nio.file.Path p = Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/application/internal/" + other);
            if (Files.exists(p)) assertThat(Files.readString(p).contains("insbrok_client_fees")).as(other).isFalse();
        }
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1390__insbrok_client_fees.sql")).toUpperCase();
        assertThat(sql.contains("INSERT INTO")).isFalse();
        assertThat(sql.contains("CHECK (AMOUNT > 0)")).isTrue();
    }

    @Test
    void feesAreEditedOnlyWhileChargedAndMoveOnlyByTheRules() throws IOException {
        String f = "application/internal/InsBrokFeeService.java";
        String u = method(f, "public void update(");
        assertThat(u).contains("if (!\"CHARGED\".equals(String.valueOf(f.get(\"status\")))) throw new IllegalStateException").contains("AND status = 'CHARGED'").contains("InsBrokRules.requireFee(");
        String m = method(f, "public void move(");
        assertThat(m).contains("InsBrokRules.requireFeeMove(from, status, charged, paidOn, reason, LocalDate.now())").contains("AND status = ?");
        String c = method(f, "public UUID create(");
        assertThat(c).contains("InsBrokRules.requireFee(").contains("access.requireClient(tenantId, clientId)").contains("kind = 'FEE_TYPE' AND active").contains("throw new IllegalArgumentException(\"Choose a fee type your company has set up\")")
                .contains("AND client_id = ?").contains("throw new IllegalArgumentException(\"That policy does not belong to this client\")");
        assertThat(method(f, "private Map<String, Object> require(")).contains("access.requireClient(tenantId, (UUID) rows.get(0).get(\"client_id\"))").contains("WHERE tenant_id = ? AND id = ?");
    }

    @Test
    void feesFollowAdviserAccessAndTheHistoryKeepsNoFreeText() throws IOException {
        String f = "application/internal/InsBrokFeeService.java";
        String l = method(f, "public List<Map<String, Object>> list(");
        assertThat(l).contains("access.clientScope(tenantId, \"c\", args)").doesNotContain("restrictedTo(").contains("f.tenant_id = ?");
        assertThat(method(f, "public List<Map<String, Object>> clientPolicies(")).contains("access.requireClient(tenantId, clientId)").contains("status <> 'QUOTE'");
        String s = src(f);
        int idx = 0, seen = 0;
        while ((idx = s.indexOf("history.record(", idx)) >= 0) {
            String tail = s.substring(idx, s.indexOf(");", idx));
            for (String banned : new String[]{"reference", "note", "reason", "feeTypeName", "names.get"}) assertThat(tail.contains(banned)).as(banned).isFalse();
            idx++; seen++;
        }
        assertThat(seen).isEqualTo(3);
        String ctl = src("api/InsBrokFeeController.java");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(4);
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(1);
    }

    @Test
    void branchChangesAreAdminOnlyAndNameNothingInTheHistory() throws IOException {
        String f = "application/internal/InsBrokBranchService.java";
        for (String banned : new String[]{"AccountingFacade", "InsBrokCommissionInvoiceService", "DELETE FROM insbrok_clients", "DELETE FROM users"}) assertThat(src(f).contains(banned)).as(banned).isFalse();
        String c = method(f, "public void setClientBranch(");
        assertThat(c).contains("InsBrokAccessService.requireAdmin(").contains("requireBranch(tenantId, branchLabelId)").contains("AND deleted_at IS NULL").contains("if (n == 0) throw new ResourceNotFoundException");
        String u = method(f, "public void setUserBranch(");
        assertThat(u).contains("InsBrokAccessService.requireAdmin(").contains("requireBranch(tenantId, branchLabelId)").contains("FROM users WHERE id = ? AND tenant_id = ?")
                .contains("if (n == null || n == 0) throw new IllegalArgumentException(\"Choose a person from your company\")").contains("ON CONFLICT (tenant_id, user_id)");
        assertThat(method(f, "private void requireBranch(")).contains("kind = 'BRANCH' AND active").contains("throw new IllegalArgumentException(\"Choose a branch your company has set up\")");
        String s = src(f);
        int idx = 0, seen = 0;
        while ((idx = s.indexOf("history.record(", idx)) >= 0) {
            String tail = s.substring(idx, s.indexOf(");", idx));
            for (String banned : new String[]{"name", "Name", "branchLabelId.toString"}) assertThat(tail.contains(banned)).as(banned).isFalse();
            idx++; seen++;
        }
        assertThat(seen).isEqualTo(3);
        assertThat(method(f, "public void setSwitch(")).contains("if (was != on) history.record(").contains("ON CONFLICT (tenant_id) DO UPDATE SET branch_scope_on");
        String ctl = src("api/InsBrokBranchController.java");
        assertThat(count(ctl, "hasAuthority('INSURANCEBROKERAGE_ADMIN')")).isEqualTo(count(ctl, "@Operation("));
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
        assertThat(ctl.contains("MANAGE")).isFalse();
    }

    @Test
    void branchAccessChangesNothingUntilSwitchedOnAndGrantsNoRole() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1391__insbrok_branches_and_view_all.sql"));
        assertThat(sql).contains("branch_scope_on BOOLEAN NOT NULL DEFAULT FALSE").contains("'INSURANCEBROKERAGE_VIEW_ALL'").contains("ON CONFLICT (name) DO NOTHING");
        assertThat(sql.toUpperCase().contains("ROLE_PERMISSIONS")).isFalse();
        assertThat(sql.toUpperCase().contains("UPDATE ")).isFalse();
        String a = method("application/internal/InsBrokAccessService.java", "public String clientScope(");
        assertThat(a).contains("alias).append(\".adviser_user_id = ? \")").contains("alias).append(\".branch_label_id = ? \")").contains("args.add(s.adviserId())").contains("args.add(s.branchId())");
        assertThat(method("application/internal/InsBrokAccessService.java", "public void requireClient(")).contains("if (!s.limited()) return;").contains("InsBrokRules.withinScope(");
        for (String repo : new String[]{"InsBrokClientRepository", "InsBrokPolicyRepository", "InsBrokCommissionInvoiceRepository"}) {
            String r = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/domain/repository/" + repo + ".java"));
            assertThat(r).contains("(:useAdviser = false OR c.adviserUserId = :adviserId)").contains("(:useBranch = false OR c.branchLabelId = :branchId)").doesNotContain("ForAdviser");
        }
    }

    @Test
    void everyScopedListPassesBothLimitsInTheRightOrder() throws IOException {
        String call = "s.useAdviser(), s.adviserParam(), s.useBranch(), s.branchParam()";
        assertThat(method("application/internal/InsBrokClientService.java", "public Page<InsBrokClient> list(")).contains(call + ", pageable)");
        assertThat(method("application/internal/InsBrokClientService.java", "public List<InsBrokClient> listAll(")).contains(call + ");");
        assertThat(method("application/internal/InsBrokPolicyService.java", "public Page<InsBrokPolicy> search(")).contains(call + ", status, lineOfBusiness, search, pageable)");
        assertThat(method("application/internal/InsBrokCommissionInvoiceService.java", "public Page<InsBrokCommissionInvoice> listAll(")).contains(call + ", pageable)");
        String f = "application/internal/InsBrokExpectedCommissionService.java";
        for (String m : new String[]{"public List<Map<String, Object>> list(", "public List<Map<String, Object>> invoicesToReview("}) {
            assertThat(method(f, m)).contains("if (!scope.isEmpty()) { args.add(tenantId.getValue()); args.addAll(scopeArgs); }").contains("jdbc.queryForList(sql, args.toArray())");
        }
        String list = method(f, "public List<Map<String, Object>> list(");
        assertThat(list.indexOf("args.add(insurerId)") < list.indexOf("args.addAll(scopeArgs)")).isTrue();
    }

    @Test
    void representativesAndTrainingAreOnlyARecordWithNoRegulatorChecksOrReminders() throws IOException {
        String f = "application/internal/InsBrokGovernanceService.java";
        String s = src(f);
        for (String banned : new String[]{"UPDATE insbrok_policies", "InsBrokCommissionInvoiceService", "AccountingFacade", "DELETE FROM insbrok_representatives", "DELETE FROM insbrok_training",
                "mail", "Mail", "notify", "Notification", "http", "FSCA", "FAIS"}) {
            assertThat(s.contains(banned)).as(banned).isFalse();
        }
        for (String other : new String[]{"InsBrokNotificationScheduler.java", "InsBrokPolicyService.java", "InsBrokClientService.java"}) {
            assertThat(src("application/internal/" + other).contains("insbrok_representatives")).as(other).isFalse();
            assertThat(src("application/internal/" + other).contains("insbrok_training")).as(other).isFalse();
        }
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1392__insbrok_representatives_and_training.sql"));
        assertThat(sql.toUpperCase().contains("INSERT INTO")).isFalse();
        assertThat(sql).contains("CHECK (hours > 0)").contains("expiry_window_days INT NOT NULL DEFAULT 60");
    }

    @Test
    void representativesMoveByTheRulesAndEndedOnesAreFinal() throws IOException {
        String f = "application/internal/InsBrokGovernanceService.java";
        String u = method(f, "public void update(");
        assertThat(u).contains("if (\"ENDED\".equals(String.valueOf(r.get(\"status\")))) throw new IllegalStateException").contains("AND status <> 'ENDED'").contains("InsBrokRules.requireRepresentative(").contains("requireCompanyUser(tenantId, userId)");
        String m = method(f, "public void move(");
        assertThat(m).contains("InsBrokRules.requireRepMove(from, status,").contains("AND status = ?").contains("CASE WHEN ? = 'ENDED' THEN ? ELSE end_date END");
        assertThat(method(f, "public UUID create(")).contains("InsBrokRules.requireRepresentative(").contains("requireCompanyUser(tenantId, userId)");
        assertThat(method(f, "private void requireCompanyUser(")).contains("if (userId == null) return;").contains("FROM users WHERE id = ? AND tenant_id = ?")
                .contains("if (n == null || n == 0) throw new IllegalArgumentException(\"Choose a person from your company\")");
        assertThat(method(f, "private Map<String, Object> require(")).contains("WHERE tenant_id = ? AND id = ?").contains("throw new ResourceNotFoundException");
    }

    @Test
    void trainingIsAddOnlyVoidedWithAReasonAndLeftOutOfTheHours() throws IOException {
        String f = "application/internal/InsBrokGovernanceService.java";
        String a = method(f, "public UUID addTraining(");
        assertThat(a).contains("if (\"ENDED\".equals(String.valueOf(r.get(\"status\")))) throw new IllegalStateException").contains("InsBrokRules.requireTraining(");
        String v = method(f, "public void voidTraining(");
        assertThat(v).contains("InsBrokRules.requireVoidReason(reason)").contains("AND status = 'RECORDED'").contains("if (n == 0) throw new IllegalStateException(\"That entry is already voided\")");
        assertThat(src(f).contains("UPDATE insbrok_training SET activity") || src(f).contains("UPDATE insbrok_training SET hours")).isFalse();
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("t.status = 'RECORDED'").contains("EXTRACT(YEAR FROM t.completed_on) = ?").contains("InsBrokRules.repExpiryState(");
        assertThat(method(f, "public List<Map<String, Object>> training(")).contains("require(tenantId, representativeId)");
    }

    @Test
    void theHistoryKeepsNoNamesReferencesOrReasonsAndSettingsAreAdminOnly() throws IOException {
        String f = "application/internal/InsBrokGovernanceService.java";
        String s = src(f);
        int idx = 0, seen = 0;
        while ((idx = s.indexOf("history.record(", idx)) >= 0) {
            String tail = s.substring(idx, s.indexOf(");", idx));
            for (String banned : new String[]{"name", "Name", "reference", "reason", "activity", "provider", "role"}) assertThat(tail.contains(banned)).as(banned).isFalse();
            idx++; seen++;
        }
        assertThat(seen).isEqualTo(6);
        assertThat(method(f, "public void saveSettings(")).contains("InsBrokAccessService.requireAdmin(").contains("InsBrokRules.requireExpiryWindow(days)").contains("InsBrokRules.requireYearlyHoursNote(yearlyHoursNote)").contains("ON CONFLICT (tenant_id)");
        String ctl = src("api/InsBrokGovernanceController.java");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(5);
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(3);
        int put = ctl.indexOf("@PutMapping(\"/governance-settings\")");
        assertThat(put > 0).isTrue();
        assertThat(ctl.substring(put, put + 120)).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')").doesNotContain("MANAGE");
    }

    @Test
    void quotesAreOnlyARecordAndNeverPriceOrRankAnything() throws IOException {
        for (String f : new String[]{"application/internal/InsBrokQuoteService.java", "application/internal/InsBrokProductService.java"}) {
            String s = src(f);
            for (String banned : new String[]{"AccountingFacade", "InsBrokCommissionInvoiceService", "UPDATE insbrok_policies", "DELETE FROM insbrok_quote", "DELETE FROM insbrok_products", "cheapest", "best", "rank", "score", "recommend"}) {
                assertThat(s.contains(banned)).as(f + " " + banned).isFalse();
            }
        }
        for (String other : new String[]{"InsBrokPolicyService.java", "InsBrokClientService.java", "InsBrokCommissionInvoiceService.java"}) {
            assertThat(src("application/internal/" + other).contains("insbrok_quote")).as(other).isFalse();
        }
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1393__insbrok_products_and_quotes.sql"));
        assertThat(sql.toUpperCase().contains("INSERT INTO")).isFalse();
        assertThat(sql).contains("CHECK (premium > 0)").contains("UNIQUE (tenant_id, request_id, version)");
    }

    @Test
    void quotesAreEditedOnlyWhileSubmittedOrReceivedAndMustBelongToTheInsurer() throws IOException {
        String f = "application/internal/InsBrokQuoteService.java";
        String add = method(f, "public UUID addQuote(");
        assertThat(add).contains("requireEditable(r)").contains("InsBrokRules.requireQuote(").contains("requireInsurerAndProduct(tenantId, insurerId, productId)");
        String upd = method(f, "public void updateQuote(");
        assertThat(upd).contains("requireEditable(r)").contains("InsBrokRules.requireQuote(").contains("(UUID) rows.get(0).get(\"insurer_id\")").doesNotContain("SET insurer_id");
        assertThat(method(f, "private void requireEditable(")).contains("InsBrokRules.quotesEditable(");
        String p = method(f, "private String requireInsurerAndProduct(");
        assertThat(p).contains("deleted_at IS NULL").contains("throw new IllegalArgumentException(\"Choose one of your insurers\")").contains("AND insurer_id = ? AND active")
                .contains("throw new IllegalArgumentException(\"Choose a product that insurer offers\")");
        assertThat(method(f, "private Map<String, Object> requireRequest(")).contains("access.requireClient(tenantId, (UUID) rows.get(0).get(\"client_id\"))").contains("WHERE tenant_id = ? AND id = ?");
        assertThat(method(f, "public UUID create(")).contains("access.requireClient(tenantId, clientId)").contains("deleted_at IS NULL").contains("InsBrokRules.requireQuoteRequest(");
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("access.clientScope(tenantId, \"c\", args)");
        String pf = "application/internal/InsBrokProductService.java";
        assertThat(method(pf, "public UUID create(")).contains("InsBrokRules.requireProduct(").contains("requireInsurer(tenantId, insurerId)");
        assertThat(method(pf, "private void requireInsurer(")).contains("AND id = ? AND deleted_at IS NULL").contains("throw new IllegalArgumentException(\"Choose one of your insurers\")");
        assertThat(method(pf, "public void update(")).contains("InsBrokRules.requireProduct(").contains("if (n == 0) throw new ResourceNotFoundException");
    }

    @Test
    void movesFollowTheRulesPresentSavesACopyAndAcceptCreatesOnlyAQuoteStatePolicy() throws IOException {
        String f = "application/internal/InsBrokQuoteService.java";
        String m = method(f, "public void move(");
        assertThat(m).contains("InsBrokRules.requireQuoteMove(from, status, count == null ? 0 : count, note)").contains("AND status = ?").contains("if (\"PRESENTED\".equals(status)) {")
                .contains("snapshot(tenantId, requestId, true, userId)").contains("accept(tenantId, r, requestId, quoteId)").contains("throw new IllegalStateException(\"That quote request has just changed. Please reload it.\")");
        String a = method(f, "private UUID accept(");
        assertThat(a).contains("if (quoteId == null) throw new IllegalArgumentException(\"Choose the quote the client accepted\")").contains("WHERE tenant_id = ? AND id = ? AND request_id = ?")
                .contains("if (q.isEmpty()) throw new IllegalArgumentException(\"Choose a quote from this request\")").contains("InsBrokRules.quoteStillValid(")
                .contains("throw new IllegalStateException(\"That quote has expired\")").contains("policyService.createQuote(").doesNotContain("bind(").doesNotContain("activate(");
        String s = method(f, "private int snapshot(");
        assertThat(s).contains("MAX(version), 0) + 1").contains("jsonb_agg(").contains("ORDER BY q.created_at").contains("WHERE q.tenant_id = ? AND q.request_id = ?");
        assertThat(method(f, "public int saveComparison(")).contains("if (!\"RECEIVED\".equals(String.valueOf(r.get(\"status\")))) throw new IllegalStateException").contains("snapshot(tenantId, requestId, false, userId)");
        assertThat(src(f).contains("UPDATE insbrok_quote_comparisons")).isFalse();
    }

    @Test
    void theHistoryKeepsNoAmountsNotesOrNamesAndTheControllerGatesWrites() throws IOException {
        for (String f : new String[]{"application/internal/InsBrokQuoteService.java", "application/internal/InsBrokProductService.java"}) {
            String s = src(f);
            int idx = 0, seen = 0;
            while ((idx = s.indexOf("history.record(", idx)) >= 0) {
                String tail = s.substring(idx, s.indexOf(");", idx));
                for (String banned : new String[]{"premium", "amount", "note", "name", "Name", "description", "exclusions", "toString"}) assertThat(tail.contains(banned)).as(f + " " + banned).isFalse();
                idx++; seen++;
            }
            assertThat(seen).isEqualTo(f.contains("Quote") ? 4 : 3);
        }
        String ctl = src("api/InsBrokQuoteController.java");
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(count(ctl, "@Operation("));
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(4);
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(9);
    }

    @Test
    void theClientSummaryOnlyReadsAndChecksAccessBeforeAnything() throws IOException {
        String f = "application/internal/InsBrokClientOverviewService.java";
        String m = method(f, "public Map<String, Object> overview(");
        assertThat(m.indexOf("access.requireClient(tenantId, clientId);")).isGreaterThanOrEqualTo(0);
        assertThat(m.indexOf("access.requireClient(tenantId, clientId);") < m.indexOf("jdbc.queryForList")).isTrue();
        assertThat(m).contains("AND deleted_at IS NULL").contains("throw new ResourceNotFoundException(\"InsBrokClient\"");
        String all = src(f);
        for (String write : new String[]{"jdbc.update(", "INSERT ", "UPDATE ", "DELETE ", "history.record(", "@Transactional(readOnly = true)"}) {
            assertThat(count(all, write)).as(write).isEqualTo("@Transactional(readOnly = true)".equals(write) ? 1 : 0);
        }
        assertThat(count(m, "queryForList(")).isEqualTo(6);
        assertThat(count(m, "JOIN ")).isEqualTo(2);
        assertThat(count(m, ", insbrok_")).isEqualTo(0);
        assertThat(count(m, "tenant_id = ? AND")).isEqualTo(6);
        assertThat(count(m, "LIMIT \" + LATEST")).isEqualTo(5);
        for (String banned : new String[]{"SUM(", "sum(", "AVG(", "commission", "balance"}) assertThat(all.contains(banned)).as(banned).isFalse();
        String ctl = src("api/InsBrokClientOverviewController.java");
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(1);
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(1);
        assertThat(count(ctl, "Mapping(")).isEqualTo(2);
        assertThat(count(ctl, "@GetMapping(")).isEqualTo(1);
        assertThat(ctl.contains("@PostMapping") || ctl.contains("@PutMapping") || ctl.contains("@DeleteMapping")).isFalse();
    }

    @Test
    void adviceRecordsAreOnlyEverAddedNeverChangedAndAlwaysAccessChecked() throws IOException {
        String f = "application/internal/InsBrokAdviceService.java";
        String all = src(f);
        for (String change : new String[]{"jdbc.update(\"UPDATE", "DELETE ", "UPDATE insbrok_advice_records"}) assertThat(all.contains(change)).as(change).isFalse();
        assertThat(count(all, "jdbc.update(")).isEqualTo(1);
        assertThat(count(all, "INSERT INTO insbrok_advice_records")).isEqualTo(1);
        String c = method(f, "public UUID create(");
        assertThat(c.indexOf("InsBrokRules.requireAdvice(") < c.indexOf("access.requireClient(tenantId, clientId)")).isTrue();
        assertThat(c.indexOf("access.requireClient(tenantId, clientId)") < c.indexOf("INSERT INTO")).isTrue();
        assertThat(c).contains("correctionOfId != null, correctionNote").contains("if (userId == null) throw new IllegalArgumentException")
                .contains("That policy does not belong to this client").contains("AND id = ? AND client_id = ?\", Integer.class, tenantId.getValue(), policyId, clientId").contains("!clientId.equals(o.get(0).get(\"client_id\"))")
                .contains("A correction must be of the same kind as the record it corrects");
        assertThat(method(f, "public List<Map<String, Object>> list(")).contains("access.requireClient(tenantId, clientId);").contains("a.tenant_id = ? AND a.client_id = ?");
        int idx = 0, seen = 0;
        while ((idx = all.indexOf("history.record(", idx)) >= 0) {
            String tail = all.substring(idx, all.indexOf(");", idx));
            for (String banned : new String[]{"needs", "cover", "summary", "decision", "note", "Note"}) assertThat(tail.contains(banned)).as(banned).isFalse();
            idx++; seen++;
        }
        assertThat(seen).isEqualTo(1);
        String ctl = src("api/InsBrokAdviceController.java");
        assertThat(count(ctl, "Mapping(")).isEqualTo(3);
        assertThat(count(ctl, "@GetMapping(")).isEqualTo(1);
        assertThat(count(ctl, "@PostMapping(")).isEqualTo(1);
        assertThat(count(ctl, "featureGuard.requireModule(\"insurancebrokerage\")")).isEqualTo(2);
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(1);
        assertThat(count(ctl, "hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isEqualTo(1);
        for (String banned : new String[]{"score", "suitab", "recommend", "compliant", "FAIS"}) assertThat(all.toLowerCase().contains(banned.toLowerCase())).as(banned).isFalse();
    }

    @Test
    void theIncomeReportOnlyReadsIsAdminOnlyAndHasNoCostOrProfit() throws IOException {
        String f = "application/internal/InsBrokIncomeService.java";
        String all = src(f);
        for (String write : new String[]{"jdbc.update(", "INSERT ", "UPDATE ", "DELETE ", "history.record("}) assertThat(all.contains(write)).as(write).isFalse();
        String r = method(f, "public Map<String, Object> report(");
        assertThat(r.indexOf("InsBrokAccessService.requireSeesEverything(") >= 0).isTrue();
        assertThat(r.indexOf("InsBrokAccessService.requireSeesEverything(") < r.indexOf("InsBrokRules.requireIncomeRange(from, to)")).isTrue();
        assertThat(r.indexOf("InsBrokRules.requireIncomeRange(from, to)") < r.indexOf("facts(tenantId, from, to)")).isTrue();
        assertThat(r).contains("incomeRollup(facts, \"CLIENT\")").contains("incomeRollup(facts, \"INSURER\")").contains("incomeRollup(InsBrokRules.adviserFactsDated(policyFacts, splits.allByPolicy(tenantId), LocalDate.now()), \"ADVISER\")");
        String facts = method(f, "private List<InsBrokRules.PolicyFact> facts(");
        assertThat(count(facts, "tenant_id = ? AND")).isEqualTo(7);
        assertThat(count(facts, "e.status = 'EXPECTED' AND COALESCE(e.term_start, CAST(e.created_at AS date)) BETWEEN ? AND ?")).isEqualTo(2);
        assertThat(count(facts, "feeSelect(\"")).isEqualTo(3);
        assertThat(count(all, "fe.tenant_id = ? AND")).isEqualTo(1);
        assertThat(count(facts, "UNION ALL")).isEqualTo(8);
        assertThat(facts).contains("new Object[9 * 3]").contains("i < 9");
        for (String kind : new String[]{"INSURER_COMMISSION", "INSURER_UNMATCHED", "CLIENT_COMMISSION_PAID", "FEE_CHARGED", "FEE_PAID", "FEE_WAIVED", "CLAWBACK", "EXPECTED", "EXPECTED_RECEIVED"}) {
            assertThat(all.contains("'" + kind + "'") || all.contains("\"" + kind + "\"")).as(kind).isTrue();
        }
        assertThat(facts).contains("cb.status = 'ACTIVE'").contains("e.status = 'EXPECTED'").contains("fe.status = 'PAID' AND fe.paid_on BETWEEN").contains("fe.status = 'WAIVED' AND fe.charged_on BETWEEN").contains("l.expected_id IS NULL");
        for (String banned : new String[]{"profit", "margin", "cost", "salary", "expense", "vat_amount", "rate_pct"}) assertThat(all.toLowerCase().contains(banned)).as(banned).isFalse();
        String ctl = src("api/InsBrokIncomeController.java");
        assertThat(count(ctl, "Mapping(")).isEqualTo(2);
        assertThat(count(ctl, "@GetMapping(")).isEqualTo(1);
        assertThat(ctl).contains("hasAnyAuthority('INSURANCEBROKERAGE_ADMIN','INSURANCEBROKERAGE_VIEW_ALL')").contains("featureGuard.requireModule(\"insurancebrokerage\")");
        assertThat(ctl.contains("INSURANCEBROKERAGE_READ") || ctl.contains("INSURANCEBROKERAGE_MANAGE")).isFalse();
        assertThat(method("application/internal/InsBrokAccessService.java", "public static void requireSeesEverything(")).contains("if (!seesEverything()) throw new org.springframework.security.access.AccessDeniedException(what)");
    }

    @Test
    void leadsAndHistoryAreLimitedByAdviserAndBranch() throws IOException {
        String a = "application/internal/InsBrokAccessService.java";
        String ls = method(a, "public String leadScope(");
        assertThat(ls).contains("owner_user_id = ?").contains("insbrok_user_branches ub").contains("ub.branch_label_id = ?");
        assertThat(count(ls, "args.add(")).isEqualTo(2);
        String ro = method(a, "public void requireLeadOwner(");
        assertThat(ro).contains("InsBrokRules.withinScope(").contains("ResourceNotFoundException(\"InsBrokLead\"").contains("if (!s.limited()) return;")
                .contains("ownerBranch = b.isEmpty() ? null : b.get(0);").contains("FROM insbrok_user_branches WHERE tenant_id = ? AND user_id = ?");
        assertThat(src(a).contains("restrictedTo(")).isFalse();
        String h = "application/internal/InsBrokHistoryService.java";
        String l = method(h, "public List<Map<String, Object>> list(");
        assertThat(l).contains("access.scope(tenantId).limited()").contains("if (limited) requireVisible(tenantId, entityType, entityId);")
                .contains("h.entity_type = 'CLIENT' AND h.entity_id IN (").contains("h.entity_type = 'POLICY' AND h.entity_id IN (")
                .contains("h.entity_type = 'COMMISSION_INVOICE' AND h.entity_id IN (").contains("h.entity_type = 'LEAD' AND h.entity_id IN (");
        assertThat(count(l, "scopedArgs(tenantId, inner, ")).isEqualTo(4);
        String v = method(h, "private void requireVisible(");
        assertThat(v).contains("access.requireClient(tenantId, entityId)").contains("access.requireLeadOwner(").contains("AccessDeniedException");
        assertThat(count(v, "access.requireClient(")).isEqualTo(3);
        assertThat(v).contains("FROM insbrok_policies WHERE tenant_id = ? AND id = ?").contains("FROM insbrok_commission_invoices WHERE tenant_id = ? AND id = ?");
    }

    @Test
    void aStatementFileAddsAllItsLinesOrNone() throws IOException {
        String a = method(STM, "public int addLines(");
        assertThat(a).contains("access.requireUnrestricted(tenantId)").contains("InsBrokRules.requireStatementUpload(amounts, policyNumbers, descriptions)")
                .contains("requireOpen(tenantId, statementId)").contains("INSERT INTO insbrok_statement_lines").contains("tenant_id, statement_id")
                .contains("\"LINES_UPLOADED\"").contains("amounts.size() + \" lines added from a file\"").doesNotContain("expected_id");
        assertThat(a.indexOf("requireStatementUpload(") < a.indexOf("INSERT INTO")).isTrue();
        assertThat(a.indexOf("requireOpen(") < a.indexOf("INSERT INTO")).isTrue();
        String c = src("api/InsBrokStatementController.java");
        int at = c.indexOf("\"/{id}/lines/bulk\"");
        assertThat(at).isGreaterThan(0);
        assertThat(c.substring(at, at + 400)).contains("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')").contains("featureGuard.requireModule(\"insurancebrokerage\")");
        String d = src("dto/InsBrokStatementLinesRequest.java");
        assertThat(d).contains("@NotEmpty").contains("@Size(max = 500)").contains("@Valid InsBrokStatementLineRequest");
    }
}
