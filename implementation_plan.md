# Notification System — Step-by-Step Implementation Guide

> This is a **DIY guide** — follow each step in order. All 6 notification events are included, plus SSE real-time push and 30-day auto-expiry.

---

## Architecture

```mermaid
graph TD
    A["BoardServiceImpl / TaskServiceImpl"] -->|calls send()| B["NotificationService"]
    B -->|save| C["MongoDB notifications collection\n(TTL: 30 days)"]
    B -->|push via SseEmitter| D["SSE Stream → Client"]
    E["NotificationController\n(REST)"] -->|query/mutate| B
    F["NotificationSseController\n(/stream)"] -->|subscribe| B
```

**New package structure:**
```
com.billyow.app.boardang.notification/
├── model/
│   ├── Notification.java
│   └── NotificationType.java
├── repository/
│   └── INotificationRepository.java
├── DTO/
│   └── NotificationResponse.java
├── mapper/
│   └── NotificationMapper.java
├── service/
│   ├── INotificationService.java
│   └── NotificationServiceImpl.java
└── controller/
    ├── NotificationController.java
    └── NotificationSseController.java
```

---

## Step 1 — Notification Model (MongoDB Document)

**Create:** `src/main/java/com/billyow/app/boardang/notification/model/Notification.java`

```java
package com.billyow.app.boardang.notification.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.util.Date;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Document(collection = "notifications")
public class Notification {
    @MongoId
    private String id;

    @Indexed
    private Long recipientId;

    private String type;       // stores NotificationType.name()
    private String title;
    private String message;

    private Long boardId;      // nullable — context link
    private String taskId;     // nullable — context link
    private Long actorId;      // who triggered the event

    private boolean read;

    @CreatedDate
    @Indexed(expireAfter = "30d")   // ← auto-delete after 30 days
    private Date createdAt;
}
```

> **Why `expireAfter = "30d"`?** MongoDB will automatically delete documents 30 days after `createdAt`. No cron job needed. This requires that `@EnableMongoAuditing` is active — you already have that in your `MongoConfig`.

---

## Step 2 — NotificationType Enum

**Create:** `src/main/java/com/billyow/app/boardang/notification/model/NotificationType.java`

```java
package com.billyow.app.boardang.notification.model;

public enum NotificationType {
    BOARD_MEMBER_ADDED,
    BOARD_MEMBER_REMOVED,
    TASK_ASSIGNED,
    TASK_UNASSIGNED,
    TASK_MOVED,
    TASK_DELETED
}
```

---

## Step 3 — Repository

**Create:** `src/main/java/com/billyow/app/boardang/notification/repository/INotificationRepository.java`

```java
package com.billyow.app.boardang.notification.repository;

import com.billyow.app.boardang.notification.model.Notification;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface INotificationRepository extends MongoRepository<Notification, String> {
    List<Notification> findByRecipientIdOrderByCreatedAtDesc(Long recipientId);
    List<Notification> findByRecipientIdAndReadFalseOrderByCreatedAtDesc(Long recipientId);
    long countByRecipientIdAndReadFalse(Long recipientId);
    void deleteByRecipientId(Long recipientId);
}
```

---

## Step 4 — Response DTO

**Create:** `src/main/java/com/billyow/app/boardang/notification/DTO/NotificationResponse.java`

```java
package com.billyow.app.boardang.notification.DTO;

import java.util.Date;

public record NotificationResponse(
    String id,
    String type,
    String title,
    String message,
    Long boardId,
    String taskId,
    Long actorId,
    boolean read,
    Date createdAt
) {}
```

---

## Step 5 — MapStruct Mapper

**Create:** `src/main/java/com/billyow/app/boardang/notification/mapper/NotificationMapper.java`

```java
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
```

---

## Step 6 — Service Interface

**Create:** `src/main/java/com/billyow/app/boardang/notification/service/INotificationService.java`

```java
package com.billyow.app.boardang.notification.service;

import com.billyow.app.boardang.notification.DTO.NotificationResponse;
import com.billyow.app.boardang.notification.model.NotificationType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

public interface INotificationService {
    // Query
    List<NotificationResponse> getNotificationsForCurrentUser();
    List<NotificationResponse> getUnreadNotificationsForCurrentUser();
    long getUnreadCount();

    // Mutations
    NotificationResponse markAsRead(String notificationId);
    void markAllAsRead();
    void deleteNotification(String notificationId);
    void deleteAllForCurrentUser();

    // Internal — called by other services
    void send(Long recipientId, NotificationType type, String title,
              String message, Long boardId, String taskId, Long actorId);

    // SSE
    SseEmitter subscribe(Long userId);
}
```

