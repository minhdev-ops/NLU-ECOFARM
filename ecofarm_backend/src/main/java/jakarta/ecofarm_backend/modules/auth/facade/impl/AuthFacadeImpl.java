package jakarta.ecofarm_backend.modules.auth.facade.impl;

import jakarta.ecofarm_backend.common.constant.SecurityConstant;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.InternalServerException;
import jakarta.ecofarm_backend.common.exception.JwtInvalidException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.util.CookieBuilderUtil;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.common.util.PasswordEncoderUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.RefreshToken;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Role;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.EmailService;
import jakarta.ecofarm_backend.infrastructure.service.JwtService;
import jakarta.ecofarm_backend.infrastructure.service.RefreshTokenService;
import jakarta.ecofarm_backend.infrastructure.service.RoleService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.infrastructure.service.impl.JwtServiceImpl;
import jakarta.ecofarm_backend.modules.auth.dto.ChangePasswordRequest;
import jakarta.ecofarm_backend.modules.auth.dto.ForgotPasswordRequest;
import jakarta.ecofarm_backend.modules.auth.dto.LoginRequest;
import jakarta.ecofarm_backend.modules.auth.dto.ProfileResponse;
import jakarta.ecofarm_backend.modules.auth.dto.ResendActivationRequest;
import jakarta.ecofarm_backend.modules.auth.dto.SignupRequest;
import jakarta.ecofarm_backend.modules.auth.facade.AuthFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class AuthFacadeImpl implements AuthFacade {

    @Inject
    private UserService userService;

    @Inject
    private JwtService jwtService;

    @Inject
    private RefreshTokenService refreshTokenService;

    @Inject
    private RoleService roleService;

    @Inject
    private EmailService emailService;

    @Inject
    private CookieBuilderUtil cookieBuilder;

    @Inject
    private HttpServletResponse servletResponse;

    @Inject
    private HttpServletRequest servletRequest;

    @Inject
    private CurrentUserUtil currentUser;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.backend.activate.user.api.url", defaultValue = "http://localhost:8080/ecofarm_backend-1.0-SNAPSHOT/api/v1/auths/activation")
    private String backendActivateUserUrl;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.backend.forgot-password-verify.api.url", defaultValue = "http://localhost:8080/ecofarm_backend-1.0-SNAPSHOT/api/v1/auths/forgot-password/verify-token")
    private String backendForgotPasswordVerify;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.frontend.successfully.url", defaultValue = "http://localhost:5173/activation/success")
    private String frontendActivationSuccessfullyUrl;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.frontend.failure.url", defaultValue = "http://localhost:5173/activation/failure")
    private String frontendActivationFailureUrl;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.frontend.reset.password.successfully.url", defaultValue = "http://localhost:5173/reset-password")
    private String frontendResetPasswordSuccessfullyUrl;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.frontend.reset.password.failure.url", defaultValue = "http://localhost:5173/reset-password")
    private String frontendResetPasswordFailureUrl;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.cookie.access-max-age", defaultValue = "900")
    private Integer accessMaxAge;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.cookie.refresh-max-age", defaultValue = "604800")
    private Integer refreshMaxAge;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.cookie.forgot-password", defaultValue = "300")
    private Integer forgotPasswordMaxAge;

    private static final int DELETED_COOKIE_AGE = 0;
    private static final String DELETED_COOKIE_CONTENT = "";

    private static final Logger log = LogManager.getLogger(AuthFacadeImpl.class);

    @Override
    @Transactional
    public BaseResponse<Boolean> login(LoginRequest request) {
        String email = normalizeEmail(request.getEmail());

        User user = userService.findByEmailAndFetchRoles(email)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        if (!user.isActive()) {
            throw new EntityNotFoundException(ErrorCode.REQUIRE_ACTIVE_USER);
        }

        if (!PasswordEncoderUtil.matches(request.getPassword(), user.getPassword())) {
            throw new PermissionDeniedException(ErrorCode.PASSWORD_OR_EMAIL_INVALID);
        }

        long now = System.currentTimeMillis();
        List<String> roleNames = extractRoleNames(user);
        String accessToken = jwtService.generateAccessToken(user.getId(), email, roleNames);
        String refreshToken = jwtService.generateRefreshToken(email);

        refreshTokenService.save(RefreshToken.builder()
                .user(user)
                .tokenHash(sha256Hex(refreshToken))
                .familyId(UUID.randomUUID().toString())
                .expiresAt(now + refreshMaxAge * 1000L)
                .revoked(false)
                .ip(resolveClientIp())
                .userAgent(resolveUserAgent())
                .build());

        issueAuthCookies(accessToken, refreshToken);

        return BaseResponse.build(true);
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> refreshToken() {
        Optional<Cookie> cookieOpt = extractCookie(SecurityConstant.REFRESH_TOKEN_COOKIE_NAME);
        if (cookieOpt.isEmpty() || cookieOpt.get().getValue() == null || cookieOpt.get().getValue().isBlank()) {
            throw new JwtInvalidException(ErrorCode.JWT_INVALID);
        }

        String refreshToken = cookieOpt.get().getValue();
        if (!this.jwtService.validateToken(refreshToken)
                || !this.jwtService.hasTokenType(refreshToken, JwtServiceImpl.TYPE_REFRESH)) {
            throw new JwtInvalidException(ErrorCode.JWT_INVALID);
        }

        long now = System.currentTimeMillis();
        String tokenHash = sha256Hex(refreshToken);
        RefreshToken stored = refreshTokenService.findByTokenHash(tokenHash)
                .orElseThrow(() -> new JwtInvalidException(ErrorCode.JWT_INVALID));

        if (stored.isRevoked()) {
            refreshTokenService.revokeFamily(stored.getFamilyId(), now);
            throw new JwtInvalidException(ErrorCode.JWT_INVALID);
        }

        if (stored.getExpiresAt() != null && stored.getExpiresAt() <= now) {
            stored.setRevoked(true);
            stored.setRevokedAt(now);
            refreshTokenService.save(stored);
            throw new JwtInvalidException(ErrorCode.JWT_INVALID);
        }

        String email = this.jwtService.getEmailFromJwtToken(refreshToken);
        User user = this.userService.findByEmailAndFetchRoles(email)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        if (!user.isActive()) {
            refreshTokenService.revokeFamily(stored.getFamilyId(), now);
            throw new JwtInvalidException(ErrorCode.JWT_INVALID);
        }

        List<String> roleNames = extractRoleNames(user);
        String newAccessToken = jwtService.generateAccessToken(user.getId(), email, roleNames);
        String newRefreshToken = jwtService.generateRefreshToken(email);
        String newHash = sha256Hex(newRefreshToken);

        stored.setRevoked(true);
        stored.setRevokedAt(now);
        stored.setReplacedByHash(newHash);
        refreshTokenService.save(stored);

        refreshTokenService.save(RefreshToken.builder()
                .user(user)
                .tokenHash(newHash)
                .familyId(stored.getFamilyId())
                .expiresAt(now + refreshMaxAge * 1000L)
                .revoked(false)
                .ip(resolveClientIp())
                .userAgent(resolveUserAgent())
                .build());

        issueAuthCookies(newAccessToken, newRefreshToken);

        return BaseResponse.build(true);
    }

    @Override
    public BaseResponse<ProfileResponse> findProfile() {
        UserSecurityDetailsPrincipal principal = this.currentUser.get();

        User user = this.userService.findByEmailAndFetchRoles(principal.getEmail())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        ProfileResponse response = ProfileResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRoles().stream().map(Role::getRoleName).toList())
                .build();

        return BaseResponse.<ProfileResponse>build(response);
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> signup(SignupRequest request) {
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new PermissionDeniedException(ErrorCode.PASSWORD_NOT_MATCH);
        }

        String email = normalizeEmail(request.getEmail());
        if (this.userService.hasUserByEmail(email)) {
            throw new PermissionDeniedException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        Role role = this.roleService.findByRoleEnum(RoleEnum.USER)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.ROLE_NOT_FOUND));

        String passwordEncoded = PasswordEncoderUtil.encode(request.getPassword());

        User user = User.builder()
                .fullName(request.getFullName().trim())
                .email(email)
                .password(passwordEncoded)
                .isActive(false)
                .build();

        user.addRole(role);

        this.userService.save(user);

        String activateUserUrl = this.buildActivateUrl(user.getEmail());
        log.info(activateUserUrl);
        this.emailService.sendActiveUserEmail(user.getEmail(), activateUserUrl);

        return BaseResponse.build(true);
    }

    @Override
    public BaseResponse<Boolean> resendActivation(ResendActivationRequest request) {
        String email = normalizeEmail(request.getEmail());
        this.userService.findByEmail(email)
                .filter(user -> !user.isActive())
                .ifPresent(user -> {
                    String activateUserUrl = this.buildActivateUrl(user.getEmail());
                    this.emailService.sendActiveUserEmail(user.getEmail(), activateUserUrl);
                });
        return BaseResponse.build(true);
    }

    private String buildActivateUrl(String email) {
        String activateAccountToken = this.jwtService.generateAccountActivationToken(email);
        return String.format("%s?token=%s", this.backendActivateUserUrl, activateAccountToken);
    }

    @Override
    @Transactional
    public URI activateUser(String token) {
        boolean isActivateUserTokenInvalid = (token == null || (!this.jwtService.validateToken(token)) || (!this.jwtService.hasTokenType(token, JwtServiceImpl.TYPE_ACCOUNT_ACTIVATION_TOKEN)));
        if (isActivateUserTokenInvalid) {
            return UriBuilder.fromUri(this.frontendActivationFailureUrl)
                    .queryParam("status", "inactive-user")
                    .build();
        }

        String email = this.jwtService.getEmailFromJwtToken(token);

        User user = this.userService.findByEmail(email)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        user.activeUser();

        this.userService.save(user);

        return UriBuilder.fromUri(this.frontendActivationSuccessfullyUrl)
                .queryParam("status", "active-user")
                .build();
    }

    @Override
    public BaseResponse<Boolean> forgotPassword(ForgotPasswordRequest request) {
        String email = normalizeEmail(request.getEmail());
        if (this.userService.hasUserByEmail(email)) {
            String forgotPasswordUrl = this.buildForgotPasswordUrl(email);
            this.emailService.sendForgotPasswordEmail(email, forgotPasswordUrl);
        }
        return BaseResponse.build(true);
    }

    @Override
    public Response verifyForgotPassword(String token) {
        boolean isForgotPasswordTokenInvalid = token == null || !this.jwtService.validateToken(token) || !this.jwtService.hasTokenType(token, JwtServiceImpl.TYPE_FORGOT_PASSWORD_TOKEN);

        if (isForgotPasswordTokenInvalid) {
            URI failure = UriBuilder.fromUri(this.frontendResetPasswordFailureUrl)
                    .queryParam("status", "invalid-token")
                    .build();
            return Response.seeOther(failure).build();
        }

        String email = this.jwtService.getEmailFromJwtToken(token);

        boolean hasUserWithEmail = this.userService.hasUserByEmail(email);
        if (!hasUserWithEmail) {
            URI failure = UriBuilder.fromUri(this.frontendResetPasswordFailureUrl)
                    .queryParam("status", "user-not-found")
                    .build();
            return Response.seeOther(failure).build();
        }

        String resetToken = this.jwtService.generateForgotPasswordToken(email);

        String resetPasswordCookie = this.cookieBuilder.buildCookie(
                SecurityConstant.ACCESS_TOKEN_COOKIE_NAME,
                resetToken,
                "/",
                forgotPasswordMaxAge
        );

        URI success = UriBuilder.fromUri(this.frontendResetPasswordSuccessfullyUrl)
                .queryParam("status", "reset-password")
                .build();

        Response.ResponseBuilder builder = Response.seeOther(success);
        builder.header(HttpHeaders.SET_COOKIE, resetPasswordCookie);
        return builder.build();
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> changePassword(ChangePasswordRequest request) {
        boolean isMatchPasswords = request.getConfirmPassword().equals(request.getPassword());
        if (!isMatchPasswords) {
            throw new PermissionDeniedException(ErrorCode.PASSWORD_NOT_MATCH);
        }

        UserSecurityDetailsPrincipal principal = this.currentUser.get();

        User user = this.userService.findByEmail(principal.getEmail())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        String encodedPassword = PasswordEncoderUtil.encode(request.getPassword());

        user.changePassword(encodedPassword);

        this.userService.save(user);
        this.refreshTokenService.revokeAllForUser(user.getId(), System.currentTimeMillis());
        clearAuthCookies();

        return BaseResponse.build(true);
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> logout() {
        extractCookie(SecurityConstant.REFRESH_TOKEN_COOKIE_NAME)
                .map(Cookie::getValue)
                .filter(v -> !v.isBlank())
                .map(AuthFacadeImpl::sha256Hex)
                .flatMap(refreshTokenService::findByTokenHash)
                .ifPresent(rt -> refreshTokenService.revokeFamily(rt.getFamilyId(), System.currentTimeMillis()));

        clearAuthCookies();

        return BaseResponse.build(true);
    }

    private String buildForgotPasswordUrl(String email) {
        String activateAccountToken = this.jwtService.generateForgotPasswordToken(email);
        return String.format("%s?token=%s&email=%s", this.backendForgotPasswordVerify, activateAccountToken, email);
    }

    private void issueAuthCookies(String accessToken, String refreshToken) {
        String accessTokenCookie = cookieBuilder.buildCookie(
                SecurityConstant.ACCESS_TOKEN_COOKIE_NAME, accessToken, "/", accessMaxAge);
        String refreshTokenCookie = cookieBuilder.buildCookie(
                SecurityConstant.REFRESH_TOKEN_COOKIE_NAME, refreshToken, "/", refreshMaxAge);

        servletResponse.addHeader("Set-Cookie", accessTokenCookie);
        servletResponse.addHeader("Set-Cookie", refreshTokenCookie);
    }

    private void clearAuthCookies() {
        String deletedAccessTokenCookie = this.cookieBuilder.buildCookie(
                SecurityConstant.ACCESS_TOKEN_COOKIE_NAME,
                DELETED_COOKIE_CONTENT,
                "/",
                DELETED_COOKIE_AGE
        );
        String deletedRefreshTokenCookie = this.cookieBuilder.buildCookie(
                SecurityConstant.REFRESH_TOKEN_COOKIE_NAME,
                DELETED_COOKIE_CONTENT,
                "/",
                DELETED_COOKIE_AGE
        );

        servletResponse.addHeader("Set-Cookie", deletedAccessTokenCookie);
        servletResponse.addHeader("Set-Cookie", deletedRefreshTokenCookie);
    }

    private Optional<Cookie> extractCookie(String name) {
        Cookie[] requestCookies = this.servletRequest == null ? null : this.servletRequest.getCookies();
        if (requestCookies == null || requestCookies.length == 0) {
            return Optional.empty();
        }
        return Arrays.stream(requestCookies)
                .filter(c -> name.equals(c.getName()))
                .findFirst();
    }

    private static List<String> extractRoleNames(User user) {
        if (user == null || user.getRoles() == null) {
            return List.of();
        }
        return user.getRoles().stream()
                .filter(role -> role != null && role.getRoleName() != null)
                .map(role -> role.getRoleName().name())
                .toList();
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new InternalServerException(ErrorCode.SYSTEM_HASH_ERROR, e);
        }
    }

    private String resolveClientIp() {
        if (servletRequest == null) {
            return null;
        }
        String forwarded = servletRequest.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return servletRequest.getRemoteAddr();
    }

    private String resolveUserAgent() {
        return servletRequest != null ? servletRequest.getHeader("User-Agent") : null;
    }
}
