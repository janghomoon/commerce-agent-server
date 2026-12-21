# 주문·정책 테스트 API

[서버 실행](GETTING_STARTED.md) · [상담 API](AGENT.md) · [IntelliJ 요청 모음](commerce.http)

`/test`는 로컬 검증용입니다. 요청자가 `memberId`를 지정할 수 있으므로 외부에 공개하지 마세요.

## 요청과 응답

[샘플 주문](GETTING_STARTED.md#샘플-주문)을 적재한 뒤 아래 예시를 실행하세요. 전체 요청 본문은 [commerce.http](commerce.http)에 있습니다.

| 메서드와 경로 | 기본 주문 | 주요 결과 |
| --- | --- | --- |
| `GET /test/orders/{orderNo}` | A123 | 주문 상세, 상품 행 번호, 판매자, 배송 및 회수 정보 |
| `POST /test/orders/{orderNo}/exchange` | A123 / B204 | `ELIGIBLE` 재고 5개 / `BRAND_EXCEPTION` 재고 2개 |
| `POST /test/orders/{orderNo}/return` | C305 | `GIFT_RETURN`, 잔액 250,000원, 사은품 회수 필요 |
| `POST /test/orders/{orderNo}/pickup` | D406 | `SPLIT_PICKUP`, 포장 그룹 `[[1,2],[3]]` |
| `POST /test/orders/{orderNo}/defect` | E507 | `EVIDENCE_REQUIRED`, 부족한 증빙 4개 |

```sh
base=http://127.0.0.1:8080/test/orders
at=2026-12-18T05:00:00Z
curl -sS "$base/A123?memberId=1001"
curl -sS "$base/C305/return?memberId=1003&requestedAt=$at" \
  --json '{"items":[{"lineNo":2,"quantity":1,"worn":false,"tagAttached":true}],"giftLost":false}'
```

- `lineNo`는 주문 내 상품 행 번호입니다. `quantity`는 요청 수량, `worn`은 착용 여부, `tagAttached`는 택 부착 여부입니다. 확인하지 못한 값은 생략하거나 `null`로 보냅니다.
- 교환 시 `sizeCode`로 목표 사이즈를 지정합니다. `colorCode`를 생략하면 기존 색상을 유지합니다. 반품 시 `giftLost`는 사은품 분실 신고 여부이며 기본값은 `false`입니다.
- 불량 증상은 `ZIPPER`, `SEAM`, `SHRINKAGE`, `DYE_TRANSFER`에서 선택합니다. [증빙 코드](../src/main/kotlin/ai/jhm/commerceagentserver/decision/Decision.kt)를 `evidence`에 보내면 제출한 항목은 `missingEvidence`에서 제외됩니다.
- 판단 응답의 `decision`은 `AVAILABLE`, `UNAVAILABLE`, `NEED_MORE_INFO`, `REVIEW_REQUIRED` 중 하나입니다. `reasonCode`와 `sources`에서 사유와 근거 조항을 확인합니다. `null`은 미확인 또는 해당 없음입니다.
- 회원 ID가 주문과 일치하지 않거나 주문이 없으면 상세 조회는 404, 판단 요청은 200과 `REVIEW_REQUIRED / ORDER_UNKNOWN`을 반환합니다. 필수 쿼리 누락, 음수 수량, 잘못된 증상 코드는 400입니다.
- A123의 요청 시각을 `2026-12-18T15:00:00Z`로 바꾸면 한국 시간 19일 자정이므로 `PERIOD_EXPIRED`가 됩니다. 원래 시각에서 `tagAttached`만 생략하면 `TAG_REQUIRED`가 됩니다.

## 정책 검색 테스트

샘플 주문 없이 `local` 프로필에서 실행합니다. [OpenAI 모드](GETTING_STARTED.md#openai-선택-설정)에서는 색인과 검색에 비용이 발생합니다.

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

최초 색인은 정책·매뉴얼 21건을 저장하고 과거 사례 2건을 제외합니다. PDF 변경 시 `POST /test/chunks/refresh` 후 다시 색인합니다. [검색 결과와 기대 조항](evaluation/retrieval.tsv)

## 공통 오류 응답

오류 응답은 `status`, `code`, `message`, `fields`를 포함합니다. 예를 들어 `topK=11`은 HTTP 400과 `fields=["topK"]`를 반환합니다.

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
