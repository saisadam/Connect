package com.social.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;

public final class Dtos {
    private Dtos() {}

    // ---------- Requests ----------
    public record RegisterRequest(
            @NotBlank @Size(min = 3, max = 30)
            @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Username may contain only letters, numbers and underscores")
            String username,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 100) String password,
            @Size(max = 60) String displayName,
            @NotNull(message = "Date of birth is required")
            @Past(message = "Date of birth must be in the past")
            LocalDate dob,
            @NotBlank(message = "Please select a gender")
            @Pattern(regexp = "^(Male|Female|Other|Prefer not to say)$", message = "Please select a valid gender")
            String gender,
            @NotBlank(message = "Address is required") @Size(max = 200) String address,
            /** Needed only when the user is under 18. */
            @Email(message = "Enter a valid parent email") @Size(max = 120) String parentEmail) {}

    public record VerifyRequest(
            @NotBlank @Email String email,
            @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "The code has 6 digits") String otp,
            /** The code sent to the parent; needed only when the user is under 18. */
            String parentOtp) {}

    public record EmailRequest(@NotBlank @Email String email) {}

    public record GoogleRequest(@NotBlank String credential) {}

    public record MessageResponse(String message) {}

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}

    public record ProfileRequest(@Size(max = 60) String displayName, @Size(max = 300) String bio) {}

    public record PostRequest(
            @NotBlank @Size(max = 1000) String content,
            @Size(max = 500) @Pattern(regexp = "^(https?://.*)?$", message = "Image URL must start with http:// or https://")
            String imageUrl) {}

    public record CommentRequest(@NotBlank @Size(max = 500) String text) {}

    public record MessageRequest(@NotBlank @Size(max = 2000) String text) {}

    public record DeleteAccountRequest(
            @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "The code has 6 digits") String otp) {}

    public record ContactRequest(
            @NotBlank @Size(max = 60) String name,
            @NotBlank @Email @Size(max = 120) String email,
            @NotBlank @Pattern(regexp = "^(Complaint about content or a user|Privacy or my data|Account problem|Copyright|Other)$",
                    message = "Please choose a topic") String category,
            @NotBlank @Size(min = 10, max = 2000) String message) {}

    // ---------- Responses ----------
    public record UserView(String id, String username, String displayName, String bio,
                           String avatarUrl, String bannerUrl,
                           long followers, long following, boolean followedByMe, Instant createdAt,
                           boolean online, Instant lastSeen) {}

    public record AuthResponse(String token, UserView user) {}

    public record PostView(String id, String authorId, String authorUsername, String authorAvatarUrl,
                           String content, String imageUrl,
                           Instant createdAt, int likeCount, boolean likedByMe, long commentCount) {}

    public record ConversationView(UserView user, String lastMessage, Instant lastAt) {}
}
