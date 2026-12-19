package com.project.lovesecret.common.mail;

/** An e-mail could not be handed over to the provider ({@link EmailSender#send}). */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
