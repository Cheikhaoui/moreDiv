package com.morediv.ai;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/**
 * The model the user chose for the current request, read from the {@value #HEADER} header (like
 * Accept-Language: a per-request preference, not part of the data sent). Outside a web request, or without
 * the header, it is {@link AiModel#DEFAULT}.
 */
@Component
public class AiModelChoice {

    public static final String HEADER = "X-AI-Model";

    /** @throws ResponseStatusException 400 if the header names an unknown option */
    public AiModel current() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return AiModel.DEFAULT;
        }
        try {
            return AiModel.fromName(attributes.getRequest().getHeader(HEADER));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }
}
