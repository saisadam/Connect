package com.social.web;

import com.social.dto.Dtos.DeleteAccountRequest;
import com.social.dto.Dtos.MessageResponse;
import com.social.model.DeletionCode;
import com.social.model.User;
import com.social.repository.DeletionCodeRepository;
import com.social.repository.UserRepository;
import com.social.service.AccountService;
import com.social.service.EmailService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

/** Account deletion, confirmed with a code sent to the account's own email address. */
@RestController
@RequestMapping("/api/account")
public class AccountController {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_ATTEMPTS = 5;

    private final UserRepository users;
    private final DeletionCodeRepository codes;
    private final PasswordEncoder encoder;
    private final EmailService emails;
    private final AccountService accounts;

    public AccountController(UserRepository users, DeletionCodeRepository codes, PasswordEncoder encoder,
                             EmailService emails, AccountService accounts) {
        this.users = users;
        this.codes = codes;
        this.encoder = encoder;
        this.emails = emails;
        this.accounts = accounts;
    }

    private User me(Authentication auth) {
        return users.findById(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
    }

    @PostMapping("/delete-code")
    public MessageResponse sendCode(Authentication auth) {
        User u = me(auth);
        Instant now = Instant.now();
        DeletionCode code = codes.findById(u.getId()).orElseGet(DeletionCode::new);
        if (code.getLastSentAt() != null && code.getLastSentAt().plusSeconds(60).isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait a minute before asking for another code.");
        }
        String otp = String.format("%06d", RANDOM.nextInt(1_000_000));
        code.setUserId(u.getId());
        code.setOtpHash(encoder.encode(otp));
        code.setAttempts(0);
        code.setLastSentAt(now);
        code.setExpiresAt(now.plus(Duration.ofMinutes(10)));
        codes.save(code);
        try {
            emails.sendDeletionCode(u.getEmail(), otp);
        } catch (RuntimeException e) {
            codes.delete(code);
            throw e;
        }
        return new MessageResponse("We sent a 6-digit code to " + mask(u.getEmail()));
    }

    @PostMapping("/delete")
    public MessageResponse delete(@Valid @RequestBody DeleteAccountRequest req, Authentication auth) {
        User u = me(auth);
        DeletionCode code = codes.findById(u.getId())
                .filter(c -> c.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "The code has expired. Request a new one."));
        if (code.getAttempts() >= MAX_ATTEMPTS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many wrong codes. Request a new one.");
        }
        if (!encoder.matches(req.otp(), code.getOtpHash())) {
            code.setAttempts(code.getAttempts() + 1);
            codes.save(code);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wrong code.");
        }
        accounts.delete(u);
        return new MessageResponse("Your account and data have been deleted.");
    }

    private static String mask(String email) {
        int at = email.indexOf('@');
        return at < 1 ? email : email.charAt(0) + "***" + email.substring(at);
    }
}
