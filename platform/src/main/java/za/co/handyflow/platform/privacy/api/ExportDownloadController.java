package za.co.handyflow.platform.privacy.api;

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
import za.co.handyflow.platform.privacy.application.CompanyExports;

/** Public, because a browser downloads a large file without the sign-in token. The code in the link is made for a signed-in owner and works for five minutes. */
@RestController
@RequestMapping("/api/v1/public/company-exports")
@RequiredArgsConstructor
@Tag(name = "Download of a company export")
public class ExportDownloadController {

    private final CompanyExports exports;

    @GetMapping("/{code}")
    @Operation(summary = "Download the ZIP with a link from the privacy page")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable String code) {
        CompanyExports.Download d = exports.open(code);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + d.name() + "\"").header("Referrer-Policy", "no-referrer")
                .contentType(MediaType.parseMediaType("application/zip")).contentLength(d.size()).body(out -> d.to(exports.store(), out));
    }
}
