package com.billyow.app.boardang.notification.repository;

import com.billyow.app.boardang.notification.model.Notification;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NotificationRepository extends MongoRepository<Notification, String> {
    List<Notification> findAllByRecipientIdAndReadFalseOrderByCreatedAtDesc(Long recipientId);
    List<Notification> findAllByRecipientIdOrderByCreatedAtDesc(Long recipientId);
    Long countByRecipientIdAndReadFalse(Long recipientId);
    void deleteAllByRecipientId(Long recipientId);
}