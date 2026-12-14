package com.travel.travelapp.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumbersTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "9876543210",
        "98765 43210",
        "+91 98765 43210",
        "+91-98765-43210",
        "919876543210",
        "09876543210",
        "  9876543210  ",
        "(+91) 98765.43210"
    })
    void acceptsCommonWaysOfWritingTheSameNumber(String raw) {
        assertThat(PhoneNumbers.normalizeIndianMobile(raw)).contains("9876543210");
    }

    @ParameterizedTest
    @ValueSource(strings = {"6000000000", "7000000000", "8000000000", "9000000000"})
    void acceptsEveryValidFirstDigit(String raw) {
        assertThat(PhoneNumbers.isValidIndianMobile(raw)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "5876543210",      // mobiles never start with 0-5
        "1234567890",
        "987654321",       // 9 digits
        "98765432101",     // 11 digits without a leading 0
        "929876543210",    // 12 digits but not the +91 code
        "+1 9876543210",   // foreign code
        "98765abc10",      // letters
        "9876543210#",
        "++++",
        "0000000000"
    })
    void rejectsNumbersThatAreNotIndianMobiles(String raw) {
        assertThat(PhoneNumbers.normalizeIndianMobile(raw)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsMissingInput(String raw) {
        assertThat(PhoneNumbers.isValidIndianMobile(raw)).isFalse();
    }

    @Test
    void countryCodeIsOnlyStrippedFromTwelveDigits() {
        // A 10-digit number that happens to start with 91 is itself a valid mobile, kept as is.
        assertThat(PhoneNumbers.normalizeIndianMobile("9198765432")).contains("9198765432");
    }
}
