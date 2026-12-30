package com.roamcattery.blog.config;

import com.roamcattery.blog.post.SettingService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    public static final String COOKIE_NAME = "blog_admin_token";
    private static final String KEY_SECRET = "jwt.secret";

    private final SettingService settings;
    private final String configuredSecret;
    private final long expireDays;
    private final boolean secureCookie;
    private volatile SecretKey signingKey;

    @Autowired
    public JwtService(SettingService settings,
                      @Value("${blog.jwt.secret:}") String configuredSecret,
                      @Value("${blog.jwt.expire-days:365}") long expireDays,
                      @Value("${blog.site-url:http://localhost:8080}") String siteUrl) {
        this.settings = settings;
        this.configuredSecret = configuredSecret == null ? "" : configuredSecret.trim();
        this.expireDays = Math.max(1, expireDays);
        this.secureCookie = siteUrl != null && siteUrl.trim().toLowerCase(java.util.Locale.ROOT).startsWith("https://");
    }

    public JwtService(SettingService settings, String configuredSecret, long expireDays) {
        this(settings, configuredSecret, expireDays, "http://localhost:8080");
    }

    public String createToken() {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject("admin")
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofDays(expireDays))))
                .signWith(secretKey())
                .compact();
    }

    public boolean isValid(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return "admin".equals(claims.getSubject());
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public boolean isAuthenticated(HttpServletRequest request) {
        return isValid(readToken(request));
    }

    public String readToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public String issueCookie(String token) {
        return ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ofDays(expireDays))
                .build()
                .toString();
    }

    public String clearCookie() {
        return ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ZERO)
                .build()
                .toString();
    }

    private SecretKey secretKey() {
        SecretKey key = signingKey;
        if (key == null) {
            synchronized (this) {
                key = signingKey;
                if (key == null) {
                    String secret = configuredSecret;
                    if (secret.isBlank()) {
                        secret = settings.get(KEY_SECRET);
                        if (secret == null || secret.isBlank()) {
                            secret = generateSecret();
                            settings.put(KEY_SECRET, secret);
                        }
                    }
                    try {
                        byte[] material = MessageDigest.getInstance("SHA-256")
                                .digest(secret.getBytes(StandardCharsets.UTF_8));
                        key = Keys.hmacShaKeyFor(material);
                    } catch (NoSuchAlgorithmException e) {
                        throw new IllegalStateException("无法初始化 JWT 密钥", e);
                    }
                    signingKey = key;
                }
            }
        }
        return key;
    }

    private static String generateSecret() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
