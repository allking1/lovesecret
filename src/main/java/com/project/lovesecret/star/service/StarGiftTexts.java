package com.project.lovesecret.star.service;

/**
 * The sentences of star gifting that carry numbers or names: the receiver's notification (BR-SG-6, written once,
 * BR-NT-4) and the two refusals of the daily limit (BR-SG-2). Draft wording; the developer reviews it with the UI.
 */
final class StarGiftTexts {

    private StarGiftTexts() {}

    /**
     * "An vừa tặng bạn 3 sao: “Cảm ơn bữa tối”"
     *
     * @param message the gift's message as stored (already normalized)
     */
    static String received(String giverName, int amount, String message) {
        return giverName + " vừa tặng bạn " + amount + " sao: “" + message + "”";
    }

    /** Nothing left today: what to do is wait for tomorrow. */
    static String dailyLimitReached(int dailyLimit) {
        return "Hôm nay bạn đã tặng đủ " + dailyLimit + " sao rồi, mai tặng tiếp nhé.";
    }

    /** Some left, fewer than chosen: what to do is choose at most {@code remaining}. */
    static String onlyRemaining(int remaining) {
        return "Hôm nay bạn chỉ còn tặng được " + remaining + " sao thôi.";
    }
}
