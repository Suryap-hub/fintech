package com.project.fintech.notification;

import com.project.fintech.entity.NotificationChannel;
import com.project.fintech.entity.User;

/** One delivery channel (Strategy pattern). Real providers (SES, Twilio, FCM) would implement this. */
public interface NotificationSender {

    NotificationChannel channel();

    /** Returns false if the channel cannot reach this user (e.g. no phone number for SMS). */
    boolean canSendTo(User user);

    void send(User user, String title, String message);
}
