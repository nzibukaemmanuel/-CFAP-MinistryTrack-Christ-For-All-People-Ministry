package com.cfap.ministrytrack;

import com.cfap.ministrytrack.auth.LoginRateLimiter;
import com.cfap.ministrytrack.roles.RoleRepository;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestBase {
    protected static final String PASSWORD = "Str0ngPassw0rd";

    @Autowired protected MockMvc mvc;
    @Autowired protected UserRepository users;
    @Autowired protected RoleRepository roles;
    @Autowired protected PasswordEncoder encoder;
    @Autowired protected LoginRateLimiter limiter;

    @BeforeEach
    void resetRateLimiter() { limiter.reset(); }

    protected User createUser(String roleCode) { return createUser(roleCode, false); }

    protected User createUser(String roleCode, boolean mustChange) {
        User u = new User("t-" + UUID.randomUUID() + "@example.org", encoder.encode(PASSWORD), "Test", "User", null);
        u.setMustChangePassword(mustChange);
        u.getRoles().addAll(roles.findByCodeIn(List.of(roleCode)));
        return users.save(u);
    }

    protected MvcResult login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")).andReturn();
    }

    protected String token(User u) throws Exception {
        return JsonPath.read(login(u.getEmail(), PASSWORD).getResponse().getContentAsString(), "$.data.accessToken");
    }

    protected static String bearer(String token) { return "Bearer " + token; }

    protected MockHttpServletRequestBuilder withRefresh(MockHttpServletRequestBuilder b, Cookie c) {
        return b.cookie(c).header("X-CFAP-CSRF", "1");
    }
}
