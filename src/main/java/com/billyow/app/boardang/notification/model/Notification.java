package com.billyow.app.boardang.notification.model;

import lombok.Getter;
import lombok.Setter;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.util.Date;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Document(collection = "notification")
public class Notification {
    @MongoId
    private String id;

    @Indexed
    private Long recipientId;

    private NotificationType type;
    private String title;
    private String message;

    private Long boardId;
    private String taskId;
    private Long actorId;

    private Boolean read;

    @CreatedDate
    @Indexed(expireAfter = "30d")
    private Date createdAt;
}