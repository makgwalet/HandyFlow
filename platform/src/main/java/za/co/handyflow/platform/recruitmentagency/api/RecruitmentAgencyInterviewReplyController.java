package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyInterviewReplyService;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.PublicInterview;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.ReplyRequest;
import za.co.handyflow.platform.shared.ApiResponse;

/**
 * The page behind the link in an interview email or text. No login: the secret in the link is the credential, so it is listed
 * as public in SecurityConfig and rate limited. Opening the page changes nothing (mail scanners open links); only the buttons answer.
 */
@RestController
@RequestMapping("/api/v1/recruitment-agency/public/interview-reply")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency interview reply", description = "A candidate confirms or declines an interview from a link")
public class RecruitmentAgencyInterviewReplyController {

    private final RecruitmentAgencyInterviewReplyService service;

    @GetMapping("/{token}")
    public ResponseEntity<ApiResponse<PublicInterview>> view(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(service.view(token)));
    }

    @PostMapping("/{token}")
    public ResponseEntity<ApiResponse<PublicInterview>> answer(@PathVariable String token, @RequestBody ReplyRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Thank you, we have your answer", service.answer(token, req == null ? null : req.answer(), req == null ? null : req.note())));
    }
}
