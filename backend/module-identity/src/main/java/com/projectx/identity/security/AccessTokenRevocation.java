package com.projectx.identity.security;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Makes logout, password reset and account deactivation take effect immediately for access tokens,
 * not just refresh tokens (security report SEC-01). Access tokens stay stateless JWTs; per user we
 * keep one Redis value, "every token issued before this instant is dead", written by
 * {@link #revokeAllIssuedBefore}. It only has to live as long as the longest-lived access token,
 * so the key expires after the access-token TTL and Redis never accumulates entries.
 *
 * <p>Tokens carry an {@code iat_ms} claim (see TokenService) because {@code iat} is whole seconds:
 * with second precision, a token issued by an immediate re-login in the same second as the logout
 * would be indistinguishable from the token that was just revoked. Older tokens without the claim
 * fall back to {@code iat * 1000}, which errs toward rejecting them.
 *
 * <p>If Redis is unreachable this fails open (logs and accepts), matching the rest of the app's
 * Redis usage. The exposure is then the pre-existing 15-minute window, not a lockout of every user.
 */
@Component
public class AccessTokenRevocation implements OAuth2TokenValidator<Jwt> {

    static final String ISSUED_AT_MILLIS_CLAIM = "iat_ms";
    private static final Logger log = LoggerFactory.getLogger(AccessTokenRevocation.class);
    private static final OAuth2Error REVOKED = new OAuth2Error("invalid_token", "Token has been revoked", null);

    private final StringRedisTemplate redis;
    private final Duration keyTtl;

    public AccessTokenRevocation(StringRedisTemplate redis, JwtProperties jwtProperties) {
        this.redis = redis;
        // A minute of slack for clock skew between instances.
        this.keyTtl = jwtProperties.getAccessTokenTtl().plusMinutes(1);
    }

    public void revokeAllIssuedBefore(Long userId, Instant cutoff) {
        try {
            redis.opsForValue().set(key(userId), String.valueOf(cutoff.toEpochMilli()), keyTtl);
        } catch (RuntimeException e) {
            log.warn("Could not record access-token revocation for user {} - outstanding tokens stay valid until expiry", userId, e);
        }
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        Long userId = parseUserId(jwt.getSubject());
        if (userId == null) {
            return OAuth2TokenValidatorResult.success();
        }
        String cutoff;
        try {
            cutoff = redis.opsForValue().get(key(userId));
        } catch (RuntimeException e) {
            log.warn("Redis unavailable for access-token revocation check - accepting token", e);
            return OAuth2TokenValidatorResult.success();
        }
        if (cutoff == null) {
            return OAuth2TokenValidatorResult.success();
        }
        return issuedAtMillis(jwt) < Long.parseLong(cutoff)
                ? OAuth2TokenValidatorResult.failure(REVOKED)
                : OAuth2TokenValidatorResult.success();
    }

    private static long issuedAtMillis(Jwt jwt) {
        Object claim = jwt.getClaims().get(ISSUED_AT_MILLIS_CLAIM);
        if (claim instanceof Number number) {
            return number.longValue();
        }
        Instant issuedAt = jwt.getIssuedAt();
        return issuedAt == null ? Long.MIN_VALUE : issuedAt.toEpochMilli();
    }

    private static Long parseUserId(String subject) {
        try {
            return subject == null ? null : Long.valueOf(subject);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String key(Long userId) {
        return "auth:access-revoked-before:" + userId;
    }
}
