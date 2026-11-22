package com.morediv.portfolio;

/** Matches ck_transaction_type in V1. */
enum TransactionType {
    BUY, SELL, DEPOSIT, WITHDRAWAL, FEE, MARGIN_INTEREST;

    boolean isTrade() {
        return this == BUY || this == SELL;
    }
}
