package com.cfap.ministrytrack.auth;

import com.cfap.ministrytrack.roles.Permission;
import com.cfap.ministrytrack.roles.Role;
import com.cfap.ministrytrack.users.User;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    static final String ISSUER = "cfap-ministrytrack";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthProperties props;
    private final SecretKey key;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public TokenService(AuthProperties props) {
        this.props = props;
        byte[] secret;
        if (props.jwtSecret() == null || props.jwtSecret().isBlank()) {
            // Dev convenience only: an ephemeral key (sessions end on restart). The prod profile requires JWT_SECRET.
            secret = new byte[48];
            RANDOM.nextBytes(secret);
        } else {
            secret = props.jwtSecret().getBytes(StandardCharsets.UTF_8);
            if (secret.length < 32) throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
        }
        this.key = new SecretKeySpec(secret, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    public JwtDecoder decoder() { return decoder; }

    public String issueAccessToken(User u) { return issueAccessToken(u, false); }

    /** @param mfaSetupRequired the church requires two-step sign-in and this person has not set it up: only the setup endpoints work */
    public String issueAccessToken(User u, boolean mfaSetupRequired) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER).issuedAt(now).expiresAt(now.plus(props.accessTokenTtl()))
                .subject(u.getId().toString()).claim("email", u.getEmail())
                .claim("roles", u.getRoles().stream().map(Role::getCode).sorted().toList())
                .claim("perms", u.getRoles().stream().flatMap(r -> r.getPermissions().stream()).map(Permission::getCode)
                        .distinct().sorted().toList())
                .claim("mcp", u.isMustChangePassword())
                .claim("mfr", mfaSetupRequired)
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    public long accessTtlSeconds() { return props.accessTokenTtl().toSeconds(); }

    /** 256-bit opaque URL-safe token. Only its SHA-256 hash is ever stored. */
    public static String newOpaqueToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
