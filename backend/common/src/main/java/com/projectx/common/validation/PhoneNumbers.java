package com.projectx.common.validation;

/** Compares phone numbers that people wrote differently: 9876543210, 09876543210 and +919876543210 are the same Indian number. */
public final class PhoneNumbers {

    private static final String INDIA = "91";
    private static final int NATIONAL_LENGTH = 10;

    private PhoneNumbers() {
    }

    /** Digits only, with the country code; a number without one is taken to be Indian. */
    public static String canonical(String phone) {
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() == NATIONAL_LENGTH) {
            return INDIA + digits;
        }
        if (digits.length() == NATIONAL_LENGTH + 1 && digits.startsWith("0")) {
            return INDIA + digits.substring(1);
        }
        return digits;
    }

    /** The part every way of writing a number shares; used to look numbers up before comparing them with {@link #canonical}. */
    public static String lastTenDigits(String phone) {
        String digits = phone.replaceAll("\\D", "");
        return digits.length() <= NATIONAL_LENGTH ? digits : digits.substring(digits.length() - NATIONAL_LENGTH);
    }
}
