package za.co.handyflow.platform.tasks.dto;

import java.util.List;

public record TaskWatchersResponse(boolean watching, List<UserOptionResponse> watchers) {}
