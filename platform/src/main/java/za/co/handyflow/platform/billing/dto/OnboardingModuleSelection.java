package za.co.handyflow.platform.billing.dto;

import java.util.List;

// WHY separate DTO? Onboarding may activate multiple modules at once
// as part of registration — different from activating one at a time.
public record OnboardingModuleSelection(
        List<String> moduleKeys    // ["security", "fleet", "hr"]. A trialDays sent by an older client is ignored: the length is ours to set.
) {}