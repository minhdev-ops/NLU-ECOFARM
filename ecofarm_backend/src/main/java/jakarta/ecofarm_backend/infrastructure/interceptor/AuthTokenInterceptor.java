package jakarta.ecofarm_backend.infrastructure.interceptor;

import jakarta.annotation.Priority;
import jakarta.ecofarm_backend.common.constant.FilterOrder;
import jakarta.ecofarm_backend.common.constant.SecurityConstant;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.exception.JwtInvalidException;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.JwtService;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.*;
import jakarta.ws.rs.ext.Provider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jboss.logging.MDC;

import java.io.IOException;
import java.security.Principal;
import java.util.List;

@Provider
@PreMatching
@Priority(FilterOrder.AUTHN)
public class AuthTokenInterceptor implements ContainerRequestFilter {
    private static final Logger log = LogManager.getLogger(AuthTokenInterceptor.class);

    @Inject private JwtService jwtService;
    @Context private HttpServletRequest request;

    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/v1/auths/login",
            "/api/v1/auths/refresh-token",
            "/api/v1/auths/sign-up",
            "/api/v1/auths/resend-activation",
            "/api/v1/auths/activation",
            "/api/v1/block-chain/public/",
            "/api/v1/openapi",
            "/swagger-ui",
            "/doc-api",
            "/favicon.ico",
            "/api/v1/auths/forgot-password",
            "/api/v1/auths/reset-password");

    private boolean isPublicEndpoint(ContainerRequestContext ctx) {
        if ("OPTIONS".equalsIgnoreCase(ctx.getMethod())) return true;
        String uri = ctx.getUriInfo().getRequestUri().getPath();
        String path = uri.substring(request.getContextPath().length());
        return PUBLIC_PATHS.stream().anyMatch(path::startsWith);
    }

    @Override
    public void filter(ContainerRequestContext ctx) throws IOException {
        if (isPublicEndpoint(ctx)) {

            log.debug("public api");
            return;
        }

        Cookie cookie = ctx.getCookies().get(SecurityConstant.ACCESS_TOKEN_COOKIE_NAME);
        if (cookie == null) {
            throw new JwtInvalidException(ErrorCode.JWT_INVALID);
        }

        String token = cookie.getValue();
        UserSecurityDetailsPrincipal details = this.jwtService.parseAccessToken(token)
                .orElseThrow(() -> new JwtInvalidException(ErrorCode.JWT_INVALID));

        SecurityContext old = ctx.getSecurityContext();

        ctx.setSecurityContext(new SecurityContext() {
            @Override public Principal getUserPrincipal() {
                return details;
            }

            @Override public boolean isUserInRole(String role) {
                return details.hasRole(role);
            }

            @Override public boolean isSecure() {
                return old.isSecure();
            }

            @Override public String getAuthenticationScheme() {
                return "Cookie";
            }
        });

        MDC.put("email", details.getEmail());
    }
}
