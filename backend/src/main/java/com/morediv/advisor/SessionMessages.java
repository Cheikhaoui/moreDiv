package com.morediv.advisor;

import java.util.List;

/**
 * A session with messages: all of them when a chat is opened, or only the new question and answer after
 * asking (with the session, so a new chat learns its id and title).
 */
record SessionMessages(SessionResponse session, List<MessageResponse> messages) {
}