---

## Step 7 — Service Implementation

**Create:** `src/main/java/com/billyow/app/boardang/notification/service/NotificationServiceImpl.java`

```java
package com.billyow.app.boardang.notification.service;

import com.billyow.app.boardang.auth.service.AuthService;
import com.billyow.app.boardang.exception.ResourceNotFoundException;
import com.billyow.app.boardang.notification.DTO.NotificationResponse;
import com.billyow.app.boardang.notification.mapper.NotificationMapper;
import com.billyow.app.boardang.notification.model.Notification;
import com.billyow.app.boardang.notification.model.NotificationType;
import com.billyow.app.boardang.notification.repository.INotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements INotificationService {

    private final INotificationRepository notificationRepository;
    private final NotificationMapper notificationMapper;
    private final AuthService authService;

    // userId → list of active SSE emitters (a user may have multiple tabs)
    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    // ==================== Query ====================

    @Override
    public List<NotificationResponse> getNotificationsForCurrentUser() {
        Long userId = authService.getCurrentUserId();
        return notificationMapper.toResponseList(
            notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId)
        );
    }

    @Override
    public List<NotificationResponse> getUnreadNotificationsForCurrentUser() {
        Long userId = authService.getCurrentUserId();
        return notificationMapper.toResponseList(
            notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(userId)
        );
    }

    @Override
    public long getUnreadCount() {
        return notificationRepository.countByRecipientIdAndReadFalse(
            authService.getCurrentUserId()
        );
    }

    // ==================== Mutations ====================

    @Override
    public NotificationResponse markAsRead(String notificationId) {
        Notification n = findOwnedNotification(notificationId);
        n.setRead(true);
        notificationRepository.save(n);
        return notificationMapper.toResponse(n);
    }

    @Override
    public void markAllAsRead() {
        Long userId = authService.getCurrentUserId();
        var unread = notificationRepository
                .findByRecipientIdAndReadFalseOrderByCreatedAtDesc(userId);
        unread.forEach(n -> n.setRead(true));
        notificationRepository.saveAll(unread);
    }

    @Override
    public void deleteNotification(String notificationId) {
        notificationRepository.delete(findOwnedNotification(notificationId));
    }

    @Override
    public void deleteAllForCurrentUser() {
        notificationRepository.deleteByRecipientId(authService.getCurrentUserId());
    }

    // ==================== Fire notification ====================

    @Override
    public void send(Long recipientId, NotificationType type, String title,
                     String message, Long boardId, String taskId, Long actorId) {
        // Don't notify yourself
        if (recipientId.equals(authService.getCurrentUserId())) return;

        var notification = new Notification();
        notification.setRecipientId(recipientId);
        notification.setType(type.name());
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setBoardId(boardId);
        notification.setTaskId(taskId);
        notification.setActorId(actorId);
        notification.setRead(false);
        notificationRepository.save(notification);

        // Push to SSE subscribers
        pushToEmitters(recipientId, notificationMapper.toResponse(notification));
    }

    // ==================== SSE ====================

    @Override
    public SseEmitter subscribe(Long userId) {
        SseEmitter emitter = new SseEmitter(0L); // no timeout (keep-alive)

        emitters.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        // Clean up when the connection closes
        Runnable cleanup = () -> {
            var list = emitters.get(userId);
            if (list != null) {
                list.remove(emitter);
                if (list.isEmpty()) emitters.remove(userId);
            }
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());

        return emitter;
    }

    // ==================== Helpers ====================

    private Notification findOwnedNotification(String notificationId) {
        var n = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (!n.getRecipientId().equals(authService.getCurrentUserId())) {
            throw new ResourceNotFoundException("Notification not found");
        }
        return n;
    }

    private void pushToEmitters(Long userId, NotificationResponse response) {
        var list = emitters.get(userId);
        if (list == null) return;
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event()
                        .name("notification")
                        .data(response));
            } catch (IOException e) {
                emitter.complete();
            }
        }
    }
}
```

