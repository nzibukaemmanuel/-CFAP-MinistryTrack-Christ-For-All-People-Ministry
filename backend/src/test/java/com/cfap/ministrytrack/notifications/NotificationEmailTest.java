package com.cfap.ministrytrack.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.auth.AuthProperties;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class NotificationEmailTest extends IntegrationTestBase {
    @Autowired JdbcTemplate jdbc;
    @Autowired com.cfap.ministrytrack.settings.SettingsService settings;

    private void masterSwitch(boolean on) {
        jdbc.update("update system_settings set setting_value = ? where setting_key = 'notifications.email_enabled'", String.valueOf(on));
    }

    @SuppressWarnings("unchecked")
    private NotificationMailer mailer(JavaMailSender sender, boolean enabled) {
        ObjectProvider<JavaMailSender> p = mock(ObjectProvider.class);
        org.mockito.Mockito.when(p.getIfAvailable()).thenReturn(sender);
        AuthProperties props = mock(AuthProperties.class);
        org.mockito.Mockito.when(props.mailEnabled()).thenReturn(enabled);
        org.mockito.Mockito.when(props.mailFrom()).thenReturn("no-reply@example.org");
        org.mockito.Mockito.when(props.appBaseUrl()).thenReturn("https://ministry.example.org");
        return new NotificationMailer(p, props, jdbc, settings);
    }

    @Test
    void emailCarriesOnlyTheTitleAndALinkAndRespectsTheOptOut() throws Exception {
        User u = createUser("MINISTRY_LEADER");
        String token = token(u);
        masterSwitch(true);
        JavaMailSender sender = mock(JavaMailSender.class);
        NotificationMailer m = mailer(sender, true);

        m.deliver(u.getId(), "Budget approved");
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly(u.getEmail());
        assertThat(sent.getValue().getText()).contains("https://ministry.example.org/notifications").doesNotContain("RWF");

        // opting out through the API stops delivery
        mvc.perform(put("/api/v1/notifications/preferences").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON).content("{\"emailEnabled\":false}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        String prefs = mvc.perform(get("/api/v1/notifications/preferences").header("Authorization", bearer(token))).andReturn().getResponse().getContentAsString();
        assertThat((Boolean) JsonPath.read(prefs, "$.data.emailEnabled")).isFalse();
        JavaMailSender second = mock(JavaMailSender.class);
        mailer(second, true).deliver(u.getId(), "Budget approved");
        verify(second, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void theAdministratorsMasterSwitchStopsAllEmail() {
        User u = createUser("MINISTRY_LEADER");
        masterSwitch(false);
        JavaMailSender sender = mock(JavaMailSender.class);
        mailer(sender, true).deliver(u.getId(), "Anything");
        verify(sender, never()).send(any(SimpleMailMessage.class));
        masterSwitch(true);
        mailer(sender, true).deliver(u.getId(), "Anything");
        verify(sender).send(any(SimpleMailMessage.class));
        masterSwitch(false);
    }

    @Test
    void nothingIsSentWhileEmailIsNotConfigured() {
        User u = createUser("MINISTRY_LEADER");
        JavaMailSender sender = mock(JavaMailSender.class);
        mailer(sender, false).afterCommit(u.getId(), "Anything");
        verify(sender, never()).send(any(SimpleMailMessage.class));
    }
}
