# 接口契约

> 所有 Java 接口返回 `Result<T>`；Python 接口直接返回 Pydantic 模型。
> 内部调用（Java → Python）带 `X-Internal-Token`（HMAC-SHA256）和 `X-Trace-Id`。

## 通用响应

```java
public record Result<T>(int code, String message, T data) {
    public static <T> Result<T> ok(T data) { return new Result<>(0, "success", data); }
    public static <T> Result<T> fail(int code, String msg) { return new Result<>(code, msg, null); }
}

public record PageResp<T>(long total, long page, long size, List<T> records) {}
```

---

## 一、鉴权

### POST /api/auth/login

```java
public record LoginReq(
    @NotBlank String username,
    @NotBlank String password
) {}

public record LoginResp(
    String token,
    String tokenType,      // "Bearer"
    long expiresIn,        // 秒
    UserInfo user
) {}

public record UserInfo(
    Long id,
    String username,
    String nickname,
    List<String> roles
) {}
```

### GET /api/auth/me

返回当前登录用户 `Result<UserInfo>`。

### PUT /api/auth/password

```java
public record ChangePasswordReq(
    @NotBlank String oldPassword,
    @NotBlank @Size(min = 6, max = 64) String newPassword
) {}
```

校验原密码后修改本人密码，返回 `Result<Void>`。

### POST /api/auth/logout

将当前用户加入 JWT 黑名单（Redis `blacklist:user:{userId}`，TTL 为 token 有效期）并移出在线列表，返回 `Result<Void>`。此后旧 token 访问任何接口均返回 401。

---

## 二、项目

### POST /api/projects

```java
public record ProjectCreateReq(
    @NotBlank @Size(max = 200) String projectName,
    @Size(max = 200) String tenderer,
    LocalDateTime bidDeadline,
    @Size(max = 500) String description
) {}

public record ProjectResp(
    Long id,
    String projectName,
    String tenderer,
    LocalDateTime bidDeadline,
    String description,
    Integer status,          // 0-进行中 1-已完成 2-已归档
    LocalDateTime createdAt
) {}
```

### GET /api/projects?page=1&size=10

返回 `Result<PageResp<ProjectResp>>`

### GET /api/projects/{id}

返回单个项目 `Result<ProjectResp>`（项目不存在或已删除时返回 404）。

### PUT /api/projects/{id}

```java
public record ProjectUpdateReq(
    @NotBlank @Size(max = 200) String projectName,
    @Size(max = 200) String tenderer,
    LocalDateTime bidDeadline,
    @Size(max = 500) String description
) {}
```

返回 `Result<ProjectResp>`

### PUT /api/projects/{id}/status

```java
public record ProjectStatusReq(@NotNull @Min(0) @Max(2) Integer status) {}
```

返回 `Result<ProjectResp>`

### DELETE /api/projects/{id}

逻辑删除（`deleted=1`），返回 `Result<Void>`

### GET /api/projects/{id}/stats

```java
public record ProjectStatsResp(
    long taskCount,                        // 审查任务数
    long doneCount,                        // 已完成任务数
    long issueCount,                       // 问题总数
    Map<Integer, Long> severityDistribution, // 严重度分布
    List<RuleCount> ruleDistribution       // 规则命中分布
) {
    public record RuleCount(String ruleCode, long count) {}
}
```

---

## 三、文档（分片上传）

### POST /api/projects/{id}/documents/init

```java
public record UploadInitReq(
    @NotBlank String fileName,
    @NotNull @Positive Long fileSize,
    @NotBlank @Pattern(regexp = "^[a-f0-9]{64}$") String fileHash,
    @NotNull @Min(1) Integer totalChunks
) {}

public record UploadInitResp(
    String uploadId,
    List<Integer> uploadedChunks,   // 已上传分片，断点续传用
    boolean instant                 // true = 秒传
) {}
```

### POST /api/projects/{id}/documents/upload

`multipart/form-data`：`uploadId`、`chunkIndex`、`file`

```java
public record UploadChunkResp(
    String uploadId,
    int chunkIndex,
    int uploadedCount
) {}
```

### POST /api/projects/{id}/documents/complete