> **Key SSE design decisions:**
> - `ConcurrentHashMap` + `CopyOnWriteArrayList` allows multiple tabs per user.
> - `SseEmitter(0L)` means no server-side timeout — the connection stays open.
> - On `send()`, the notification is **both persisted AND pushed** in real time.
> - If the client is offline, they'll see it on next `GET /notifications`.

---

## Step 8 — REST Controller

**Create:** `src/main/java/com/billyow/app/boardang/notification/controller/NotificationController.java`

```java
package com.billyow.app.boardang.notification.controller;

import com.billyow.app.boardang.notification.DTO.NotificationResponse;
import com.billyow.app.boardang.notification.service.INotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final INotificationService notificationService;

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> getAll() {
        return ResponseEntity.ok(notificationService.getNotificationsForCurrentUser());
    }

    @GetMapping("/unread")
    public ResponseEntity<List<NotificationResponse>> getUnread() {
        return ResponseEntity.ok(notificationService.getUnreadNotificationsForCurrentUser());
    }

    @GetMapping("/unread/count")
    public ResponseEntity<Long> getUnreadCount() {
        return ResponseEntity.ok(notificationService.getUnreadCount());
    }

    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<NotificationResponse> markAsRead(@PathVariable String notificationId) {
        return ResponseEntity.ok(notificationService.markAsRead(notificationId));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<Void> markAllAsRead() {
        notificationService.markAllAsRead();
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{notificationId}")
    public ResponseEntity<Void> delete(@PathVariable String notificationId) {
        notificationService.deleteNotification(notificationId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteAll() {
        notificationService.deleteAllForCurrentUser();
        return ResponseEntity.noContent().build();
    }
}
```

---

## Step 9 — SSE Controller

**Create:** `src/main/java/com/billyow/app/boardang/notification/controller/NotificationSseController.java`

```java
package com.billyow.app.boardang.notification.controller;

import com.billyow.app.boardang.auth.service.AuthService;
import com.billyow.app.boardang.notification.service.INotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationSseController {

    private final INotificationService notificationService;
    private final AuthService authService;

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        Long userId = authService.getCurrentUserId();
        return notificationService.subscribe(userId);
    }
}
```

> **Client-side usage** (JavaScript):
> ```js
> const es = new EventSource('/api/v1/notifications/stream', {
>   headers: { 'Authorization': 'Bearer <token>' }
> });
> // Note: native EventSource doesn't support headers.
> // Use a library like 'eventsource' (Node) or fetch-event-source for auth headers.
> es.addEventListener('notification', (event) => {
>   const notification = JSON.parse(event.data);
>   console.log(notification);
> });
> ```

