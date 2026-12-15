package za.co.handyflow.platform.bookingagency.dto;

import za.co.handyflow.platform.bookingagency.domain.model.RulebookRules;

import java.util.List;

public record SaveRulebookRequest(String greeting, String closing, String bookingRules, List<RulebookRules.Faq> faqs, List<RulebookRules.Contact> contacts) {}
