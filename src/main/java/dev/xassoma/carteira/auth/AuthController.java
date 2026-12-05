package dev.xassoma.carteira.auth;

import dev.xassoma.carteira.account.Account;
import dev.xassoma.carteira.account.AccountRepository;
import dev.xassoma.carteira.common.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@Tag(name = "Auth", description = "Sign up and get a token")
public class AuthController {

    public record RegisterRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Email @Size(max = 200) String email,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record TokenResponse(String accessToken, String tokenType, long expiresIn, UUID accountId) {}

    private final UserRepository users;
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwt;
    private final Duration ttl;

    public AuthController(UserRepository users, AccountRepository accounts, PasswordEncoder passwords,
                          JwtEncoder jwt, @Value("${app.jwt.ttl}") Duration ttl) {
        this.users = users;
        this.accounts = accounts;
        this.passwords = passwords;
        this.jwt = jwt;
        this.ttl = ttl;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Operation(summary = "Create a user and their wallet, and return a token")
    public TokenResponse register(@Valid @RequestBody RegisterRequest req) {
        if (users.existsByEmailIgnoreCase(req.email())) {
            throw new ApiException(HttpStatus.CONFLICT, "email-taken", "Email already registered",
                    "There is already an account for " + req.email() + ". Log in instead.");
        }
        AppUser user = users.save(new AppUser(req.name().strip(), req.email().strip().toLowerCase(), passwords.encode(req.password())));
        Account account = accounts.save(new Account(user));
        return token(user, account);
    }

    @PostMapping("/login")
    @Transactional(readOnly = true)
    @Operation(summary = "Exchange email and password for a token")
    public TokenResponse login(@Valid @RequestBody LoginRequest req) {
        AppUser user = users.findByEmailIgnoreCase(req.email().strip())
                .filter(u -> passwords.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "bad-credentials",
                        "Wrong email or password", "Check the email and password and try again."));
        return token(user, accounts.findByOwnerId(user.getId()).orElseThrow());
    }

    private TokenResponse token(AppUser user, Account account) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("carteira-api")
                .subject(user.getId().toString())
                .claim("name", user.getName())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .build();
        String value = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new TokenResponse(value, "Bearer", ttl.toSeconds(), account.getId());
    }
}
