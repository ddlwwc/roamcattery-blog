package com.roamcattery.blog.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.roamcattery.blog.post.SettingService;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    @Test
    void tokenSurvivesRestartWithPersistedSecret() {
        Map<String, String> store = new HashMap<>();
        SettingService settings = mock(SettingService.class);
        when(settings.get(anyString())).thenAnswer(inv -> store.get(inv.getArgument(0)));
        doAnswer(inv -> {
            store.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(settings).put(anyString(), anyString());

        JwtService jwt = new JwtService(settings, "", 365);
        String token = jwt.createToken();
        assertTrue(jwt.isValid(token));
        assertFalse(jwt.isValid(token + "tampered"));
        assertFalse(jwt.isValid("not-a-token"));
        assertNotNull(store.get("jwt.secret"));

        JwtService restarted = new JwtService(settings, "", 365);
        assertTrue(restarted.isValid(token));

        JwtService otherKey = new JwtService(settings, "another-secret", 365);
        assertFalse(otherKey.isValid(token));
    }

    @Test
    void cookieIsHttpOnlySameSiteLaxAndLongLived() {
        SettingService settings = mock(SettingService.class);
        JwtService jwt = new JwtService(settings, "test-secret", 30);
        String cookie = jwt.issueCookie("abc");
        assertTrue(cookie.contains("blog_admin_token=abc"));
        assertTrue(cookie.contains("HttpOnly"));
        assertFalse(cookie.contains("Secure"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Max-Age=2592000"));
        assertTrue(jwt.clearCookie().contains("Max-Age=0"));
    }

    @Test
    void cookieIsSecureWhenSiteUrlUsesHttps() {
        SettingService settings = mock(SettingService.class);
        JwtService jwt = new JwtService(settings, "test-secret", 30, "https://new.roamcattery.com");
        assertTrue(jwt.issueCookie("abc").contains("Secure"));
        assertTrue(jwt.clearCookie().contains("Secure"));
    }
}
