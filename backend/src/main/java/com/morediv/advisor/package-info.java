/**
 * Investment assistant: the user's investor profile, goals (for all portfolios or one) and chats with Claude.
 * Claude never computes numbers: it calls read-only tools ({@link com.morediv.advisor.AdvisorTools}) whose
 * figures come from unit-tested Java ({@link com.morediv.advisor.AdvisorCalculator} and the portfolio feature).
 */
package com.morediv.advisor;
