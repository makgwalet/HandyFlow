package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCvReader;
import za.co.handyflow.platform.recruitmentagency.dto.CvDownload;
import za.co.handyflow.platform.recruitmentagency.dto.CvSuggestionsResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Reads a candidate's stored CV and suggests details from it. Opening the CV goes through the normal download, so the access trail
 * records it like any other opening. Nothing is saved here.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyCvReadService {

    private final RecruitmentAgencyService agencyService;
    private final RecruitmentAgencyCvTextExtractor extractor;

    public CvSuggestionsResponse suggestions(TenantId tenantId, UUID candidateId, UUID userId, String userName) {
        CvDownload cv = agencyService.downloadCv(tenantId, candidateId, userId, userName);
        String text = extractor.extract(cv.content(), cv.fileName(), cv.contentType());
        if (text == null) {
            return empty("This CV could not be read. It may be a scan or photo or protected. "
                    + "Only PDF and Word (.doc and .docx) files with real text can be read; scans and photos are not. Type the details in instead.");
        }
        var s = RecAgencyCvReader.read(text);
        if (s.isEmpty()) return empty("Nothing could be picked out of this CV. Type the details in instead.");
        return new CvSuggestionsResponse(s.fullName(), s.email(), s.phone(), s.linkedinUrl(), s.city(), s.province(),
                s.highestQualification(), s.yearsExperience(), s.currentTitle(), s.currentEmployer(), s.skills(), null);
    }

    private static CvSuggestionsResponse empty(String note) {
        return new CvSuggestionsResponse(null, null, null, null, null, null, null, null, null, null, List.of(), note);
    }
}
