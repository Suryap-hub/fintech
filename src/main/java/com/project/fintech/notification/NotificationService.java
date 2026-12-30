package com.project.fintech.notification;

import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.dto.notification.NotificationResponse;
import com.project.fintech.entity.Notification;
import com.project.fintech.entity.NotificationChannel;
import com.project.fintech.entity.User;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.mapper.DtoMapper;
import com.project.fintech.repository.NotificationRepository;
import com.project.fintech.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;
    private final UserRepository userRepository;
    private final List<NotificationSender> senders;

    public NotificationService(NotificationRepository repository, UserRepository userRepository,
                               List<NotificationSender> senders) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.senders = senders;
    }

    /**
     * Stores and "sends" one notification per channel. Idempotent per (event, user, channel), so a Kafka
     * redelivery does not notify the customer twice.
     */
    @Transactional
    public void notify(Long userId, UUID eventId, Set<NotificationChannel> channels, String title, String message) {
        if (userId == null) {
            return;
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            log.warn("Notification skipped: user {} not found", userId);
            return;
        }
        for (NotificationSender sender : senders) {
            if (!channels.contains(sender.channel()) || !sender.canSendTo(user)
                    || repository.existsByEventIdAndUserIdAndChannel(eventId, userId, sender.channel())) {
                continue;
            }
            repository.save(new Notification(userId, eventId, sender.channel(), title, message));
            sender.send(user, title, message);
        }
    }

    public static Set<NotificationChannel> allChannels() {
        return EnumSet.allOf(NotificationChannel.class);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(Long userId, boolean unreadOnly, Pageable pageable) {
        var page = unreadOnly ? repository.findByUserIdAndReadFalse(userId, pageable)
                : repository.findByUserId(userId, pageable);
        return PageResponse.of(page, DtoMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return repository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public NotificationResponse markRead(Long userId, Long notificationId) {
        Notification notification = repository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        notification.markRead();
        return DtoMapper.toResponse(notification);
    }
}
