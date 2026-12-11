package com.billyow.app.boardang.notification.DTO;

import com.billyow.app.boardang.notification.model.NotificationType;

public record NotificationResponse(
    String id,
    NotificationType type,
    String title,
    String message,
    Long boardId,
    String taskId,
    Long actorId,
    Boolean read,
    String createdAt
) {
    
}
