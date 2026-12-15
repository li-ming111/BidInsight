#!/usr/bin/env bash
# 标智审端到端演示：登录 → 建项目 → 上传 → 审查 → 问题清单
set -euo pipefail

BASE="${BASE:-http://localhost:8080}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SAMPLE="${SAMPLE:-$ROOT/scripts/sample/标书样例.pdf}"
PY="${PYTHON:-python}"
export PYTHONUTF8=1
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

jget() { "$PY" -c "import sys,json;print(json.load(sys.stdin)$1)"; }

if [ ! -f "$SAMPLE" ]; then
  echo "==> 生成样例标书"
  "$PY" "$ROOT/scripts/gen_sample.py"
fi

echo "==> 登录"
TOKEN=$(curl -sf -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | jget "['data']['token']")

echo "==> 创建项目"
# Git Bash 下 -d 中文会按 GBK 发送，统一用 Python 写 UTF-8 请求体
"$PY" - "$TMP" <<'PYEOF'
import json, os, sys
tmp = sys.argv[1]
with open(os.path.join(tmp, "project.json"), "w", encoding="utf-8") as f:
    json.dump({"projectName": "演示项目", "tenderer": "演示招标人",
               "bidDeadline": "2026-06-30 09:00:00"}, f, ensure_ascii=False)
PYEOF
PROJECT_ID=$(curl -sf -X POST "$BASE/api/projects" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' --data-binary @"$TMP/project.json" | jget "['data']['id']")

echo "==> 初始化上传"
HASH=$(sha256sum "$SAMPLE" | cut -d' ' -f1)
"$PY" - "$TMP" "$SAMPLE" "$HASH" <<'PYEOF'
import json, os, sys
tmp, sample, file_hash = sys.argv[1], sys.argv[2], sys.argv[3]
with open(os.path.join(tmp, "init.json"), "w", encoding="utf-8") as f:
    json.dump({"fileName": os.path.basename(sample), "fileSize": os.path.getsize(sample),
               "fileHash": file_hash, "totalChunks": 1}, f, ensure_ascii=False)
PYEOF
UPLOAD_ID=$(curl -sf -X POST "$BASE/api/projects/$PROJECT_ID/documents/init" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' --data-binary @"$TMP/init.json" | jget "['data']['uploadId']")

echo "==> 上传分片"
curl -sf -X POST "$BASE/api/projects/$PROJECT_ID/documents/upload" -H "Authorization: Bearer $TOKEN" \
  -F "uploadId=$UPLOAD_ID" -F "chunkIndex=0" -F "file=@$SAMPLE" > /dev/null

echo "==> 合并文件"
DOC_ID=$(curl -sf -X POST "$BASE/api/projects/$PROJECT_ID/documents/complete" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d "{\"uploadId\":\"$UPLOAD_ID\"}" | jget "['data']['id']")

echo "==> 发起审查"
TASK_ID=$(curl -sf -X POST "$BASE/api/projects/$PROJECT_ID/review" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d "{\"documentId\":$DOC_ID}" | jget "['data']")

echo "==> 轮询审查状态 (taskId=$TASK_ID)"
for _ in $(seq 1 60); do
  STATUS=$(curl -sf "$BASE/api/review-tasks/$TASK_ID" -H "Authorization: Bearer $TOKEN")
  CODE=$(echo "$STATUS" | jget "['data']['status']")
  PROGRESS=$(echo "$STATUS" | jget "['data']['progress']")
  echo "    status=$CODE progress=$PROGRESS%"
  if [ "$CODE" = "3" ]; then break; fi
  if [ "$CODE" = "4" ]; then echo "审查失败: $STATUS"; exit 1; fi
  sleep 2
done

echo "==> 问题清单"
curl -sf "$BASE/api/review-tasks/$TASK_ID/issues" -H "Authorization: Bearer $TOKEN" | "$PY" -c "
import sys, json
data = json.load(sys.stdin)['data']
names = {1: '致命', 2: '严重', 3: '一般'}
counts = {}
for issue in data:
    counts[issue['severity']] = counts.get(issue['severity'], 0) + 1
summary = '，'.join(f'{names[k]} {v} 个' for k, v in sorted(counts.items())) or '无'
print(f'共 {len(data)} 个问题：{summary}')
for issue in data:
    print(f\"  [{names[issue['severity']]}] {issue['ruleCode']} 第 {issue['pageNo']} 页 - {issue['content']}\")
"

echo "==> 复核问题（第一条标记为误报）"
ISSUE_ID=$(curl -sf "$BASE/api/review-tasks/$TASK_ID/issues" -H "Authorization: Bearer $TOKEN" | jget "['data'][0]['id']")
REVIEW_STATUS=$(curl -sf -X PUT "$BASE/api/review-tasks/$TASK_ID/issues/$ISSUE_ID/review" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"status":2}' | jget "['data']['reviewStatus']")
echo "    issueId=$ISSUE_ID reviewStatus=$REVIEW_STATUS（报告将排除误报）"

echo "==> 下载 Word 报告"
curl -sf "$BASE/api/review-tasks/$TASK_ID/report" -H "Authorization: Bearer $TOKEN" -o "$TMP/report.docx"
"$PY" - "$TMP/report.docx" <<'PYEOF'
import sys
from docx import Document
doc = Document(sys.argv[1])
print(f"    报告已生成：{len(doc.paragraphs)} 段落 / {len(doc.tables[0].rows) - 1} 条问题")
PYEOF

echo "==> 报告问答（SSE）"
"$PY" - "$TMP" <<'PYEOF'
import json, os, sys
tmp = sys.argv[1]
with open(os.path.join(tmp, "session.json"), "w", encoding="utf-8") as f:
    json.dump({"title": "演示问答"}, f, ensure_ascii=False)
with open(os.path.join(tmp, "chat.json"), "w", encoding="utf-8") as f:
    json.dump({"question": "投标有效期要求多少天"}, f, ensure_ascii=False)
PYEOF
SESSION_ID=$(curl -sf -X POST "$BASE/api/chat/sessions" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' --data-binary @"$TMP/session.json" | jget "['data']")
"$PY" - "$TMP" "$SESSION_ID" <<'PYEOF'
import json, os, sys
tmp, session_id = sys.argv[1], int(sys.argv[2])
path = os.path.join(tmp, "chat.json")
with open(path, encoding="utf-8") as f:
    data = json.load(f)
data["sessionId"] = session_id
with open(path, "w", encoding="utf-8") as f:
    json.dump(data, f, ensure_ascii=False)
PYEOF
curl -sfN -X POST "$BASE/api/chat/stream" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' --data-binary @"$TMP/chat.json" | grep -E '^event:' | sort | uniq -c
