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
    Integer status,          // 0-进行中 1-已完成 2-已归档
    LocalDateTime createdAt
) {}
```

### GET /api/projects?page=1&size=10

返回 `Result<PageResp<ProjectResp>>`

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
    Integer status,          // 0-待解析 1-解析中 2-审查中 3-完成 4-失败
    Integer progress,        // 0-100
    Integer issueCount,
    Integer fatalCount,
    String errorMessage,
    LocalDateTime startedAt,
    LocalDateTime finishedAt
) {}
```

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

## 六、Python AI 模块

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

## 七、内部鉴权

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
