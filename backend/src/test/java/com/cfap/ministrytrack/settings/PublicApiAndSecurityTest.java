package com.cfap.ministrytrack.settings;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PublicApiAndSecurityTest {

    @Autowired MockMvc mvc;

    @Test
    void brandingIsPublicAndComesFromDatabase() throws Exception {
        mvc.perform(get("/api/v1/public/branding"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.churchAbbreviation").value("CFAP"))
                .andExpect(jsonPath("$.data.currency").value("RWF"));
    }

    @Test
    void protectedEndpointsReturnJson401WithoutCredentials() throws Exception {
        mvc.perform(get("/api/v1/ministries"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void securityHeadersAreApplied() throws Exception {
        mvc.perform(get("/api/v1/public/branding"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Frame-Options", "DENY"));
    }

    @Test
    void healthEndpointIsOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
