package com.cdms.core.change.normalization;

public class CanonicalProductException
        extends RuntimeException {

    public CanonicalProductException(
            String message,
            Throwable cause
    ) {
        super(message, cause);
    }
}