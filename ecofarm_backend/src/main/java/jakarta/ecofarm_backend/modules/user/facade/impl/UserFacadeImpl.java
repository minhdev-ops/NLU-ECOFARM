package jakarta.ecofarm_backend.modules.user.facade.impl;

import jakarta.ecofarm_backend.common.dto.request.AuditLogParam;
import jakarta.ecofarm_backend.common.dto.request.BaseCriteria;
import jakarta.ecofarm_backend.common.dto.request.UserAdminCriteria;
import jakarta.ecofarm_backend.common.dto.request.UserCriteria;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.common.dto.response.PageResponse;
import jakarta.ecofarm_backend.common.dto.response.WorkerSummaryResponse;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.common.util.PasswordEncoderUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Role;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.EmailService;
import jakarta.ecofarm_backend.infrastructure.service.JwtService;
import jakarta.ecofarm_backend.infrastructure.service.RoleService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.modules.user.dto.AdminUserResponse;
import jakarta.ecofarm_backend.modules.user.dto.CreateUserRequest;
import jakarta.ecofarm_backend.modules.user.dto.UserUpdateRequests;
import jakarta.ecofarm_backend.modules.user.facade.UserFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@ApplicationScoped
public class UserFacadeImpl implements UserFacade {

    @Inject
    private UserService userService;

    @Inject
    private RoleService roleService;

    @Inject
    private EmailService emailService;

    @Inject
    private JwtService jwtService;

    @Inject
    private AuditLogService auditLogService;

    @Inject
    private CurrentUserUtil currentUser;

    @Inject
    private HttpServletRequest httpRequest;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.backend.activate.user.api.url", defaultValue = "http://localhost:8080")
    private String backendActivateUserUrl;

    @Override
    public BaseResponse<CursorPageResponse<WorkerSummaryResponse>> findUsers(UserCriteria criteria) {
        List<User> users = userService.findPage(criteria);
        boolean hasMore = users.size() > BaseCriteria.LENGTH;
        List<User> page = hasMore ? users.subList(0, BaseCriteria.LENGTH) : users;

        Long nextIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        List<WorkerSummaryResponse> content = page.stream().map(this::toSummary).toList();
        return BaseResponse.build(new CursorPageResponse<>(content, nextIndex, hasMore));
    }

    @Override
    public BaseResponse<PageResponse<AdminUserResponse>> findUsersPage(UserAdminCriteria criteria) {
        List<User> users = userService.findAdminPage(criteria);
        long total = userService.countAdmin(criteria);
        List<AdminUserResponse> content = users.stream().map(this::toAdminResponse).toList();
        return BaseResponse.build(new PageResponse<>(
                content, criteria.pageIndex(), criteria.pageSize(), total));
    }

    @Override
    public BaseResponse<AdminUserResponse> findUser(Long id) {
        return BaseResponse.build(toAdminResponse(requireUser(id)));
    }

    @Override
    @Transactional
    public BaseResponse<AdminUserResponse> createUser(CreateUserRequest request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();

        String email = request.getEmail().trim().toLowerCase();
        if (Boolean.TRUE.equals(userService.hasUserByEmail(email))) {
            throw new PermissionDeniedException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        List<Role> roles = resolveRoles(request.getRoles());

        User user = User.builder()
                .fullName(request.getFullName().trim())
                .email(email)

                .password(PasswordEncoderUtil.encode(java.util.UUID.randomUUID().toString()))
                .isActive(false)
                .build();
        user.replaceRoles(roles);
        userService.save(user);

        String activateUrl = buildActivateUrl(user.getEmail());
        emailService.sendActiveUserEmail(user.getEmail(), activateUrl);

        writeAudit(actorId, ipAddr, "USER_CREATE", user.getId(),
                Map.of("email", user.getEmail(), "roles", roleNames(roles)));

        return BaseResponse.build(toAdminResponse(user));
    }

    @Override
    @Transactional
    public BaseResponse<AdminUserResponse> updateProfile(Long id, UserUpdateRequests.Profile request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        User user = requireUser(id);

        user.rename(request.getFullName().trim());
        userService.save(user);

        writeAudit(actorId, ipAddr, "USER_UPDATE", user.getId(),
                Map.of("fullName", user.getFullName()));

        return BaseResponse.build(toAdminResponse(user));
    }

    @Override
    @Transactional
    public BaseResponse<AdminUserResponse> updateRoles(Long id, UserUpdateRequests.Roles request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        User user = requireUser(id);

        List<Role> roles = resolveRoles(request.getRoles());

        boolean stillAdmin = roles.stream().anyMatch(r -> r.getRoleName() == RoleEnum.ADMIN);
        boolean wasAdmin = user.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.ADMIN);
        if (wasAdmin && !stillAdmin) {
            if (Objects.equals(actorId, user.getId())) {
                throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
            }
            if (userService.countActiveWithRole(RoleEnum.ADMIN) <= 1) {
                throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
            }
        }

        user.replaceRoles(roles);
        userService.save(user);

        writeAudit(actorId, ipAddr, "USER_ROLES", user.getId(),
                Map.of("roles", roleNames(roles)));

        return BaseResponse.build(toAdminResponse(user));
    }