```java
public record UploadCompleteReq(@NotBlank String uploadId) {}

public record DocumentResp(
    Long id,
    Long projectId,
    String fileName,
    Long fileSize,
    Integer pageCount,
    Integer version,
    Integer parseStatus,     // 0-待解析 1-解析中 2-成功 3-失败
    LocalDateTime createdAt
) {}
```

### GET /api/projects/{id}/documents

返回 `Result<List<DocumentResp>>`

### DELETE /api/projects/{id}/documents/{documentId}

逻辑删除文档并清理 MinIO 对象，返回 `Result<Void>`

---

## 四、审查

### POST /api/projects/{id}/review

```java
public record ReviewStartReq(
    @NotNull Long documentId
) {}
```

规则参数由服务端从 `rule_config` 表（`enabled=1`）读取，随 MQ 消息下发；未配置时使用代码内默认值。

### GET /api/review-tasks/{id}

```java
public record ReviewTaskResp(
    Long id,
    Long projectId,
    Long documentId,
    Integer status,          // 0-待解析 1-解析中 2-审查中 3-完成 4-失败 5-已取消
    Integer progress,        // 0-100
    Integer issueCount,
    Integer fatalCount,
    String errorMessage,
    LocalDateTime startedAt,
    LocalDateTime finishedAt
) {}
```

### GET /api/projects/{id}/review-tasks?page=1&size=10

返回 `Result<PageResp<ReviewTaskResp>>`（项目下审查任务历史）

### POST /api/review-tasks/{id}/retry

仅 `status=4`（失败）的任务可重试：重置状态为 0 并重发 MQ，返回 `Result<Long>`（taskId）。

### POST /api/review-tasks/{id}/cancel

仅进行中（status ∈ {0,1,2}）的任务可取消：置为 5（已取消）并记录完成时间，返回 `Result<Void>`。发起审查时用 Redis 分布式锁（`lock:review:doc:{documentId}`）防止并发重复提交。

### GET /api/review-tasks/{id}/issues

```java
public record ReviewIssueResp(
    Long id,
    String ruleCode,
    Integer severity,        // 1-致命 2-严重 3-一般
    String chapter,
    Integer pageNo,
    String content,
    String suggestion,
    String legalBasis,
    Integer reviewStatus,    // 0-待复核 1-已确认 2-误报
    String reviewRemark,
    LocalDateTime reviewedAt
) {}
```

### PUT /api/review-tasks/{taskId}/issues/{issueId}/review

仅 `ADMIN` / `REVIEWER` 角色可调用；任务必须已完成（status=3）。

```java
public record ReviewIssueReviewReq(
    @NotNull @Min(1) @Max(2) Integer status,   // 1-已确认 2-误报
    @Size(max = 500) String remark             // 复核意见
) {}
```

返回 `Result<ReviewIssueResp>`。导出 Word 报告时自动排除「误报」问题。

### PUT /api/review-tasks/{taskId}/issues/batch-review

仅 `ADMIN` / `REVIEWER` 角色可调用；任务必须已完成（status=3）。批量复核问题，返回 `Result<Integer>`（受影响行数）。

```java
public record ReviewIssueBatchReviewReq(
    @NotEmpty List<Long> issueIds,
    @NotNull @Min(1) @Max(2) Integer status,   // 1-已确认 2-误报
    @Size(max = 500) String remark
) {}
```

### GET /api/review-tasks/{id}/issues/export

导出问题清单为 Excel，返回 `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`（EasyExcel，含序号/规则/严重度/章节/页码/问题/建议/法规依据/复核状态）。

### GET /api/review-tasks/{id}/report

返回 `application/vnd.openxmlformats-officedocument.wordprocessingml.document`（Word 报告）

---

## 五、对话（SSE）

### POST /api/chat/sessions

```java
public record ChatSessionCreateReq(
    Long projectId,   // 可空
    String title      // 可空，默认「新对话」
) {}
```

返回 `Result<Long>`（sessionId）。

### GET /api/chat/sessions?projectId=&page=1&size=10

返回 `Result<PageResp<ChatSessionResp>>`（普通用户仅本人会话，管理员可见全部）

```java
public record ChatSessionResp(
    Long id,
    Long projectId,
    String title,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) {}
```

### GET /api/chat/sessions/{id}/messages

返回 `Result<List<ChatMessageResp>>`（按 id 升序）

