package za.co.handyflow.platform.measures.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import za.co.handyflow.platform.measures.application.Reports;

/** Public, because a browser downloads a large file without the sign-in token. The code in the link is made for a signed-in person and works for five minutes. */
@RestController
@RequestMapping("/api/v1/public/measure-reports")
@RequiredArgsConstructor
@Tag(name = "Download of a report")
public class ReportDownloadController {

    private final Reports reports;

    @GetMapping("/{code}")
    @Operation(summary = "Download the CSV file with a link from My reports")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable String code) {
        Reports.Download d = reports.open(code);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + d.name() + "\"").header("Referrer-Policy", "no-referrer")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).contentLength(d.size()).body(out -> d.to(reports.store(), out));
    }
}
