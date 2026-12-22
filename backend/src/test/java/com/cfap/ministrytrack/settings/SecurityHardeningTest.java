package com.cfap.ministrytrack.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Cross-cutting security checks that must keep holding as modules are added. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityHardeningTest {

    @Autowired MockMvc mvc;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    private static boolean isPublic(String path, HttpMethod method) {
        if (path.startsWith("/api/v1/public/")) return true;
        return method == HttpMethod.POST && List.of("/api/v1/auth/login", "/api/v1/auth/mfa/verify", "/api/v1/auth/refresh", "/api/v1/auth/logout",
                "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password").contains(path);
    }

    @Test
    void everyApiEndpointRejectsAnonymousCallers() throws Exception {
        List<String> exposed = new ArrayList<>();
        int checked = 0;
        for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
            var patterns = info.getPathPatternsCondition();
            if (patterns == null) continue;
            for (String pattern : patterns.getPatternValues()) {
                if (!pattern.startsWith("/api/")) continue;
                String path = pattern.replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
                for (var m : info.getMethodsCondition().getMethods()) {
                    HttpMethod method = HttpMethod.valueOf(m.name());
                    if (isPublic(path, method)) continue;
                    checked++;
                    int s = mvc.perform(request(method, path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                            .andReturn().getResponse().getStatus();
                    if (s != 401) exposed.add(method + " " + pattern + " -> " + s);
                }
            }
        }
        assertThat(checked).as("endpoints inspected").isGreaterThan(50);
        assertThat(exposed).as("endpoints reachable without authentication").isEmpty();
    }

    @Test
    void preflightFromAnUnknownOriginIsRefused() throws Exception {
        mvc.perform(options("/api/v1/ministries")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }

    @Test
    void malformedBodiesDoNotLeakInternals() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("Exception", "at com.", "org.springframework", "tools.jackson");
    }

    @Test
    void unknownRoutesAreNotServedAnonymously() throws Exception {
        int s = mvc.perform(get("/actuator/env")).andReturn().getResponse().getStatus();
        assertThat(s).isIn(401, 403, 404);
        int h = mvc.perform(get("/actuator/heapdump")).andReturn().getResponse().getStatus();
        assertThat(h).isIn(401, 403, 404);
    }
}
