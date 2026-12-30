package com.project.fintech.notification;

import com.project.fintech.entity.NotificationChannel;
import com.project.fintech.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** SIMULATION: logs instead of sending a real SMS. Only the last 4 digits appear in logs. */
@Component
public class SimulatedSmsSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(SimulatedSmsSender.class);

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public boolean canSendTo(User user) {
        return user.getPhone() != null && !user.getPhone().isBlank();
    }

    @Override
    public void send(User user, String title, String message) {
        String phone = user.getPhone();
        log.info("[SIMULATED SMS] to=******{} text='{}'", phone.substring(Math.max(0, phone.length() - 4)), message);
    }
}
