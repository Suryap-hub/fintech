package com.project.fintech.notification;

import com.project.fintech.entity.NotificationChannel;
import com.project.fintech.entity.User;
import org.springframework.stereotype.Component;

/** In-app notifications are simply the rows in the notifications table, read via GET /api/v1/notifications. */
@Component
public class InAppNotificationSender implements NotificationSender {

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.IN_APP;
    }

    @Override
    public boolean canSendTo(User user) {
        return true;
    }

    @Override
    public void send(User user, String title, String message) {
        // Nothing to push: storing the notification (done by NotificationService) is the delivery.
    }
}
