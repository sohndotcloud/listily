package com.listily.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record UserDto(long id, String email, String displayName) {}

    public record AuthResponse(String token, UserDto user) {}

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}

    public record InviteInfo(String email, String invitedBy) {}

    public record RegisterRequest(
            @NotBlank String token,
            @NotBlank @Size(max = 100) String displayName,
            @NotBlank @Size(min = 8, max = 200) String password) {}

    public record ForgotPasswordRequest(@NotBlank @Email String email) {}

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 200) String password) {}

    public record UpdateProfileRequest(@NotBlank @Size(max = 100) String displayName) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 200) String newPassword) {}
}
