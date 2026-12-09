package dev.yooproject.delivery;

import java.io.IOException;

public final class DeliveryException extends IOException {

    public DeliveryException(String message) {
        super(message);
    }

    public DeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
