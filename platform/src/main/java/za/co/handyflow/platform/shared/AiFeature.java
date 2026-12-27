package za.co.handyflow.platform.shared;

/**
 * One use of outside AI. A module declares it as a bean; without that nothing can be sent. It is off in every company until the company switches it on, and the
 * company reads these words before it does.
 *
 * @param key      short and fixed, such as CLINIC_LAB
 * @param module   the module it belongs to
 * @param purpose  what it is for, in one sentence
 * @param sends    what leaves HandyFlow
 * @param provider who receives it
 * @param country  where that company works on it
 */
public record AiFeature(String key, String name, String module, String purpose, String sends, String provider, String country) {}
