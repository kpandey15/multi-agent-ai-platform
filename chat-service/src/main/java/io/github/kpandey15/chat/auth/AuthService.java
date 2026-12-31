package io.github.kpandey15.chat.auth;

import io.github.kpandey15.chat.ApiException;
import io.github.kpandey15.chat.AppProperties;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    /** BCrypt ignores or rejects anything beyond this. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final AppProperties properties;
    private final String unknownUserHash;

    public AuthService(UserRepository users, PasswordEncoder passwords, JwtEncoder tokens, AppProperties properties) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.properties = properties;
        this.unknownUserHash = passwords.encode("no-such-user");
    }

    public Session register(String name, String email, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "That password is too long");
        }
        User user = new User(null, name.strip(), normalize(email), passwords.encode(password), Instant.now());
        try {
            return sessionFor(users.insert(user));
        } catch (DuplicateKeyException e) {
            // The unique index decides, so two simultaneous sign-ups cannot both succeed.
            throw new ApiException(HttpStatus.CONFLICT, "An account with this email already exists");
        }
    }

    public Session login(String email, String password) {
        User user = users.findByEmail(normalize(email)).orElse(null);
        // Hash even for unknown emails, so response time does not reveal who has an account.
        boolean matches = passwords.matches(password, user == null ? unknownUserHash : user.passwordHash());
        if (user == null || !matches) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
        }
        return sessionFor(user);
    }

    private Session sessionFor(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.id())
                .issuedAt(now)
                .expiresAt(now.plus(properties.tokenTtl()))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = tokens.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new Session(token, user.name(), user.email());
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public record Session(String token, String name, String email) {
    }
}
