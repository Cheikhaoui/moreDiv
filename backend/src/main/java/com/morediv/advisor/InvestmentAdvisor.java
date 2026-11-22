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

    /** A portfolio the conversation is about, with its goals (null if not set). */
    record PortfolioContext(long portfolioId, String name, String baseCurrency, GoalResponse goals) {
    }

    /**
     * @param portfolios the one portfolio of a portfolio chat, or all of the user's portfolios when {@code overall}
     * @param overall    the chat on the portfolios page, about all portfolios together
     * @param history    earlier messages, oldest first, starting with a USER message and alternating
     */
    record Conversation(List<PortfolioContext> portfolios, boolean overall, List<Turn> history, String question,
                        LocalDate today) {

        /** The portfolio of a portfolio chat. */
        PortfolioContext single() {
            return portfolios.getFirst();
        }
    }
}
