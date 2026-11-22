package com.morediv.portfolio;

import java.math.BigDecimal;

/** Cash in one currency. Negative = margin loan. */
record CashBalanceResponse(String currency, BigDecimal balance) {
}
