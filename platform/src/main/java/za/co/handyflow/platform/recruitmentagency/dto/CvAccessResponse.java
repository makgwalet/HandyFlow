package za.co.handyflow.platform.recruitmentagency.dto;

import java.time.Instant;

/** One line of the CV access trail. */
public record CvAccessResponse(String action, String userName, Instant at) {}