    @Override
    @Transactional
    public BaseResponse<AdminUserResponse> updateStatus(Long id, UserUpdateRequests.Status request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        User user = requireUser(id);

        boolean active = Boolean.TRUE.equals(request.getActive());

        if (!active) {
            if (Objects.equals(actorId, user.getId())) {

                throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
            }
            boolean isAdmin = user.getRoles().stream()
                    .anyMatch(r -> r.getRoleName() == RoleEnum.ADMIN);
            if (isAdmin && userService.countActiveWithRole(RoleEnum.ADMIN) <= 1) {
                throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
            }
        }

        user.changeActive(active);
        userService.save(user);

        writeAudit(actorId, ipAddr, active ? "USER_UNLOCK" : "USER_LOCK", user.getId(),
                Map.of("active", active));

        return BaseResponse.build(toAdminResponse(user));
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> resetPassword(Long id, UserUpdateRequests.Password request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        User user = requireUser(id);

        String raw = request.getNewPassword();
        user.changePassword(PasswordEncoderUtil.encode(raw));

        if (!user.isActive()) {
            user.changeActive(true);
        }
        userService.save(user);

        writeAudit(actorId, ipAddr, "USER_PASSWORD_RESET", user.getId(),
                Map.of("email", user.getEmail(), "activated", user.isActive()));

        return BaseResponse.build(true);
    }

    @Override
    public BaseResponse<Boolean> resendActivation(Long id) {        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        User user = requireUser(id);

        if (Boolean.TRUE.equals(user.isActive())) {

            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }

        emailService.sendActiveUserEmail(user.getEmail(), buildActivateUrl(user.getEmail()));
        writeAudit(actorId, ipAddr, "USER_RESEND_ACTIVATION", user.getId(),
                Map.of("email", user.getEmail()));

        return BaseResponse.build(true);
    }

    private User requireUser(Long id) {
        User user = userService.findByIdWithRoles(id)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        user.getRoles().size();
        return user;
    }

    private List<Role> resolveRoles(List<String> rawRoles) {
        Set<RoleEnum> names = new LinkedHashSet<>();
        for (String raw : rawRoles == null ? List.<String>of() : rawRoles) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            try {
                names.add(RoleEnum.valueOf(raw.trim().toUpperCase()));
            } catch (IllegalArgumentException ignored) {

            }
        }
        if (names.isEmpty()) {
            throw new EntityNotFoundException(ErrorCode.ROLE_NOT_FOUND);
        }
        List<Role> roles = new ArrayList<>(roleService.findByRoleEnums(names));
        if (roles.isEmpty()) {
            throw new EntityNotFoundException(ErrorCode.ROLE_NOT_FOUND);
        }
        return roles;
    }

    private String buildActivateUrl(String email) {
        String token = jwtService.generateAccountActivationToken(email);
        return String.format("%s?token=%s", backendActivateUserUrl, token);
    }

    private void writeAudit(Long actorId, String ipAddr, String action, Long entityId, Map<String, ?> detail) {
        String userAgent = httpRequest != null ? httpRequest.getHeader("User-Agent") : null;
        auditLogService.persist(AuditLog.builder()
                .actor(actorId != null ? userService.findById(actorId).orElse(null) : null)
                .action(action)
                .entityType("users")
                .entityId(entityId)
                .changes(toJson(detail))
                .ipAddress(ipAddr)
                .userAgent(userAgent)
                .timestamp(System.currentTimeMillis())
                .build());
    }

    private String toJson(Map<String, ?> value) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private Long resolveActorId() {
        UserSecurityDetailsPrincipal principal = currentUser.get();
        if (principal == null || principal.getId() == null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return principal.getId();
    }

    private String resolveClientIp() {
        if (httpRequest == null) {
            return null;
        }
        String forwarded = httpRequest.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return httpRequest.getRemoteAddr();
    }

    private WorkerSummaryResponse toSummary(User user) {
        return WorkerSummaryResponse.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .roles(roleNames(user.getRoles()))
                .build();
    }

    private AdminUserResponse toAdminResponse(User user) {
        return AdminUserResponse.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .roles(roleNames(user.getRoles()))
                .active(user.isActive())
                .createdAt(user.getCreatedAt())
                .build();
    }

    private List<String> roleNames(List<Role> roles) {
        if (roles == null) {
            return List.of();
        }
        return roles.stream()
                .map(Role::getRoleName)
                .filter(Objects::nonNull)
                .map(Enum::name)
                .collect(Collectors.toList());
    }
}
