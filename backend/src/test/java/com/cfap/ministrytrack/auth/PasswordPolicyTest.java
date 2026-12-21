package com.cfap.ministrytrack.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordPolicyTest {
    @Test
    void rejectsWeakPasswords() {
        assertThat(PasswordPolicy.isValid(null)).isFalse();
        assertThat(PasswordPolicy.isValid("Short1a")).isFalse();
        assertThat(PasswordPolicy.isValid("alllowercase123")).isFalse();
        assertThat(PasswordPolicy.isValid("ALLUPPERCASE123")).isFalse();
        assertThat(PasswordPolicy.isValid("NoDigitsHereAtAll")).isFalse();
    }

    @Test
    void acceptsStrongPasswordsAndGeneratedOnesAlwaysComply() {
        assertThat(PasswordPolicy.isValid("Str0ngPassw0rd")).isTrue();
        for (int i = 0; i < 200; i++) assertThat(PasswordPolicy.isValid(PasswordPolicy.generate())).isTrue();
    }
}
