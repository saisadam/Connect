package com.social.web;

import com.social.dto.Dtos.ContactRequest;
import com.social.dto.Dtos.MessageResponse;
import com.social.model.Grievance;
import com.social.repository.GrievanceRepository;
import com.social.service.EmailService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Public contact form: saves the complaint and emails it to the team. No login needed. */
@RestController
@RequestMapping("/api/contact")
public class ContactController {
    private static final Logger log = LoggerFactory.getLogger(ContactController.class);
    private static final int PER_EMAIL_PER_HOUR = 3;
    /** Also protects the free Brevo quota that sign-up codes depend on. */
    private static final int TOTAL_PER_DAY = 50;

    private final GrievanceRepository grievances;
    private final EmailService emails;

    public ContactController(GrievanceRepository grievances, EmailService emails) {
        this.grievances = grievances;
        this.emails = emails;
    }

    @PostMapping
    public MessageResponse submit(@Valid @RequestBody ContactRequest req) {
        String email = req.email().trim().toLowerCase();
        Instant now = Instant.now();
        if (grievances.countByEmailAndCreatedAtAfter(email, now.minus(Duration.ofHours(1))) >= PER_EMAIL_PER_HOUR
                || grievances.countByCreatedAtAfter(now.minus(Duration.ofDays(1))) >= TOTAL_PER_DAY) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many messages right now. Please email us directly.");
        }
        Grievance g = new Grievance();
        g.setReference("CN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        g.setName(req.name().trim());
        g.setEmail(email);
        g.setCategory(req.category());
        g.setMessage(req.message().trim());
        g = grievances.save(g);
        try {
            emails.sendGrievance(g);
        } catch (RuntimeException e) {
            // the complaint is already saved, so the sender must not be told it was lost
            log.error("Grievance {} saved but the email to the team failed", g.getReference(), e);
        }
        return new MessageResponse("Your message was received. Reference number: " + g.getReference());
    }
}
