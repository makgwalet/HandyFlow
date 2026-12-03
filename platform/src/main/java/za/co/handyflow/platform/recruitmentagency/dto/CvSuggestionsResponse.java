package za.co.handyflow.platform.recruitmentagency.dto;

import java.util.List;

/** What was read from a candidate's CV. Nothing here is saved until a person applies it. {@code note} explains an empty result. */
public record CvSuggestionsResponse(String fullName, String email, String phone, String linkedinUrl, String city, String province,
                                    String highestQualification, Integer yearsExperience, List<String> skills, String note) {}
