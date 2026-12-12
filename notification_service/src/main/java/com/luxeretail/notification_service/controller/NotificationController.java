package com.luxeretail.notification_service.controller;

import com.luxeretail.notification_service.entity.Notification;
import com.luxeretail.notification_service.repository.NotificationRepository;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationRepository notificationRepository;

    public NotificationController(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    // Get all notifications
    @GetMapping
    public List<Notification> getAllNotifications() {
        return notificationRepository.findAll();
    }

    // Get notification by ID
    @GetMapping("/{id}")
    public ResponseEntity<Notification> getNotificationById(@PathVariable Long id) {
        return notificationRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // Create a notification
    @PostMapping
    public Notification createNotification(@RequestBody Notification notification) {
        return notificationRepository.save(notification);
    }

    // Update a notification
    @PutMapping("/{id}")
    public ResponseEntity<Notification> updateNotification(
            @PathVariable Long id,
            @RequestBody Notification updatedNotification) {

        return notificationRepository.findById(id)
                .map(notification -> {
                    notification.setCustomerId(updatedNotification.getCustomerId());
                    notification.setOrderId(updatedNotification.getOrderId());
                    notification.setTitle(updatedNotification.getTitle());
                    notification.setMessage(updatedNotification.getMessage());
                    notification.setType(updatedNotification.getType());
                    notification.setIsRead(updatedNotification.getIsRead());
                    notification.setReadAt(updatedNotification.getReadAt());

                    return ResponseEntity.ok(
                            notificationRepository.save(notification)
                    );
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // Delete a notification
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteNotification(@PathVariable Long id) {

        if (!notificationRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }

        notificationRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}

