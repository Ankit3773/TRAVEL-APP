package com.travel.travelapp.util;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Indian mobile numbers, as typed by customers.
 *
 * <p>Accepts the usual ways people write a number ("98765 43210", "+91-98765-43210",
 * "09876543210") and reduces it to the 10 significant digits. A valid number has 10 digits
 * and starts with 6, 7, 8 or 9 (TRAI mobile numbering), the same rule the login code uses.
 */
public final class PhoneNumbers {

    private static final Pattern INDIAN_MOBILE = Pattern.compile("^[6-9]\\d{9}$");
    // Digits plus the separators people type; anything else (letters, "#", ...) is rejected.
    private static final Pattern ALLOWED_CHARACTERS = Pattern.compile("^[+\\d\\s().-]+$");

    private PhoneNumbers() {
    }

    /** The 10-digit mobile number, or empty if {@code raw} is not a valid Indian mobile number. */
    public static Optional<String> normalizeIndianMobile(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || !ALLOWED_CHARACTERS.matcher(trimmed).matches()) {
            return Optional.empty();
        }
        String digits = trimmed.replaceAll("\\D", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2); // +91 / 91 country code
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1); // trunk prefix 0
        }
        return INDIAN_MOBILE.matcher(digits).matches() ? Optional.of(digits) : Optional.empty();
    }

    public static boolean isValidIndianMobile(String raw) {
        return normalizeIndianMobile(raw).isPresent();
    }
}
