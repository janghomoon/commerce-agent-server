# 주문과 상담 판단 테스트 API

[프로젝트 소개](../README.md) · [실행 환경](GETTING_STARTED.md) · [IntelliJ 요청 모음](commerce.http) · [판정 기준](ARCHITECTURE.md#상담-판단)

이 API는 `local`과 `test` 프로필에서만 제공됩니다. 주문을 조회하고 요청 조건을 평가합니다. 실제 교환·반품 접수, 재고 예약, 사은품 회수 및 환불은 수행하지 않습니다. `memberId`는 테스트용 입력입니다. 인증 수단으로 사용할 수 없으므로 외부에 공개하지 마세요.

## 실행

처음이라면 [Phase 3 로컬 실습](GETTING_STARTED.md#phase-3-로컬-실습)에서 PostgreSQL, V1 스키마, 샘플 주문을 준비합니다. 18086에서 서버가 이미 실행 중이고 [A123 주문](http://127.0.0.1:18086/test/orders/A123?memberId=1001)이 조회되면 바로 요청을 보낼 수 있습니다. 기본 포트 8080에서 같은 데이터를 사용하는 경우 예제의 포트만 변경하세요.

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
base='http://127.0.0.1:18086/test/orders'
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
