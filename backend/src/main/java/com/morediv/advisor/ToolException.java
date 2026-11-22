package com.morediv.advisor;

/** A tool could not answer; the message goes back to Claude as an error result it can explain or work around. */
class ToolException extends RuntimeException {

    ToolException(String message) {
        super(message);
    }
}
