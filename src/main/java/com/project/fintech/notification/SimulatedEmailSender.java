package com.project.fintech.notification;

import com.project.fintech.entity.NotificationChannel;
import com.project.fintech.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** SIMULATION: logs instead of sending a real email. The address is masked in logs (PII). */
@Component
public class SimulatedEmailSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(SimulatedEmailSender.class);

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public boolean canSendTo(User user) {
        return user.getEmail() != null;
    }

    @Override
    public void send(User user, String title, String message) {
        log.info("[SIMULATED EMAIL] to={} subject='{}' body='{}'", mask(user.getEmail()), title, message);
    }

    static String mask(String email) {
        int at = email.indexOf('@');
        return at <= 1 ? "***" + email.substring(Math.max(at, 0)) : email.charAt(0) + "***" + email.substring(at);
    }
}
