package com.project.lovesecret.common.mail;

/** Helpers for showing e-mail addresses in logs without writing them out in full. */
public final class EmailAddresses {

    private EmailAddresses() {}

    /** {@code "lan@gmail.com"} → {@code "l***@gmail.com"}; anything without an {@code @} → {@code "***"}. */
    public static String mask(String address) {
        int at = address == null ? -1 : address.lastIndexOf('@');
        if (at < 1) {
            return "***";
        }
        return address.charAt(0) + "***" + address.substring(at);
    }
}
