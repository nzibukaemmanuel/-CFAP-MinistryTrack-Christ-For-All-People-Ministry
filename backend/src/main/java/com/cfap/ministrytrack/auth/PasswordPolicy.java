package com.cfap.ministrytrack.auth;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.security.SecureRandom;
import org.springframework.http.HttpStatus;

public final class PasswordPolicy {
    public static final int MIN_LENGTH = 10;
    public static final String DESCRIPTION = "Password must be at least 10 characters and include upper-case, lower-case and a digit.";
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordPolicy() { }

    public static boolean isValid(String p) {
        return p != null && p.length() >= MIN_LENGTH && p.length() <= 128
                && p.chars().anyMatch(Character::isUpperCase)
                && p.chars().anyMatch(Character::isLowerCase)
                && p.chars().anyMatch(Character::isDigit);
    }

    public static void require(String p) {
        if (!isValid(p)) throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD", DESCRIPTION);
    }

    /** Random temporary password that always satisfies the policy. */
    public static String generate() {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ", lower = "abcdefghijkmnpqrstuvwxyz", digits = "23456789";
        String all = upper + lower + digits;
        StringBuilder sb = new StringBuilder();
        sb.append(upper.charAt(RANDOM.nextInt(upper.length())));
        sb.append(lower.charAt(RANDOM.nextInt(lower.length())));
        sb.append(digits.charAt(RANDOM.nextInt(digits.length())));
        for (int i = 0; i < 11; i++) sb.append(all.charAt(RANDOM.nextInt(all.length())));
        return sb.toString();
    }
}
