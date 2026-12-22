package com.cfap.ministrytrack.engagement;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/** Checks and normalises the one way a visitor can be reached: an email address or a phone number. */
final class Contacts {
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9][0-9 ()-]{5,19}$");

    private Contacts() { }

    static String normalise(String raw, boolean required) {
        String c = raw == null ? "" : raw.trim();
        if (c.isEmpty()) {
            if (required) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CONTACT_REQUIRED", "Enter an email address or a phone number");
            return null;
        }
        if (EMAIL.matcher(c).matches() && c.length() <= 160) return c.toLowerCase();
        if (PHONE.matcher(c).matches()) return c.replaceAll("[ ()-]", "");
        throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CONTACT_INVALID", "Enter a valid email address or phone number");
    }
}
