# 대화형 상담과 주문·정책 테스트 API

[프로젝트 소개](../README.md) · [실행 환경](GETTING_STARTED.md) · [IntelliJ 요청 모음](commerce.http) · [판정 기준](ARCHITECTURE.md#상담-판단)

[Phase 5 채팅 API](AGENT.md)는 `POST /api/v1/agent/chat`으로 `message`와 선택적 `sessionId`를 받습니다. 채팅 예시는 8080 포트를 사용합니다.

[정책 검색 테스트](#정책-검색-테스트)는 샘플 주문 없이 실행할 수 있습니다.

주문·상담 판단 API는 `local`과 `test` 프로필에서만 제공됩니다. 주문을 조회하고 요청 조건을 평가합니다. 실제 교환·반품 접수, 재고 예약, 사은품 회수 및 환불은 수행하지 않습니다. `memberId`는 테스트용 입력입니다. 인증 수단으로 사용할 수 없으므로 외부에 공개하지 마세요.

## 공통 오류 응답

Spring MVC에서 처리하는 오류는 HTTP 상태와 함께 `status`, `code`, `message`, `fields`를 반환합니다. `fields`에는 확인 가능한 입력 필드명만 담습니다. 예를 들어 검색 요청의 `topK`가 11이면 다음과 같이 응답합니다.

```json
{
  "status": 400,
  "code": "INVALID_REQUEST",
  "message": "요청 값을 확인하세요.",
  "fields": ["topK"]
}
```

| HTTP | 코드 | 예시 |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | `memberId` 누락, 잘못된 날짜나 수량, `topK` 범위 초과 |
| 400 | `INVALID_BODY` | JSON 구문 오류, 읽을 수 없는 본문 또는 잘못된 열거형 |
| 404 | `NOT_FOUND` | 주문 상세 조회 실패, 존재하지 않는 조항 |
| 405 | `METHOD_NOT_ALLOWED` | POST 전용 경로에 GET 요청 |
| 409 | `CONFLICT` | 동일 세션을 동시에 변경한 경우 |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | JSON 요청에 지원하지 않는 콘텐츠 유형 사용 |
| 429 | `RATE_LIMIT_EXCEEDED` | [회원별 채팅 요청 한도](AGENT.md#호출-제한과-타임아웃) 초과. `Retry-After` 헤더로 대기 시간(초) 확인 |
| 500 | `INTERNAL_SERVER_ERROR` | 처리하지 못한 내부 오류. 응답에서 예외 메시지와 스택 추적 제외 |
| 503 | `SERVICE_UNAVAILABLE` | 상담 도구 호출 실패 또는 도구 미선택 |
| 504 | `MODEL_TIMEOUT` | 채팅 또는 임베딩 모델 응답 시간 초과 |

그 밖의 MVC 오류 코드는 `HTTP_상태번호` 형식입니다. 정책 검색 결과가 없으면 HTTP 200과 `[]`를 반환합니다. 유효한 상담 요청에 대한 판단 보류도 HTTP 200이며 `decision`과 `reasonCode`로 구분합니다.

## 실행

처음이라면 [Phase 3 로컬 실습](GETTING_STARTED.md#phase-3-로컬-실습)에서 PostgreSQL, Flyway 스키마, 샘플 주문을 준비합니다. 8080에서 서버가 이미 실행 중이고 [A123 주문](http://127.0.0.1:8080/test/orders/A123?memberId=1001)이 조회되면 바로 요청을 보낼 수 있습니다.

## 요청과 응답

IntelliJ에서 [commerce.http](commerce.http)를 열고 각 요청 옆 실행 버튼을 누르거나 아래 명령을 사용합니다. `requestedAt`은 주문 시각과 구분되는 **상담 요청 시각**입니다. 예제는 샘플 정책 유효기간에 맞춰 한국 시간 2026년 12월 18일 14시를 사용합니다.

| 메서드와 경로 | 기본 주문 | 주요 결과 |
| --- | --- | --- |
| `GET /test/orders/{orderNo}` | A123 | 주문 상세, 상품 행 번호, 판매자, 배송 및 회수 정보 |
| `POST /test/orders/{orderNo}/exchange` | A123 / B204 | `ELIGIBLE` 재고 5개 / `BRAND_EXCEPTION` 재고 2개 |
| `POST /test/orders/{orderNo}/return` | C305 | `GIFT_RETURN`, 잔액 250,000원, 사은품 회수 필요 |
| `POST /test/orders/{orderNo}/pickup` | D406 | `SPLIT_PICKUP`, 포장 그룹 `[[1,2],[3]]` |
| `POST /test/orders/{orderNo}/defect` | E507 | `EVIDENCE_REQUIRED`, 부족한 증빙 4개 |

```sh
base='http://127.0.0.1:8080/test/orders'
at='2026-12-18T05:00:00Z'

curl -sS "$base/A123?memberId=1001"

curl -sS "$base/A123/exchange?memberId=1001&requestedAt=$at" \
  -H 'Content-Type: application/json' \
  -d '{"item":{"lineNo":1,"quantity":1,"worn":false,"tagAttached":true},"sizeCode":"L"}'

curl -sS "$base/B204/exchange?memberId=1002&requestedAt=$at" \
  -H 'Content-Type: application/json' \
  -d '{"item":{"lineNo":1,"quantity":1,"worn":false,"tagAttached":true},"sizeCode":"L"}'

curl -sS "$base/C305/return?memberId=1003&requestedAt=$at" \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"lineNo":2,"quantity":1,"worn":false,"tagAttached":true}],"giftLost":false}'

curl -sS "$base/D406/pickup?memberId=1004&requestedAt=$at" \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"lineNo":1,"quantity":1,"worn":false,"tagAttached":true},{"lineNo":2,"quantity":1,"worn":false,"tagAttached":true},{"lineNo":3,"quantity":1,"worn":false,"tagAttached":true}]}'

curl -sS "$base/E507/defect?memberId=1005&requestedAt=$at" \
  -H 'Content-Type: application/json' \
  -d '{"lineNo":1,"symptoms":["ZIPPER","SEAM"],"evidence":[]}'
```

- `lineNo`는 주문 내 상품 행 번호입니다. `quantity`는 요청 수량, `worn`은 착용 여부, `tagAttached`는 택 부착 여부입니다. 확인하지 못한 값은 생략하거나 `null`로 보냅니다.
- 교환 시 `sizeCode`로 목표 사이즈를 지정합니다. `colorCode`를 생략하면 기존 색상을 유지합니다. 반품 시 `giftLost`는 사은품 분실 신고 여부이며 기본값은 `false`입니다.
- 불량 증상은 `ZIPPER`, `SEAM`, `SHRINKAGE`, `DYE_TRANSFER`에서 선택합니다. [증빙 코드](../src/main/kotlin/ai/jhm/commerceagentserver/decision/Decision.kt)를 `evidence`에 보내면 제출한 항목은 `missingEvidence`에서 제외됩니다.
- 판단 응답의 `decision`은 `AVAILABLE`, `UNAVAILABLE`, `NEED_MORE_INFO`, `REVIEW_REQUIRED` 중 하나입니다. `reasonCode`와 `sources`에서 사유와 근거 조항을 확인합니다. `null`은 미확인 또는 해당 없음입니다.
- 회원 ID가 주문과 일치하지 않거나 주문이 없으면 상세 조회는 404, 판단 요청은 200과 `REVIEW_REQUIRED / ORDER_UNKNOWN`을 반환합니다. 필수 쿼리 누락, 음수 수량, 잘못된 증상 코드는 400입니다.
- A123의 요청 시각을 `2026-12-18T15:00:00Z`로 바꾸면 한국 시간 19일 자정이므로 `PERIOD_EXPIRED`가 됩니다. 원래 시각에서 `tagAttached`만 생략하면 `TAG_REQUIRED`가 됩니다.

## 자동 검증

샘플 DB가 준비되어 있으면 별도로 서버를 시작하지 않아도 [HTTP 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/controller/SampleOrderHttpTest.kt)가 임의의 로컬 포트에서 실행됩니다.

```sh
RUN_SAMPLE_QUERY_TEST=true ./gradlew test --rerun --tests '*SampleOrderHttpTest'
```

## 정책 검색 테스트

[Phase 4 로컬 서버](GETTING_STARTED.md#phase-4-정책-검색)를 실행합니다. `local` 프로필에서만 검색 API가 열리며 `test` 프로필로 실행하는 H2 서버에서는 사용할 수 없습니다. 아래 예시는 `mock` 기준입니다. `local,openai`로 실행하면 색인과 검색에서 유료 호출이 발생할 수 있습니다.

```sh
base=http://127.0.0.1:8080/test/policies
curl -sS -X POST "$base/index"
curl -sS "$base/search" --json '{"question":"최초 1회 허용","asOf":"2026-12-18","brand":"GOLF_A","campaign":"WINTER26","documentId":"EX-003","topK":1}'
```

첫 요청은 모델명과 추가·재사용·제거한 벡터 수를 반환합니다. 두 번째 요청은 `chunk.chunkId=EX-003-1`인 조항을 반환합니다. `brand`만 `GOLF_B`로 바꾸면 이 문서의 적용 대상에서 벗어나므로 HTTP 200과 `[]`가 반환됩니다.

| 검색 필드 | 처리 기준 |
| --- | --- |
| `question` | 필수, 2~500자이며 글자나 숫자를 하나 이상 포함 |
| `asOf` | 필수, `YYYY-MM-DD` 형식. 적용 시작일과 종료일 포함 |
| `brand`, `campaign` | 각각 생략하면 해당 조건은 공통 조항만 허용. 값을 지정하면 공통 조항과 지정한 코드의 조항을 함께 허용 |
| `documentId` | 선택. 지정한 문서에서만 검색 |
| `topK` | 기본 3, 허용 범위 1~10 |

### 검색 결과 확인

아래 네 질문은 `asOf=2026-12-18`, `campaign=CAP30`, `topK=3`으로 실행하고 `documentId`와 `brand`는 생략합니다. [통합 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/policy/search/PolicySearchTest.kt)와 같은 조건입니다.

| 질문 | 상위 3건에 포함될 조항 |
| --- | --- |
| 사이즈 교환 재고 부족 | `EX-001-3` 수량과 가용 재고 |
| 부분 반품 후 남은 금액이 얼마면 볼캡을 회수하나요? | `PR-001-2` 회수 기준 |
| 판매자가 다르면 합포장 가능한가요? | `LG-002-1` 판매자 분리 |
| 지퍼가 저절로 내려가요 | `QA-001-1` 부자재 |

`score`와 함께 `chunk.content`, `chunk.metadata.source`, `chunk.metadata.page`를 대조합니다. 적용 가능한 후보가 있어도 해당 모델로 색인되지 않았거나 본문이 바뀌었다면 결과에서 누락될 수 있습니다.

```sh
# 과거 상담 사례와 기간이 지난 정책은 각각 빈 배열을 반환합니다.
curl -sS "$base/search" --json '{"question":"매장 재고","asOf":"2026-12-18","documentId":"CS-001"}'
curl -sS "$base/search" --json '{"question":"최초 1회 허용","asOf":"2027-01-01","brand":"GOLF_A","campaign":"WINTER26","documentId":"EX-003"}'

# 허용 범위를 초과한 topK는 HTTP 400을 반환합니다.
curl -i "$base/search" --json '{"question":"교환","asOf":"2026-12-18","topK":11}'
```
