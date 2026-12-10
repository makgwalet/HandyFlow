package za.co.handyflow.platform.auditpractice.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds a zip of one engagement's records by calling the services that already own them, so each part is limited to the firm and to that engagement.
 * If any part cannot be read the whole export fails; a part is never left out silently.
 */
@Service("auditPracticeExportService")
@RequiredArgsConstructor
public class ExportService {

    public record Result(String fileName, byte[] bytes, int files) {}

    private final EngagementService engagements;
    private final ProfileService profiles;
    private final PlanningService planning;
    private final WorkpaperService workpapers;
    private final MisstatementService misstatements;
    private final ReportService reports;
    private final FileAssemblyService fileAssembly;
    private final CommunicationService communications;
    private final IrregularityService irregularities;
    private final EvidenceFileService evidenceFiles;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public Result build(TenantId t, UUID engagementId, String exportedBy) {
        EngagementService.Detail d = engagements.detail(t, engagementId);
        String ref = d.engagement().reference();
        ObjectMapper json = mapper.copy().enable(SerializationFeature.INDENT_OUTPUT).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        List<String[]> parts = new ArrayList<>();
        List<ExportRules.Item> items = new ArrayList<>();
        add(json, parts, items, "engagement.json", "The engagement, acceptance, team and history", d);
        add(json, parts, items, "profile.json", "Engagement profile (year end, framework, reporting dates)", profiles.engagement(t, engagementId));
        add(json, parts, items, "planning/materiality.json", "Materiality", planning.materiality(t, engagementId));
        add(json, parts, items, "planning/risks.json", "Risks", planning.risks(t, engagementId));
        add(json, parts, items, "planning/risk-history.json", "Risk assessment history", planning.riskHistory(t, engagementId));
        add(json, parts, items, "misstatements.json", "Misstatements", misstatements.overview(t, engagementId));
        add(json, parts, items, "report.json", "Report", reports.overview(t, engagementId));
        add(json, parts, items, "file-assembly.json", "File assembly, retention and changes after assembly", fileAssembly.overview(t, engagementId));
        add(json, parts, items, "communications.json", "Management letters and governance communications", communications.list(t, engagementId));
        add(json, parts, items, "irregularities.json", "Reportable irregularity and NOCLAR matters", irregularities.forEngagement(t, engagementId));
        add(json, parts, items, "evidence-files.json", "Stored evidence files: name, version, size and SHA-256 hash (the files themselves are not in this zip)", evidenceFiles.list(t, engagementId));
        Set<String> used = new HashSet<>();
        for (WorkpaperService.Row r : workpapers.list(t, engagementId)) {
            String base = ExportRules.safeName(r.ref());
            String name = base;
            for (int n = 2; !used.add(name); n++) name = base + "-" + n;
            add(json, parts, items, "workpapers/" + name + ".json", "Workpaper " + r.ref() + ": " + r.title(), workpapers.detail(t, engagementId, r.id()));
        }
        OffsetDateTime now = OffsetDateTime.now();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream(); ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            put(zip, "index.txt", ExportRules.index(ref, d.engagement().name(), now, exportedBy, items));
            for (String[] p : parts) put(zip, p[0], p[1]);
            zip.finish();
            return new Result("engagement-file-" + ExportRules.safeName(ref) + ".zip", out.toByteArray(), parts.size() + 1);
        } catch (IOException e) {
            throw new HandyFlowException("Could not build the engagement file", HttpStatus.INTERNAL_SERVER_ERROR, "EXPORT_FAILED");
        }
    }

    private static void add(ObjectMapper json, List<String[]> parts, List<ExportRules.Item> items, String path, String description, Object value) {
        try {
            parts.add(new String[]{path, json.writeValueAsString(value)});
            items.add(new ExportRules.Item(path, description));
        } catch (IOException e) {
            throw new HandyFlowException("Could not write " + path + " to the engagement file", HttpStatus.INTERNAL_SERVER_ERROR, "EXPORT_FAILED");
        }
    }

    private static void put(ZipOutputStream zip, String path, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
