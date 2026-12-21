#!/usr/bin/env bash
# docs/AGENT.md의 모의 서버 설정으로 시작한 뒤 실행한다.
set -euo pipefail
cd "$(dirname "$0")/.."
url=http://127.0.0.1:8080/api/v1/agent/chat
db() {
  docker compose exec -T pgvector psql -X -v ON_ERROR_STOP=1 -U commerce -d commerce_agent "$@"
}

check_chat() {
  local payload response
  payload=$(jq -nc --arg msg "$1" --arg id "${3:-}" '{message:$msg} + (if $id=="" then {} else {sessionId:$id} end)')
  response=$(curl -sS --max-time 10 "$url" --json "$payload")
  printf '\n%s\n' "$1"
  jq -c '{sessionId,reasonCode,message,quickReplies}' <<<"$response"
  if ! jq -e --arg reason "$2" --arg id "${3:-}" '.reasonCode==$reason and (.sessionId!=null) and ($id=="" or .sessionId==$id)' <<<"$response" >/dev/null; then
    echo "예상 결과 $2. 서버 설정, 샘플 주문과 최근 60초 요청 수를 확인하세요." >&2
    exit 1
  fi
  sid=$(jq -r .sessionId <<<"$response")
}

check_chat 'A123 주문 조회' ORDER_SUMMARY
# 직접 처리한 첫 요청으로 서버 모드를 확인한 후 자유 문장을 보낸다.
mode=$(db -At -v sid="$sid" <<'SQL'
SELECT mode FROM agent_turn_usage WHERE session_id=:'sid';
SQL
)
[[ "$mode" == mock ]] || { echo '모의 채팅 서버인지 확인하세요.' >&2; exit 1; }
check_chat 'C305 주문 조회' ORDER_UNKNOWN
check_chat 'A123 주문 조회 이름: 홍길동 010-1234-5678 demo@example.org' ORDER_SUMMARY
private_id=$sid

check_chat '교환하고 싶어요' ORDER_REQUIRED
multi=$sid
check_chat 'A123' SIZE_REQUIRED "$multi"
check_chat 'L' WEAR_REQUIRED "$multi"
check_chat '안 입었고 택도 있어요' QUANTITY_REQUIRED "$multi"
check_chat '1개' ELIGIBLE "$multi"

check_chat 'A123 L로 교환 1개 미착용 택 부착' ELIGIBLE
direct=$sid
check_chat 'A123 교환 말고 반품하고 싶어요' WEAR_REQUIRED
free=$sid

echo '11번째 요청'
limited=$(curl -sS --max-time 10 -i "$url" --json '{"message":"주문 조회"}')
echo "$limited"
grep -Eq '^HTTP/[^ ]+ 429' <<<"$limited" || { echo '분당 한도 10회 설정을 확인하세요.' >&2; exit 1; }
grep -Eiq '^Retry-After: [1-9][0-9]*' <<<"$limited"
grep -q 'RATE_LIMIT_EXCEEDED' <<<"$limited"

result=$(db -v privacy="$private_id" -v multi="$multi" -v direct="$direct" -v free="$free" <<'SQL'
SELECT content AS masked_message
FROM agent_message WHERE session_id=:'privacy' AND role='USER';

SELECT CASE session_id WHEN :'multi' THEN 'multi' WHEN :'direct' THEN 'direct' ELSE 'free' END AS scenario,
       route, mode, chat_calls, embedding_calls, duration_ms, successful
FROM agent_turn_usage
WHERE session_id IN (:'multi', :'direct', :'free')
ORDER BY id;

SELECT tool_name, content AS reason_code
FROM agent_message WHERE session_id=:'free' AND role='TOOL';

SELECT
  (SELECT content = '[주문번호] 주문 조회 [비공개] [비공개] [비공개]'
   FROM agent_message WHERE session_id=:'privacy' AND role='USER')
  AND (SELECT count(*)=6 AND bool_and(successful AND route='DIRECT' AND chat_calls=0 AND embedding_calls=0)
       FROM agent_turn_usage WHERE session_id IN (:'direct', :'multi'))
  AND (SELECT successful AND route='MODEL' AND chat_calls=1 AND embedding_calls=0
       FROM agent_turn_usage WHERE session_id=:'free')
  AND (SELECT tool_name='checkReturn' FROM agent_message WHERE session_id=:'free' AND role='TOOL')
  AS verified \gset
\if :verified
  \echo 'PASS'
\else
  \echo 'FAIL'
\endif
SQL
)
echo "$result"
grep -qx PASS <<<"$result"
