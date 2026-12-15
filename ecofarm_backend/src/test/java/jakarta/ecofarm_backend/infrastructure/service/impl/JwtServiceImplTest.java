package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceImplTest {

    private JwtServiceImpl jwtService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtServiceImpl();
        jwtService.init();
    }

    @Test
    void generateAccessTokenIncludesIdEmailAndRolesInPayload() {
        String token = jwtService.generateAccessToken(42L, "engineer@ecofarm.local", List.of("ENGINEER", "FARMER"));

        assertTrue(jwtService.validateToken(token));
        assertTrue(jwtService.hasTokenType(token, JwtServiceImpl.TYPE_ACCESS));
        assertEquals(42L, jwtService.getUserIdFromJwtToken(token));
        assertEquals("engineer@ecofarm.local", jwtService.getEmailFromJwtToken(token));
        assertEquals(List.of("ENGINEER", "FARMER"), jwtService.getRolesFromJwtToken(token));
    }

    @Test
    void generateAccessTokenHandlesNullRolesAsEmptyList() {
        String token = jwtService.generateAccessToken(7L, "user@ecofarm.local", null);

        assertTrue(jwtService.validateToken(token));
        assertEquals(7L, jwtService.getUserIdFromJwtToken(token));
        assertEquals("user@ecofarm.local", jwtService.getEmailFromJwtToken(token));
        assertEquals(List.of(), jwtService.getRolesFromJwtToken(token));
    }

    @Test
    void parseAccessTokenBuildsPrincipalWithoutDbLookup() {
        String token = jwtService.generateAccessToken(99L, "admin@ecofarm.local", List.of("ADMIN", "ENGINEER"));

        Optional<UserSecurityDetailsPrincipal> parsed = jwtService.parseAccessToken(token);

        assertTrue(parsed.isPresent());
        assertEquals(99L, parsed.get().getId());
        assertEquals("admin@ecofarm.local", parsed.get().getEmail());
        assertEquals(Set.of("ADMIN", "ENGINEER"), parsed.get().getRoles());
    }

    @Test
    void parseAccessTokenRejectsNonAccessOrLegacyOrInvalidTokens() {
        String refreshToken = jwtService.generateRefreshToken("admin@ecofarm.local");
        String legacyAccessWithoutId = jwtService.generateAccessToken("admin@ecofarm.local");

        assertTrue(jwtService.parseAccessToken(refreshToken).isEmpty());
        assertTrue(jwtService.parseAccessToken(legacyAccessWithoutId).isEmpty());
        assertTrue(jwtService.parseAccessToken("not-a-jwt").isEmpty());
        assertTrue(jwtService.parseAccessToken(null).isEmpty());
    }
}