> [!WARNING]
> **SSE + Auth caveat:** The native browser `EventSource` API does **not** support custom headers. Your Angular frontend will need to either:
> - Use [`fetch-event-source`](https://www.npmjs.com/package/@microsoft/fetch-event-source) (recommended) which supports headers, or
> - Pass the token as a query param: `/api/v1/notifications/stream?token=<jwt>` and update your `JwtAuthenticationFilter` to also check for a `token` query param.

---

## Step 10 — Integrate into Existing Services

These are the **only existing files you modify**. The changes are small — inject `INotificationService` and add `send()` calls.

### 10a — BoardServiceImpl.java

**File:** `src/main/java/com/billyow/app/boardang/board/service/BoardServiceImpl.java`

**What to change:**

1. **Add import:**
   ```java
   import com.billyow.app.boardang.notification.model.NotificationType;
   import com.billyow.app.boardang.notification.service.INotificationService;
   ```

2. **Add field** (it will be auto-injected via `@RequiredArgsConstructor`):
   ```java
   private final INotificationService notificationService;
   ```

3. **In `addMember()`** — after `boardRepository.save(board)`, add:
   ```java
   notificationService.send(
       user.getId(),
       NotificationType.BOARD_MEMBER_ADDED,
       "You were added to board '" + board.getTitle() + "'",
       null, boardId, null, currentUserId
   );
   ```

4. **In `removeMember()`** — after `boardRepository.save(board)`, add:
   ```java
   notificationService.send(
       userId,
       NotificationType.BOARD_MEMBER_REMOVED,
       "You were removed from board '" + board.getTitle() + "'",
       null, boardId, null, currentUserId
   );
   ```

---

### 10b — TaskServiceImpl.java

**File:** `src/main/java/com/billyow/app/boardang/task/service/TaskServiceImpl.java`

**What to change:**

1. **Add import:**
   ```java
   import com.billyow.app.boardang.notification.model.NotificationType;
   import com.billyow.app.boardang.notification.service.INotificationService;
   ```

2. **Add field** (auto-injected via `@AllArgsConstructor`):
   ```java
   private final INotificationService notificationService;
   ```

3. **In `assignCollaborator()`** — after `taskRepository.save(task)`, add:
   ```java
   notificationService.send(
       collaboratorId, NotificationType.TASK_ASSIGNED,
       "You were assigned to task '" + task.getTitle() + "'",
       null, boardId, taskId, currentUserId
   );
   ```

4. **In `unassignCollaborator()`** — after `taskRepository.save(task)`, add:
   ```java
   notificationService.send(
       collaboratorId, NotificationType.TASK_UNASSIGNED,
       "You were unassigned from task '" + task.getTitle() + "'",
       null, boardId, taskId, currentUserId
   );
   ```

5. **In `moveTaskToColumn()`** — after `taskRepository.save(task)`, add:
   ```java
   for (Long collabId : task.getCollaboratorsIds()) {
       notificationService.send(
           collabId, NotificationType.TASK_MOVED,
           "Task '" + task.getTitle() + "' was moved",
           null, boardId, taskId, userId
       );
   }
   ```

6. **In `deleteByTaskId()`** — **before** `taskRepository.deleteById(...)`, add:
   ```java
   for (Long collabId : taskToDelete.getCollaboratorsIds()) {
       notificationService.send(
           collabId, NotificationType.TASK_DELETED,
           "Task '" + taskToDelete.getTitle() + "' was deleted",
           null, boardId, null, currentUserId
       );
   }
   ```

---

## New Endpoints Summary

| Method | Path | Response | Description |
|--------|------|----------|-------------|
| GET | `/api/v1/notifications` | `List<NotificationResponse>` (200) | All notifications (newest first) |
| GET | `/api/v1/notifications/unread` | `List<NotificationResponse>` (200) | Unread only |
| GET | `/api/v1/notifications/unread/count` | `Long` (200) | Unread count (for badges) |
| PATCH | `/api/v1/notifications/{id}/read` | `NotificationResponse` (200) | Mark one as read |
| PATCH | `/api/v1/notifications/read-all` | `204` | Mark all as read |
| DELETE | `/api/v1/notifications/{id}` | `204` | Delete one |
| DELETE | `/api/v1/notifications` | `204` | Delete all |
| GET | `/api/v1/notifications/stream` | `text/event-stream` | SSE real-time stream |

All endpoints require `Authorization: Bearer <token>`. No SecurityConfig changes needed.

---

## Verification Checklist

After implementing, test in this order:

1. `./mvnw compile` — must compile cleanly (MapStruct generates mapper impl)
2. `./mvnw test` — existing tests must pass
3. Register two users (A, B), login both
4. User A creates a board → no notification
5. User A adds User B to board → `GET /notifications` as B → should see `BOARD_MEMBER_ADDED`
6. User A creates a task, assigns User B → B gets `TASK_ASSIGNED`
7. User A moves the task → B gets `TASK_MOVED`
8. `GET /notifications/unread/count` as B → correct number
9. `PATCH /notifications/{id}/read` → mark one as read, verify response
10. `PATCH /notifications/read-all` → all marked read
11. `DELETE /notifications/{id}` → deleted
12. Test SSE: open `/notifications/stream` as B, then have A trigger an event → event arrives in real time
13. Verify TTL: check that MongoDB created the TTL index on `notifications.createdAt` (`db.notifications.getIndexes()`)

---

## Files Checklist

| # | File | Action |
|---|------|--------|
| 1 | `notification/model/Notification.java` | CREATE |
| 2 | `notification/model/NotificationType.java` | CREATE |
| 3 | `notification/repository/INotificationRepository.java` | CREATE |
| 4 | `notification/DTO/NotificationResponse.java` | CREATE |
| 5 | `notification/mapper/NotificationMapper.java` | CREATE |
| 6 | `notification/service/INotificationService.java` | CREATE |
| 7 | `notification/service/NotificationServiceImpl.java` | CREATE |
| 8 | `notification/controller/NotificationController.java` | CREATE |
| 9 | `notification/controller/NotificationSseController.java` | CREATE |
| 10 | `board/service/BoardServiceImpl.java` | MODIFY |
| 11 | `task/service/TaskServiceImpl.java` | MODIFY |
