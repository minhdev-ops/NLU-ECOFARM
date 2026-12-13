package jakarta.ecofarm_backend.modules.auth.facade;

import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.modules.auth.dto.ChangePasswordRequest;
import jakarta.ecofarm_backend.modules.auth.dto.ForgotPasswordRequest;
import jakarta.ecofarm_backend.modules.auth.dto.LoginRequest;
import jakarta.ecofarm_backend.modules.auth.dto.ProfileResponse;
import jakarta.ecofarm_backend.modules.auth.dto.ResendActivationRequest;
import jakarta.ecofarm_backend.modules.auth.dto.SignupRequest;
import jakarta.ws.rs.core.Response;

import java.net.URI;

public interface AuthFacade {
    BaseResponse<Boolean> login(LoginRequest request);

    BaseResponse<ProfileResponse> findProfile();

    BaseResponse<Boolean> refreshToken();

    BaseResponse<Boolean> signup(SignupRequest request);

    BaseResponse<Boolean> resendActivation(ResendActivationRequest request);

    URI activateUser(String token);

    BaseResponse<Boolean> forgotPassword(ForgotPasswordRequest request);

    Response verifyForgotPassword(String token);

    BaseResponse<Boolean> changePassword(ChangePasswordRequest request);

    BaseResponse<Boolean> logout();
}
