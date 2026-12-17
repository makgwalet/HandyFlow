package za.co.handyflow.platform.tasks.dto;

import java.util.List;

public record BoardAccessResponse(String visibility, List<UserOptionResponse> members) {}
