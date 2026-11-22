package com.morediv.advisor;

import java.time.LocalDate;
import java.util.List;

/** Answers one question in a conversation. Implemented with Claude; tests replace it with a mock. */
interface InvestmentAdvisor {

    /**
     * @throws AdvisorException if no answer could be produced (not configured, API down, refusal, ...)
     */
    String reply(Conversation conversation);

    /** Whether the advisor can answer at all (e.g. an API key is configured). */
    boolean available();

    record Turn(AdvisorMessage.Role role, String content) {
    }

    /**
     * @param history earlier messages, oldest first, starting with a USER message and alternating
     */
    record Conversation(long portfolioId, String portfolioName, String baseCurrency, GoalResponse goals,
                        List<Turn> history, String question, LocalDate today) {
    }
}
