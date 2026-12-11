# Boardang API — Endpoint Reference

All protected endpoints require:
```
Authorization: Bearer <accessToken>
```

---

## Auth

### `POST /api/v1/auth/register`
**Auth:** Public

**Body:**
| Field | Type | Required |
|-------|------|----------|
| name | String | yes |
| email | String | yes |
| password | String | yes |

**Returns:** `201 Created`
```json
{
  "id": 1,
  "name": "string",
  "email": "string",
  "createdAt": "date",
  "updatedAt": "date",
  "isActive": true,
  "role": "USER"
}
```

---

### `POST /api/v1/auth/login`
**Auth:** Public

**Body:**
| Field | Type | Required |
|-------|------|----------|
| email | String | yes |
| password | String | yes |

**Returns:** `200 OK`
```json
{
  "accessToken": "string",
  "refreshToken": "string",
  "tokenType": "Bearer",
  "expiresIn": 0,
  "refreshExpiresIn": 0
}
```

---

### `POST /api/v1/auth/refresh`
**Auth:** Public

**Body:**
| Field | Type | Required |
|-------|------|----------|
| refreshToken | String | yes |

**Returns:** `200 OK` — same shape as login response.

---

## Boards

### `GET /api/v1/boards`
**Auth:** Required

**Returns:** `200 OK`
```json
[
  {
    "id": 1,
    "title": "string",
    "description": "string",
    "createdAt": "date",
    "updatedAt": "date"
  }
]
```

---

### `POST /api/v1/boards`
**Auth:** Required

**Body:**
| Field | Type | Required |
|-------|------|----------|
| title | String | yes |
| description | String | no |

**Returns:** `201 Created`
```json
{
  "id": 1,
  "title": "string",
  "description": "string",
  "createdAt": "date",
  "updatedAt": "date",
  "owner": { "id": 1, "name": "string", "email": "string", "isActive": true },
  "columns": [],
  "members": []
}
```

---

### `GET /api/v1/boards/{boardId}`
**Auth:** Required

**Path params:** `boardId` (Long)

**Returns:** `200 OK` — full board object (same shape as POST response above).

---

### `DELETE /api/v1/boards/{boardId}`
**Auth:** Required — board owner only

**Path params:** `boardId` (Long)

**Returns:** `204 No Content`

---

## Board Members

### `GET /api/v1/boards/{boardId}/members`
**Auth:** Required

**Path params:** `boardId` (Long)

**Returns:** `200 OK`
```json
[
  {
    "user": { "id": 1, "name": "string", "email": "string", "isActive": true },
    "role": "MEMBER"
  }
]
```

---

### `POST /api/v1/boards/{boardId}/members`
**Auth:** Required — board owner/admin only

**Path params:** `boardId` (Long)

**Body:**
| Field | Type | Required |
|-------|------|----------|
| email | String (valid email) | yes |

**Returns:** `200 OK` — updated members list (same shape as GET members).

---

### `DELETE /api/v1/boards/{boardId}/members/{userId}`
**Auth:** Required — board owner/admin only

**Path params:** `boardId` (Long), `userId` (Long)

**Returns:** `204 No Content`

---

## Columns

### `POST /api/v1/boards/{boardId}/columns`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long)

**Body:**
| Field | Type | Required |
|-------|------|----------|
| title | String | yes |

**Returns:** `201 Created`
```json
{
  "id": 1,
  "title": "string",
  "position": 1.0,
  "tasks": []
}
```

---

### `PUT /api/v1/boards/{boardId}/columns/{columnId}`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long), `columnId` (Long)

**Body:**
| Field | Type | Required |
|-------|------|----------|
| title | String | no |
| position | Double | no |

**Returns:** `200 OK` — updated column object.

---

### `PATCH /api/v1/boards/{boardId}/columns/{columnId}/move`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long), `columnId` (Long)

**Body:**
| Field | Type | Required |
|-------|------|----------|
| afterColumnId | Long | no |
| beforeColumnId | Long | no |

**Returns:** `200 OK` — updated column object.

---

### `DELETE /api/v1/boards/{boardId}/columns/{columnId}`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long), `columnId` (Long)

**Returns:** `204 No Content`

---

### `GET /api/v1/boards/{boardId}/columns/count`
**Auth:** Required

**Path params:** `boardId` (Long)

**Returns:** `200 OK` — integer column count.

---

## Tasks

### `GET /api/v1/boards/{boardId}/tasks/{taskId}`
**Auth:** Required

**Path params:** `boardId` (Long), `taskId` (String)

**Returns:** `200 OK`
```json
{
  "id": "string",
  "title": "string",
  "description": "string",
  "priority": 1,
  "createdBy": { "id": 1, "name": "string", "email": "string", "isActive": true },
  "collaborators": []
}
```

---

### `POST /api/v1/boards/{boardId}/tasks`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long)

**Body:**
| Field | Type | Required |
|-------|------|----------|
| title | String | yes |
| description | String | no |
| priority | Integer | yes |
| columnId | Long | yes |

**Returns:** `201 Created` — task object (same shape as GET task).

---

### `PATCH /api/v1/boards/{boardId}/tasks/{taskId}`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long), `taskId` (String)

**Body:**
| Field | Type | Required |
|-------|------|----------|
| title | String | no |
| description | String | no |
| priority | Integer (≥ 0) | no |

**Returns:** `200 OK` — updated task object.

---

### `PATCH /api/v1/boards/{boardId}/tasks/{taskId}/move`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long), `taskId` (String)

**Body:**
| Field | Type | Required |
|-------|------|----------|
| newColumnId | Long | yes |

**Returns:** `200 OK` — updated task object.

---

### `DELETE /api/v1/boards/{boardId}/tasks/{taskId}`
**Auth:** Required — owner or ADMIN member

**Path params:** `boardId` (Long), `taskId` (String)

**Returns:** `204 No Content`

---

## Task Collaborators

### `POST /api/v1/boards/{boardId}/tasks/{taskId}/collaborators/{collaboratorId}`
**Auth:** Required

**Path params:** `boardId` (Long), `taskId` (String), `collaboratorId` (Long)

**Returns:** `200 OK` — updated task object with new collaborator added.

---

### `DELETE /api/v1/boards/{boardId}/tasks/{taskId}/collaborators/{collaboratorId}`
**Auth:** Required

**Path params:** `boardId` (Long), `taskId` (String), `collaboratorId` (Long)

**Returns:** `200 OK` — updated task object with collaborator removed.

---

## My Tasks

### `GET /api/v1/tasks/me`
**Auth:** Required

**Returns:** `200 OK` — list of all tasks where the authenticated user is a collaborator.
```json
[
  {
    "id": "string",
    "title": "string",
    "description": "string",
    "priority": 1,
    "createdBy": { "id": 1, "name": "string", "email": "string", "isActive": true },
    "collaborators": []
  }
]
```
