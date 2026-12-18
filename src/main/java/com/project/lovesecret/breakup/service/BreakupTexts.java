package com.project.lovesecret.breakup.service;

import java.time.Duration;

/**
 * The words of the breakup (BR-NT-3, BR-BR-3), fixed when they happen (BR-NT-4). Wording approved with the slice 10
 * plan (18/12/2026). Lengths come from {@code breakup.pause-duration}, never written in the sentence.
 */
final class BreakupTexts {

    private BreakupTexts() {}

    /** To the partner: "An đã bấm chia tay. Trong 3 ngày tới An vẫn có thể quay lại." (BR-BR-1) */
    static String started(String initiatorName, Duration window) {
        return initiatorName + " đã bấm chia tay. Trong " + length(window) + " tới " + initiatorName
                + " vẫn có thể quay lại.";
    }

    /** To the partner: "An đã khôi phục, hai bạn lại bên nhau." (BR-BR-3) */
    static String restored(String initiatorName) {
        return initiatorName + " đã khôi phục, hai bạn lại bên nhau.";
    }

    /** To each of the two: "Chuyện của bạn và Bình đã khép lại. Những gì bạn giữ nằm trong Kỷ niệm." (BR-BR-8) */
    static String ended(String partnerName) {
        return "Chuyện của bạn và " + partnerName + " đã khép lại. Những gì bạn giữ nằm trong Kỷ niệm.";
    }

    /** Refusal of a late restore: "Đã quá 3 ngày nên không khôi phục được nữa." (BR-BR-3) */
    static String windowClosed(Duration window) {
        return "Đã quá " + length(window) + " nên không khôi phục được nữa.";
    }

    /** "3 ngày", "36 giờ" or "90 phút": the largest whole unit, so the sentence stays true for any setting. */
    static String length(Duration duration) {
        if (duration.toHoursPart() == 0 && duration.toMinutesPart() == 0 && duration.toDays() > 0) {
            return duration.toDays() + " ngày";
        }
        if (duration.toMinutesPart() == 0 && duration.toHours() > 0) {
            return duration.toHours() + " giờ";
        }
        return duration.toMinutes() + " phút";
    }
}
