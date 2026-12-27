package com.finledger.common;

import java.time.Instant;
import java.util.Map;

/** The JSON body of every error response. {@code fields} maps an input field to its validation message. */
public record ErrorResponse(Instant timestamp, int status, String code, String message,
                            Map<String, String> fields, Map<String, Object> details) {
}
