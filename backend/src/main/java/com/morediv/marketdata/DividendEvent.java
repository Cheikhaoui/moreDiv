package com.morediv.marketdata;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One cash dividend per share, as published by the provider.
 *
 * @param exDate   ex-dividend date: you must own the share before this day to receive it
 * @param amount   gross amount per share (before withholding tax)
 * @param currency the listing's quote currency; note "GBp" = pence on London listings
 */
public record DividendEvent(LocalDate exDate, BigDecimal amount, String currency) {
}
