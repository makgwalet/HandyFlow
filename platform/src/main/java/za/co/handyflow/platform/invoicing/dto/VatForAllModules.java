package za.co.handyflow.platform.invoicing.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What a billing screen needs to know on a day. {@code on}: the company's VAT setting counts in every module. {@code statusSet}: somebody saved a VAT status that has started, so it can
 * be switched on. {@code open}: kinds of invoice whose VAT still waits for the tax adviser.
 */
public record VatForAllModules(boolean on, boolean registered, BigDecimal ratePercent, boolean statusSet, List<String> open) {}
