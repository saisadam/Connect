package com.social.web;

import com.social.dto.Dtos.AuthResponse;
import com.social.dto.Dtos.EmailRequest;
import com.social.dto.Dtos.GoogleRequest;
import com.social.dto.Dtos.LoginRequest;
import com.social.dto.Dtos.MessageResponse;
import com.social.dto.Dtos.RegisterRequest;
import com.social.dto.Dtos.VerifyRequest;
import com.social.model.PendingSignup;
import com.social.model.User;
import com.social.repository.PendingSignupRepository;
import com.social.repository.UserRepository;
import com.social.security.JwtService;
import com.social.service.EmailService;
import com.social.service.GoogleAuthService;
import com.social.service.ViewService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration OTP_LIFETIME = Duration.ofMinutes(10);
    private static final Duration RESEND_WAIT = Duration.ofSeconds(60);
    private static final int MAX_ATTEMPTS = 5;

    private final UserRepository users;
    private final PendingSignupRepository pending;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final ViewService views;
    private final EmailService emails;
    private final GoogleAuthService google;

    public AuthController(UserRepository users, PendingSignupRepository pending, PasswordEncoder encoder,
                          JwtService jwt, ViewService views, EmailService emails, GoogleAuthService google) {
        this.users = users;
        this.pending = pending;
        this.encoder = encoder;
        this.jwt = jwt;
        this.views = views;
        this.emails = emails;
        this.google = google;
    }

    /** Public settings the login page needs (the Google client id is not a secret). */
    @GetMapping("/config")
    public Map<String, String> config() {
        return Map.of("googleClientId", google.clientId());
    }

    // ---------- sign up with an email code ----------

    /** Step 1: checks the details, stores them as a pending sign-up and emails a 6-digit code. */
    @PostMapping("/signup/request")
    public MessageResponse signupRequest(@Valid @RequestBody RegisterRequest req) {
        String username = req.username().toLowerCase();
        String email = req.email().trim().toLowerCase();
        if (users.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is already taken");
        }
        if (users.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        boolean minor = isMinor(req.dob());
        String parentEmail = req.parentEmail() == null ? "" : req.parentEmail().trim().toLowerCase();
        if (minor && parentEmail.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "You are under 18, so enter your parent's email address");
        }
        if (minor && parentEmail.equals(email)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Your parent's email must be different from yours");
        }
        PendingSignup existing = pending.findById(email).orElse(null);
        if (existing != null) requireCooldownOver(existing);

        PendingSignup ps = new PendingSignup();
        ps.setEmail(email);
        ps.setUsername(username);
        ps.setDisplayName(req.displayName() == null || req.displayName().isBlank()
                ? req.username() : req.displayName().trim());
        ps.setDob(req.dob().toString());
        ps.setGender(req.gender());
        ps.setAddress(req.address().trim());
        ps.setPasswordHash(encoder.encode(req.password()));
        if (minor) ps.setParentEmail(parentEmail);
        issueCode(ps);
        return new MessageResponse(minor
                ? "We sent a code to you and another to your parent"
                : "We sent a 6-digit code to " + email);
    }

    /** Sends a fresh code for a pending sign-up. */
    @PostMapping("/signup/resend")
    public MessageResponse resend(@Valid @RequestBody EmailRequest req) {
        String email = req.email().trim().toLowerCase();
        PendingSignup ps = pending.findById(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "This sign-up has expired. Please start again."));
        requireCooldownOver(ps);
        issueCode(ps);
        return new MessageResponse(ps.getParentEmail() != null
                ? "We sent new codes to you and your parent"
                : "We sent a new code to " + email);
    }

    /** Step 2: checks the code, creates the account and signs the user in. */
    @PostMapping("/signup/verify")
    public AuthResponse verify(@Valid @RequestBody VerifyRequest req) {
        String email = req.email().trim().toLowerCase();
        PendingSignup ps = pending.findById(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "This sign-up has expired. Please start again."));
        if (ps.getExpiresAt().isBefore(Instant.now())) {
            pending.delete(ps);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The code has expired. Request a new one.");
        }
        if (ps.getAttempts() >= MAX_ATTEMPTS) {
            pending.delete(ps);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many wrong codes. Please start the sign-up again.");
        }
        boolean parentOk = ps.getParentEmail() == null
                || (req.parentOtp() != null && encoder.matches(req.parentOtp(), ps.getParentOtpHash()));
        if (!encoder.matches(req.otp(), ps.getOtpHash()) || !parentOk) {
            ps.setAttempts(ps.getAttempts() + 1);
            pending.save(ps);
            int left = MAX_ATTEMPTS - ps.getAttempts();
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    left > 0 ? "Wrong code. " + left + (left == 1 ? " try left." : " tries left.")
                             : "Wrong code. Please start the sign-up again.");
        }
        // somebody may have taken the username or email while the code was pending
        if (users.existsByUsername(ps.getUsername())) {
            pending.delete(ps);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username was just taken. Please start again.");
        }
        if (users.existsByEmail(email)) {
            pending.delete(ps);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        User u = new User();
        u.setUsername(ps.getUsername());
        u.setEmail(email);
        u.setPassword(ps.getPasswordHash());
        u.setDisplayName(ps.getDisplayName());
        u.setDob(ps.getDob());
        u.setGender(ps.getGender());
        u.setAddress(ps.getAddress());
        u.setEmailVerified(true);
        if (ps.getParentEmail() != null) {
            u.setParentEmail(ps.getParentEmail());
            u.setParentConsentAt(Instant.now());
        }
        u = users.save(u);
        pending.delete(ps);
        return new AuthResponse(jwt.generate(u.getId()), views.user(u, u.getId()));
    }

    private static boolean isMinor(LocalDate dob) {
        return dob.plusYears(18).isAfter(LocalDate.now(ZoneId.of("Asia/Kolkata")));
    }

    private void requireCooldownOver(PendingSignup ps) {
        if (ps.getLastSentAt() != null && ps.getLastSentAt().plus(RESEND_WAIT).isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait a minute before asking for another code.");
        }
    }

    private void issueCode(PendingSignup ps) {
        String otp = String.format("%06d", RANDOM.nextInt(1_000_000));
        Instant now = Instant.now();
        ps.setOtpHash(encoder.encode(otp));
        String parentOtp = null;
        if (ps.getParentEmail() != null) {
            parentOtp = String.format("%06d", RANDOM.nextInt(1_000_000));
            ps.setParentOtpHash(encoder.encode(parentOtp));
        }
        ps.setAttempts(0);
        ps.setLastSentAt(now);
        ps.setExpiresAt(now.plus(OTP_LIFETIME));
        pending.save(ps);
        try {
            emails.sendOtp(ps.getEmail(), otp);
            if (parentOtp != null) {
                emails.sendParentConsentCode(ps.getParentEmail(), parentOtp, ps.getDisplayName(), ps.getEmail());
            }
        } catch (RuntimeException e) {
            pending.delete(ps);   // nothing was delivered, so do not keep a code nobody has
            throw e;
        }
    }

    // ---------- log in ----------

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        User u = users.findByUsername(req.username().toLowerCase())
                .filter(found -> encoder.matches(req.password(), found.getPassword()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password"));
        return new AuthResponse(jwt.generate(u.getId()), views.user(u, u.getId()));
    }

    // ---------- Continue with Google ----------

    /** Signs in an existing user with Google. New accounts need the sign-up form (age and parent consent). */
    @PostMapping("/google")
    public AuthResponse googleLogin(@Valid @RequestBody GoogleRequest req) {
        GoogleAuthService.GoogleUser g = google.verify(req.credential());
        User u = users.findByEmail(g.email())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "No account yet. Please use Sign up first."));
        if (!u.isEmailVerified()) {
            u.setEmailVerified(true);
            u = users.save(u);
        }
        return new AuthResponse(jwt.generate(u.getId()), views.user(u, u.getId()));
    }
}
