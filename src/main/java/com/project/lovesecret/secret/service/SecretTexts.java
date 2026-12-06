package com.project.lovesecret.secret.service;

/**
 * The sentences of Secrets that carry numbers, names or titles: the two notifications (BR-SC-4, BR-SC-9, written
 * once, BR-NT-4) and the refusals whose fix depends on a number (BR-SC-6, BR-SC-8, BR-SC-10). Draft wording; the
 * developer reviews it.
 */
final class SecretTexts {

    private SecretTexts() {}

    /**
     * To the reader: "An vừa đổi giá Bí mật “Chuyện hôm qua” thành 7 sao." (BR-SC-4).
     *
     * @param title {@code null} when the Secret has none
     */
    static String priceChanged(String authorName, String title, int price) {
        return authorName + " vừa đổi giá " + secret(title) + " thành " + price + " sao.";
    }

    /**
     * To the author: "Bình vừa mở Bí mật “Chuyện hôm qua” của bạn." (BR-SC-9).
     *
     * @param title {@code null} when the Secret has none
     */
    static String opened(String readerName, String title) {
        return readerName + " vừa mở " + secret(title) + " của bạn.";
    }

    /** BR-SC-8: what to do is look at the new price, then open again if still wanted. */
    static String priceChangedRefusal(int currentPrice) {
        return "Giá vừa đổi thành " + currentPrice + " sao. Xem lại rồi mở nhé.";
    }

    /** BR-SC-6: how many stars are missing, so the reader knows what to wait for. */
    static String notEnoughStars(int balance, int price) {
        return "Bạn có " + balance + " sao, cần thêm " + (price - balance) + " sao nữa để mở Bí mật này.";
    }

    /** BR-SC-10: names the refused action. */
    static String alreadyOpened(String action) {
        return "Bí mật này đã được mở nên không " + action + " được nữa.";
    }

    private static String secret(String title) {
        return title == null ? "một Bí mật" : "Bí mật “" + title + "”";
    }
}
