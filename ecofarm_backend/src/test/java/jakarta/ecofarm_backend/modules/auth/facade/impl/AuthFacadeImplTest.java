package jakarta.ecofarm_backend.modules.auth.facade.impl;

import jakarta.ecofarm_backend.common.constant.SecurityConstant;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.JwtInvalidException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.RefreshToken;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Role;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.EmailService;
import jakarta.ecofarm_backend.infrastructure.service.JwtService;
import jakarta.ecofarm_backend.infrastructure.service.RefreshTokenService;
import jakarta.ecofarm_backend.infrastructure.service.RoleService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.modules.auth.dto.ChangePasswordRequest;
import jakarta.ecofarm_backend.modules.auth.dto.ForgotPasswordRequest;
import jakarta.ecofarm_backend.modules.auth.dto.LoginRequest;
import jakarta.ecofarm_backend.modules.auth.dto.ProfileResponse;
import jakarta.ecofarm_backend.modules.auth.dto.ResendActivationRequest;
import jakarta.ecofarm_backend.modules.auth.dto.SignupRequest;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class AuthFacadeImplTest {
    private AuthFacadeImpl facade;
    private User user;
    private Cookie[] cookies;
    private final List<String> cookiesAdded = new ArrayList<>();
    private final Map<String, RefreshToken> storedTokens = new LinkedHashMap<>();
    private final List<String> emailsSent = new ArrayList<>();
    private boolean userExists;
    private final AtomicInteger tokenCounter = new AtomicInteger(1);

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @BeforeEach
    void setUp() {
        user = User.builder().id(1L).email("admin@ecofarm.local").fullName("Admin")
                .password(jakarta.ecofarm_backend.common.util.PasswordEncoderUtil.encode("admin123")).isActive(true)
                .roles(Arrays.stream(RoleEnum.values())
                        .<Role>map(r -> Role.builder().roleName(r).build()).toList())
                .build();
        cookies = null;
        cookiesAdded.clear();
        storedTokens.clear();
        emailsSent.clear();
        userExists = true;
        tokenCounter.set(1);

        facade = new AuthFacadeImpl();
        inject(facade, "userService", proxy(UserService.class, (p, m, a) -> switch (m.getName()) {
            case "findByEmailAndFetchRoles", "findByEmail" -> userExists ? Optional.of(user) : Optional.empty();
            case "hasUserByEmail" -> userExists;
            case "save" -> a[0];
            default -> throw new AssertionError("Unexpected UserService: " + m.getName());
        }));
        inject(facade, "jwtService", proxy(JwtService.class, (p, m, a) -> switch (m.getName()) {
            case "validateToken", "hasTokenType" -> true;
            case "getEmailFromJwtToken" -> user.getEmail();
            case "generateAccessToken" -> "access-" + tokenCounter.getAndIncrement();
            case "generateRefreshToken" -> "refresh-" + tokenCounter.getAndIncrement();
            case "generateAccountActivationToken" -> "activation-token";
            case "generateForgotPasswordToken" -> "forgot-token";
            default -> throw new AssertionError("Unexpected JwtService: " + m.getName());
        }));
        inject(facade, "refreshTokenService", proxy(RefreshTokenService.class, (p, m, a) -> switch (m.getName()) {
            case "findByTokenHash" -> Optional.ofNullable(storedTokens.get((String) a[0]));
            case "save" -> {
                RefreshToken rt = (RefreshToken) a[0];
                storedTokens.put(rt.getTokenHash(), rt);
                yield rt;
            }
            case "revokeFamily" -> {
                String fam = (String) a[0];
                long revokedAt = (Long) a[1];
                int count = 0;
                for (RefreshToken rt : storedTokens.values()) {
                    if (fam.equals(rt.getFamilyId()) && !rt.isRevoked()) {
                        rt.setRevoked(true);
                        rt.setRevokedAt(revokedAt);
                        count++;
                    }
                }
                yield count;
            }
            case "revokeAllForUser" -> {
                Long uid = (Long) a[0];
                long revokedAt = (Long) a[1];
                int count = 0;
                for (RefreshToken rt : storedTokens.values()) {
                    if (rt.getUser() != null && uid.equals(rt.getUser().getId()) && !rt.isRevoked()) {
                        rt.setRevoked(true);
                        rt.setRevokedAt(revokedAt);
                        count++;
                    }
                }
                yield count;
            }
            default -> throw new AssertionError("Unexpected RefreshTokenService: " + m.getName());
        }));
        inject(facade, "emailService", proxy(EmailService.class, (p, m, a) -> {
            emailsSent.add(m.getName() + ":" + a[0]);
            return null;
        }));
        jakarta.ecofarm_backend.common.util.CookieBuilderUtil cookieBuilder =
                new jakarta.ecofarm_backend.common.util.CookieBuilderUtil();
        inject(cookieBuilder, "secure", Boolean.FALSE);
        inject(cookieBuilder, "sameSite", "Lax");
        inject(facade, "cookieBuilder", cookieBuilder);
        inject(facade, "accessMaxAge", 900);
        inject(facade, "refreshMaxAge", 604800);
        inject(facade, "forgotPasswordMaxAge", 300);
        inject(facade, "backendActivateUserUrl", "http://localhost:8080/api/v1/auths/activation");
        inject(facade, "backendForgotPasswordVerify", "http://localhost:8080/api/v1/auths/forgot-password/verify-token");
        inject(facade, "servletResponse", proxy(HttpServletResponse.class, (p, m, a) -> {
            if ("addHeader".equals(m.getName())) cookiesAdded.add(String.valueOf(a[1]));
            return null;
        }));
        inject(facade, "servletRequest", proxy(HttpServletRequest.class, (p, m, a) -> switch (m.getName()) {
            case "getCookies" -> cookies;
            case "getHeader" -> null;
            case "getRemoteAddr" -> "127.0.0.1";
            default -> throw new AssertionError("Unexpected HttpServletRequest: " + m.getName());
        }));
        inject(facade, "currentUser", new CurrentUserUtil() {
            @Override
            public UserSecurityDetailsPrincipal get() {
                return UserSecurityDetailsPrincipal.builder().id(1L).email(user.getEmail())
                        .roles(Set.of("ADMIN")).build();
            }
        });
        inject(facade, "roleService", proxy(RoleService.class, (p, m, a) ->
                "findByRoleEnum".equals(m.getName()) ? Optional.of(Role.builder().roleName(RoleEnum.USER).build()) : null));
    }

    @Test
    void loginSetsTwoCookiesAndPersistsRefreshTokenForValidCredentials() {
        BaseResponse<Boolean> response = facade.login(new LoginRequest("  ADMIN@ecofarm.local ", "admin123"));
        assertTrue(response.getData());
        assertEquals(2, cookiesAdded.size());
        assertTrue(cookiesAdded.get(0).contains(SecurityConstant.ACCESS_TOKEN_COOKIE_NAME));
        assertTrue(cookiesAdded.get(1).contains(SecurityConstant.REFRESH_TOKEN_COOKIE_NAME));
        assertEquals(1, storedTokens.size());
        RefreshToken saved = storedTokens.values().iterator().next();
        assertFalse(saved.isRevoked());
        assertNotNull(saved.getFamilyId());
    }

    @Test
    void loginRejectsWrongPassword() {
        PermissionDeniedException ex = assertThrows(PermissionDeniedException.class,
                () -> facade.login(new LoginRequest(user.getEmail(), "wrong")));
        assertEquals(ErrorCode.PASSWORD_OR_EMAIL_INVALID.getCode(), ex.getCode());
        assertTrue(cookiesAdded.isEmpty());
    }

    @Test
    void loginRequiresActiveUser() {
        user.setActive(false);
        assertThrows(EntityNotFoundException.class,
                () -> facade.login(new LoginRequest(user.getEmail(), "admin123")));
    }

    @Test
    void refreshWithMissingRefreshCookieIsRejected() {
        cookies = new Cookie[]{new Cookie(SecurityConstant.ACCESS_TOKEN_COOKIE_NAME, "access")};
        assertThrows(JwtInvalidException.class, facade::refreshToken);
    }

    @Test
    void refreshWithNullCookiesThrowsJwtInvalid() {
        cookies = null;
        assertThrows(JwtInvalidException.class, facade::refreshToken);
    }

    @Test
    void refreshRotatesTokenWithinFamilyAndSetsBothCookies() {
        RefreshToken existing = RefreshToken.builder()
                .user(user)
                .tokenHash(sha256("refresh"))
                .familyId("fam-1")
                .expiresAt(System.currentTimeMillis() + 60_000L)
                .revoked(false)
                .build();
        storedTokens.put(existing.getTokenHash(), existing);

        cookies = new Cookie[]{new Cookie(SecurityConstant.REFRESH_TOKEN_COOKIE_NAME, "refresh")};
        assertTrue(facade.refreshToken().getData());
        assertEquals(2, cookiesAdded.size());
        assertTrue(cookiesAdded.get(0).contains(SecurityConstant.ACCESS_TOKEN_COOKIE_NAME));
        assertTrue(cookiesAdded.get(1).contains(SecurityConstant.REFRESH_TOKEN_COOKIE_NAME));
        assertTrue(existing.isRevoked());
        assertNotNull(existing.getReplacedByHash());
        assertEquals(2, storedTokens.size());
        RefreshToken rotated = storedTokens.get(existing.getReplacedByHash());
        assertNotNull(rotated);
        assertEquals("fam-1", rotated.getFamilyId());
        assertFalse(rotated.isRevoked());
    }

    @Test
    void reusingRevokedRefreshTokenRevokesEntireFamily() {
        RefreshToken reused = RefreshToken.builder()
                .user(user)
                .tokenHash(sha256("stale-refresh"))
                .familyId("fam-9")
                .expiresAt(System.currentTimeMillis() + 60_000L)
                .revoked(true)
                .build();
        RefreshToken activeSibling = RefreshToken.builder()
                .user(user)
                .tokenHash(sha256("current-refresh"))
                .familyId("fam-9")
                .expiresAt(System.currentTimeMillis() + 60_000L)
                .revoked(false)
                .build();
        storedTokens.put(reused.getTokenHash(), reused);
        storedTokens.put(activeSibling.getTokenHash(), activeSibling);

        cookies = new Cookie[]{new Cookie(SecurityConstant.REFRESH_TOKEN_COOKIE_NAME, "stale-refresh")};
        assertThrows(JwtInvalidException.class, facade::refreshToken);
        assertTrue(activeSibling.isRevoked());
    }

    @Test
    void logoutRevokesRefreshTokenFamilyAndClearsCookies() {
        RefreshToken rt = RefreshToken.builder()
                .user(user)
                .tokenHash(sha256("refresh-logout"))
                .familyId("fam-logout")
                .expiresAt(System.currentTimeMillis() + 60_000L)
                .revoked(false)
                .build();
        storedTokens.put(rt.getTokenHash(), rt);

        cookies = new Cookie[]{new Cookie(SecurityConstant.REFRESH_TOKEN_COOKIE_NAME, "refresh-logout")};
        assertTrue(facade.logout().getData());
        assertTrue(rt.isRevoked());
        assertEquals(2, cookiesAdded.size());
    }

    @Test
    void forgotPasswordReturnsSuccessWithoutSendingEmailForUnknownAddress() {
        userExists = false;
        BaseResponse<Boolean> res = facade.forgotPassword(new ForgotPasswordRequest("missing@ecofarm.local"));
        assertTrue(res.getData());
        assertTrue(emailsSent.isEmpty());
    }

    @Test
    void resendActivationSendsEmailOnlyWhenAccountInactive() {
        user.setActive(false);
        assertTrue(facade.resendActivation(new ResendActivationRequest("ADMIN@ecofarm.local")).getData());
        assertEquals(1, emailsSent.size());

        emailsSent.clear();
        user.setActive(true);
        assertTrue(facade.resendActivation(new ResendActivationRequest("admin@ecofarm.local")).getData());
        assertTrue(emailsSent.isEmpty());
    }

    @Test
    void changePasswordRevokesUserRefreshTokens() {
        RefreshToken rt = RefreshToken.builder()
                .user(user)
                .tokenHash(sha256("active-token"))
                .familyId("fam-cp")
                .expiresAt(System.currentTimeMillis() + 60_000L)
                .revoked(false)
                .build();
        storedTokens.put(rt.getTokenHash(), rt);

        assertTrue(facade.changePassword(new ChangePasswordRequest("NewPass123", "NewPass123")).getData());
        assertTrue(rt.isRevoked());
        assertEquals(2, cookiesAdded.size());
    }

    @Test
    void profileExposesAFlatRoleListOfAllSixRoles() {
        ProfileResponse profile = facade.findProfile().getData();
        assertEquals(user.getEmail(), profile.getEmail());
        assertEquals(6, profile.getRole().size());
        assertTrue(profile.getRole().contains(RoleEnum.QUALITY_CONTROL));
        assertFalse(profile.getRole().stream().anyMatch(r -> r.name().startsWith("ROLE_")));
    }

    @Test
    void signupRejectsPasswordMismatch() {
        PermissionDeniedException ex = assertThrows(PermissionDeniedException.class, () -> facade.signup(
                new SignupRequest("New", "new@ecofarm.local", "p1", "p2")));
        assertEquals(ErrorCode.PASSWORD_NOT_MATCH.getCode(), ex.getCode());
    }
}
