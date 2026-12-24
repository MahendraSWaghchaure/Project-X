package com.projectx.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * See {@link StrongPassword}. The blocklist ({@code security/common-passwords.txt}, ~47k entries,
 * lowercased, already filtered to 8+ characters) is built from SecLists' NCSC top-100k and
 * 10k-most-common lists (MIT licence). It is loaded once per JVM and matched case-insensitively,
 * so "Password123" is rejected the same as "password123".
 */
public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {

    static final int MIN_LENGTH = 8;
    static final int MAX_LENGTH = 128;
    private static final int MIN_DISTINCT_CHARS = 4;
    private static final String BLOCKLIST_RESOURCE = "/security/common-passwords.txt";

    private static final class Holder {
        static final Set<String> COMMON = load();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return isStrong(value);
    }

    public static boolean isStrong(String password) {
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            return false;
        }
        // "aaaaaaaa", "12121212", "abababab" - not in every list, still trivially guessable.
        if (password.chars().distinct().count() < MIN_DISTINCT_CHARS) {
            return false;
        }
        return !Holder.COMMON.contains(password.toLowerCase(Locale.ROOT));
    }

    private static Set<String> load() {
        try (InputStream in = StrongPasswordValidator.class.getResourceAsStream(BLOCKLIST_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Missing classpath resource " + BLOCKLIST_RESOURCE);
            }
            Set<String> words = new HashSet<>(64_000);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.isBlank()) {
                        words.add(line.strip().toLowerCase(Locale.ROOT));
                    }
                }
            }
            return Set.copyOf(words);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