```java
public record ChatMessageResp(
    Long id,
    String role,          // user / assistant
    String content,
    String citations,     // JSON 字符串，可空
    LocalDateTime createdAt
) {}
```

### DELETE /api/chat/sessions/{id}

删除会话及其消息，返回 `Result<Void>`

### POST /api/chat/stream

```java
public record ChatReq(
    @NotNull Long sessionId,
    @NotBlank String question,
    List<ChatMessage> history   // 可空
) {}

public record ChatMessage(String role, String content) {}
```

SSE 事件格式（与 Python 侧一致）：

```
event: context
data: {"documents":[{"content":"...","page_no":12,"chapter":"第三章 业绩","score":0.83}]}

event: answer
data: {"delta":"第 3 章的业绩证明缺少"}

event: done
data: {"citations":[{"page_no":12,"chapter":"第三章 业绩","snippet":"..."}]}
```

回答完成后，Java 将 user/assistant 消息写入 `chat_message`（assistant 带 citations）。

---

## 六、仪表盘与通知

### GET /api/dashboard?days=7

仅 `ADMIN`。返回 `Result<DashboardResp>`（全局统计）：

```java
public record DashboardResp(
    long projectCount, long documentCount, long taskCount, long issueCount, long userCount,
    Map<Integer, Long> severityDistribution,   // 严重度分布
    List<TrendPoint> trend,                    // 近 N 天问题趋势
    List<RuleCount> topRules                   // 命中 Top10 规则
) {
    public record TrendPoint(String day, long count) {}
    public record RuleCount(String ruleCode, long count) {}
}
```

### 通知中心

```java
public record NotificationResp(
    Long id, String title, String content,
    Integer type,          // 1-系统 2-审查完成 3-任务失败
    Long bizId,            // 关联业务ID（如 taskId）
    Integer readFlag,      // 0-未读 1-已读
    LocalDateTime createdAt
) {}
```

- `GET /api/notifications?page=1&size=10&readFlag=` → `Result<PageResp<NotificationResp>>`（仅本人）
- `GET /api/notifications/unread-count` → `Result<Long>`
- `PUT /api/notifications/{id}/read` → 标记已读
- `PUT /api/notifications/read-all` → 全部已读，返回 `Result<Integer>`（受影响行数）

审查完成/失败时，`ReviewService` 回调自动向项目创建人推送通知。

---

## 七、管理端（ADMIN）

> 以下接口均要求 `ROLE_ADMIN`，非管理员返回 403。

### 规则配置

```java
public record RuleConfigResp(
    Long id,
    String ruleCode,
    String ruleName,
    Integer ruleType,       // 1-页数 2-目录 3-业绩 4-混装 5-时间 6-签章
    String configJson,
    Integer severity,       // 1-致命 2-严重 3-一般
    Integer enabled         // 1-启用 0-停用
) {}

public record RuleConfigUpdateReq(
    @Min(1) @Max(3) Integer severity,   // 可空
    String configJson,                  // 可空，必须合法 JSON
    @Min(0) @Max(1) Integer enabled     // 可空
) {}
```

- `GET /api/admin/rules` → `Result<List<RuleConfigResp>>`
- `PUT /api/admin/rules/{id}` → `Result<RuleConfigResp>`

### 知识库

```java
public record KnowledgeDocReq(
    @NotBlank @Size(max = 255) String title,
    @NotNull @Min(1) @Max(3) Integer docType,   // 1-法规 2-范本 3-规范
    @NotBlank String content
) {}

public record KnowledgeDocResp(
    Long id,
    String title,
    Integer docType,
    Integer chunkCount,     // 切片数
    Integer status,         // 0-待向量化 1-已向量化 2-失败
    LocalDateTime createdAt
) {}
```

- `GET /api/admin/knowledge` → `Result<List<KnowledgeDocResp>>`
- `POST /api/admin/knowledge` → 创建并同步 RAG 索引
- `PUT /api/admin/knowledge/{id}` → 更新并重新同步
- `DELETE /api/admin/knowledge/{id}` → 删除并重新同步

### 用户

```java
public record UserResp(Long id, String username, String nickname, String email,
                       Integer status, List<String> roles, LocalDateTime createdAt) {}
public record UserCreateReq(@NotBlank String username, @NotBlank @Size(min = 6, max = 64) String password,
                            String nickname, String email, List<String> roles) {}
public record UserStatusReq(@NotNull @Min(0) @Max(1) Integer status) {}
public record UserPasswordReq(@NotBlank @Size(min = 6, max = 64) String password) {}
```

