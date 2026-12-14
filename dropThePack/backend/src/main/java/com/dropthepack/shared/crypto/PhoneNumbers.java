package com.dropthepack.shared.crypto;

import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.util.regex.Pattern;

/** Normalises Indian mobile numbers to E.164 (+91XXXXXXXXXX). */
public final class PhoneNumbers {

    private static final Pattern INDIAN_MOBILE = Pattern.compile("^[6-9]\\d{9}$");

    private PhoneNumbers() {}

    public static String normalize(String raw) {
        if (raw == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Phone number is required");
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!INDIAN_MOBILE.matcher(digits).matches()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Enter a valid 10-digit Indian mobile number");
        }
        return "+91" + digits;
    }

    /** +91******3210 */
    public static String mask(String e164) {
        if (e164 == null || e164.length() < 4) {
            return e164;
        }
        return e164.substring(0, 3) + "******" + e164.substring(e164.length() - 4);
    }
}
