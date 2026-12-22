package com.cfap.ministrytrack.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class SettingsApiTest extends IntegrationTestBase {
    private int save(String token, String body) throws Exception {
        var b = put("/api/v1/settings").contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) b.header("Authorization", bearer(token));
        return mvc.perform(b).andReturn().getResponse().getStatus();
    }

    private static String form(String color, String currency) { return form(color, currency, "null", "null"); }

    private static String form(String color, String currency, String email, String approval) {
        return "{\"appName\":\"CFAP MinistryTrack\",\"churchName\":\"Christ For All People Ministry\",\"churchAbbreviation\":\"CFAP\",\"primaryColor\":\"" + color
                + "\",\"accentColor\":\"#B8892F\",\"currency\":\"" + currency + "\",\"emailNotifications\":" + email + ",\"defaultRequiresApproval\":" + approval + "}";
    }

    @Test
    void onlyTheAdministratorChangesSettingsAndInputIsValidated() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN")), pastor = token(createUser("PASTOR"));
        assertThat(save(null, form("#1D3461", "RWF"))).isEqualTo(401);
        assertThat(save(pastor, form("#1D3461", "RWF"))).isEqualTo(403);
        assertThat(mvc.perform(get("/api/v1/settings").header("Authorization", bearer(pastor))).andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(save(admin, form("blue", "RWF"))).isEqualTo(400);
        assertThat(save(admin, form("#1D3461", "RWANDA"))).isEqualTo(400);
        assertThat(save(admin, form("#1D3461", "usd"))).isEqualTo(200);
        String branding = mvc.perform(get("/api/v1/public/branding")).andReturn().getResponse().getContentAsString();
        assertThat(branding).contains("USD");
        assertThat(save(admin, form("#1D3461", "RWF"))).isEqualTo(200);
    }

    @Test
    void theDefaultApprovalSettingDecidesHowNewActivitiesAreRouted() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        try {
            assertThat(save(admin, form("#1D3461", "RWF", "false", "false"))).isEqualTo(200);
            String view = mvc.perform(get("/api/v1/settings").header("Authorization", bearer(admin))).andReturn().getResponse().getContentAsString();
            assertThat(view).contains("\"defaultRequiresApproval\":false").contains("\"emailNotifications\":false");
            assertThat(settings.flag("approval.default_requires_church_approval", true)).isFalse();
            // an omitted switch leaves the stored value alone
            assertThat(save(admin, form("#1D3461", "RWF"))).isEqualTo(200);
            assertThat(settings.flag("approval.default_requires_church_approval", true)).isFalse();
        } finally {
            save(admin, form("#1D3461", "RWF", "false", "true"));
        }
        assertThat(settings.flag("approval.default_requires_church_approval", false)).isTrue();
    }

    @org.springframework.beans.factory.annotation.Autowired SettingsService settings;
}