- `GET /api/admin/users?page=1&size=10&keyword=` → `Result<PageResp<UserResp>>`
- `POST /api/admin/users` → 创建（roles 缺省 `USER`）
- `PUT /api/admin/users/{id}/status` → 启停（不能禁用当前登录账号）
- `PUT /api/admin/users/{id}/password` → 重置密码

### 操作审计日志

- `GET /api/admin/audit-logs?page=1&size=10&keyword=&module=` → `Result<PageResp<AuditLogResp>>`

标注 `@AuditLog` 的写操作经 AOP 切面异步落库（`audit_log` 表），记录操作人、模块、方法、URI、参数、IP、耗时、成功与否。

### 登录日志与在线用户

```java
public record LoginLogResp(Long id, Long userId, String username, String ip, String userAgent,
                           Integer success, String message, LocalDateTime createdAt) {}
public record OnlineUserResp(Long userId, String username, Long lastActiveAt) {}
```

- `GET /api/admin/login-logs?page=1&size=10&username=&success=` → `Result<PageResp<LoginLogResp>>`
- `GET /api/admin/online-users` → `Result<List<OnlineUserResp>>`（Redis ZSet `online:users`，按 token 有效期过滤）
- `POST /api/admin/online-users/{userId}/kick` → 强制下线（写 JWT 黑名单并移出在线列表）

---

## 八、Python AI 模块

### POST /v1/parse

```python
class Chapter(BaseModel):
    title: str
    page_no: int
    level: int = 1

class ParseReq(BaseModel):
    document_id: int
    file_path: str
    file_name: str

class ParseResp(BaseModel):
    document_id: int
    page_count: int
    chapters: list[Chapter]
```

### POST /v1/review

```python
class RuleConfig(BaseModel):
    code: str
    config: dict = {}

class ReviewReq(BaseModel):
    document_id: int
    rule_codes: list[str] = []
    rules: list[RuleConfig] = []

class ReviewIssue(BaseModel):
    rule_code: str
    severity: int = Field(ge=1, le=3)
    chapter: str | None = None
    page_no: int | None = None
    content: str
    suggestion: str
    legal_basis: str | None = None

class ReviewResp(BaseModel):
    document_id: int
    issues: list[ReviewIssue]
```

### POST /v1/retrieve

```python
class RetrieveReq(BaseModel):
    query: str
    top_k: int = 5

class RetrievedDoc(BaseModel):
    content: str
    page_no: int | None = None
    chapter: str | None = None
    score: float

class RetrieveResp(BaseModel):
    documents: list[RetrievedDoc]
```

### POST /v1/chat/stream

```python
class ChatMessage(BaseModel):
    role: str
    content: str

class ChatReq(BaseModel):
    question: str
    session_id: int
    history: list[ChatMessage] = []
```

SSE 事件格式同 Java 侧（`context` / `answer` / `done`）。

---

### POST /v1/knowledge/sync

```python
class KnowledgeDoc(BaseModel):
    id: int | None = None
    title: str
    content: str

class KnowledgeSyncReq(BaseModel):
    documents: list[KnowledgeDoc] = []

class KnowledgeSyncResp(BaseModel):
    chunk_count: int                                  # 总切片数
    documents: list[KnowledgeDocChunkCount] = []     # 每个文档的切片数
```

Java 在知识库增删改后与启动时推送全量文档，Python 以「内置法规文件 + 推送文档」重建内存索引。

---

## 九、内部鉴权

Java 调 Python 时：

```http
POST /v1/chat/stream
X-Internal-Token: {hmac_sha256(body + timestamp)}
X-Timestamp: {unix_seconds}
X-Trace-Id: {uuid}
Content-Type: application/json
```

Python 校验：

```python
def verify_hmac(token: str, timestamp: int, body: bytes) -> None:
    if abs(time.time() - timestamp) > 300:
        raise HTTPException(401, "timestamp expired")
    expected = hmac.new(SECRET.encode(), body + str(timestamp).encode(), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected, token):
        raise HTTPException(401, "invalid token")
```
