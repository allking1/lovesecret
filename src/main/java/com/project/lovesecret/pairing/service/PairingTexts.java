package com.project.lovesecret.pairing.service;

/**
 * The notifications of pairing (BR-NT-3), written once when they happen (BR-NT-4). Each names the other person by
 * display name only, never by email (BR-PR-14). Wording approved with the slice 9 plan (17/12/2026).
 */
final class PairingTexts {

    private PairingTexts() {}

    /** To the receiver: "Lan gửi bạn lời mời ghép đôi." */
    static String received(String senderName) {
        return senderName + " gửi bạn lời mời ghép đôi.";
    }

    /** To the sender: "Khoa đã nhận lời ghép đôi với bạn." (BR-PR-10) */
    static String accepted(String receiverName) {
        return receiverName + " đã nhận lời ghép đôi với bạn.";
    }

    /** To the sender: "Khoa đã từ chối lời mời ghép đôi của bạn." (BR-PR-9, and each request of BR-PR-3) */
    static String declined(String receiverName) {
        return receiverName + " đã từ chối lời mời ghép đôi của bạn.";
    }

    /** To the sender: "Lời mời ghép đôi gửi Khoa đã hết hạn." (BR-PR-8) */
    static String expired(String receiverName) {
        return "Lời mời ghép đôi gửi " + receiverName + " đã hết hạn.";
    }

    /**
     * To a third-party sender whose request a pairing cancelled (BR-PR-10): "Lời mời ghép đôi gửi Khoa đã bị hủy." No
     * reason, like the BR-PR-15 refusal, so it never tells that the receiver now has a couple.
     */
    static String cancelled(String receiverName) {
        return "Lời mời ghép đôi gửi " + receiverName + " đã bị hủy.";
    }
}
