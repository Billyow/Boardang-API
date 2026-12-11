package com.billyow.app.boardang.notification.mapper;

import com.billyow.app.boardang.notification.DTO.NotificationResponse;
import com.billyow.app.boardang.notification.model.Notification;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface NotificationMapper {

    NotificationResponse toResponse(Notification notification);
    List<NotificationResponse> toResponseList(List<Notification> notifications);

}