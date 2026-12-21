# 데이터베이스 설계

[프로젝트 소개](../README.md) · [PostgreSQL 실행과 Flyway 확인](GETTING_STARTED.md#postgresql로-서버-실행)

## 업무 테이블 연관관계

[V1 스키마](../src/main/resources/db/migration/V1__init_schema.sql)의 업무 테이블 14개에는 기본 키(PK) 14개, 외래 키(FK) 19개, 고유 제약조건(UK) 17개가 있습니다. 아래 그림에는 키를 구성하는 컬럼만 표시했습니다.

[![상품·주문·재고·클레임·행사·정책의 기본 키와 외래 키, 고유 키 관계도](database/commerce-erd.svg)](database/commerce-erd.svg)

화살표는 부모 테이블에서 자식 테이블의 FK로 향합니다. 부모 한 건에는 자식이 0건 이상 연결됩니다. 자식 입장에서 실선은 부모가 한 건 필요하고, 점선은 참조를 비워둘 수 있습니다. 각 UK 행은 하나의 고유 제약조건입니다. 예를 들어 같은 옵션을 여러 창고에 보관할 수 있지만 같은 창고에 같은 옵션의 재고 행을 두 번 등록할 수 없습니다.

## 복합 고유 키 9개와 중복 방지 기준

| 테이블 | UNIQUE 컬럼 조합 | 용도 |
| --- | --- | --- |
| `product_option` | `product_id, color_code, size_code` | 상품별 색상·사이즈 조합 중복 방지 |
| `order_item` | `order_id, line_no` | 주문 내 상품 행 번호 중복 방지 |
| `order_item` | `order_id, id` | 클레임 대상 상품이 원주문에 속하는지 검증 |
| `inventory` | `product_option_id, warehouse_id` | 옵션·창고별 재고 행 중복 방지 |
| `claim` | `order_id, id` | 클레임이 원주문에 속하는지 검증 |
| `claim_item` | `claim_id, order_item_id` | 같은 클레임에서 동일 주문 상품 중복 방지 |
| `order_item_promotion` | `order_item_id, promotion_id` | 동일 상품 행에 같은 행사 중복 적용 방지 |
| `order_gift` | `order_id, promotion_id, gift_option_id` | 같은 주문·행사에서 동일 사은품 옵션 중복 등록 방지 |
| `policy_rule` | `policy_id, version, chunk_id, rule_code` | 같은 문서 버전과 조항에서 기준 코드 중복 방지 |

## 클레임과 주문 상품의 연결

| `claim_item` 복합 FK | 참조하는 부모 테이블의 복합 UK |
| --- | --- |
| `(order_id, claim_id)` | `claim(order_id, id)` |
| `(order_id, order_item_id)` | `order_item(order_id, id)` |

- `claim_item`의 두 복합 외래 키는 `order_id`를 공유합니다. 다른 주문의 상품을 클레임에 넣으면 DB가 거부합니다.
- `order_item`은 주문 당시 브랜드와 판매자를 별도로 참조합니다. 반품 창고와 교환 옵션은 확정 전까지 비워둘 수 있습니다.
- `orders.member_id`는 외부 회원 시스템의 ID입니다. `policy_rule`은 문서 ID, 버전, 조항 ID로 PDF 청크와 연결합니다. 두 참조 모두 이 DB에 외래 키가 없습니다.

## JPA 연관관계

[도메인 엔티티](../src/main/kotlin/ai/jhm/commerceagentserver/domain)는 공통 `IdentityEntity`에서 자동 증가 PK를 상속합니다. 자식에서 부모를 단방향 `@ManyToOne(fetch = LAZY)`로 참조합니다. 부모를 먼저 저장하고, 컬렉션이나 연쇄 삭제는 사용하지 않습니다.

[ClaimItem](../src/main/kotlin/ai/jhm/commerceagentserver/domain/claim/ClaimItem.kt)은 `claim_id`와 `order_item_id`로 각각의 부모를 조회합니다. 저장 직전에 두 부모의 주문 ID가 일치하는지 확인하고 공통 `order_id`를 한 번 기록합니다. PostgreSQL에서는 앞서 설명한 두 복합 FK가 직접 SQL로 저장하는 경우에도 같은 조건을 보장합니다.

[연관관계 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/domain/EntityMappingTest.kt)는 교환 상품과 재고, 다른 주문의 상품 연결 거부, 행사와 사은품 조회를 검증합니다. 기본 테스트는 H2에서 Hibernate가 생성한 테이블을 사용합니다. 실제 복합 FK는 PostgreSQL의 V1에서 정의합니다.

## 컬럼 설명 확인

IntelliJ의 Database 창에서 `public`을 새로고침하고 테이블의 Columns에서 설명을 확인합니다. 터미널에서는 아래 명령으로 클레임 상품의 컬럼 설명과 외래 키를 확인할 수 있습니다.

```sh
docker exec commerce-agent-postgres psql -U commerce -d commerce_agent -c '\d+ public.claim_item'
```

## 상담 데이터 조회

각 엔티티와 같은 패키지에 Spring Data JPA Repository를 둡니다. 주문 조회 시 `findByOrderNoAndMemberId`로 주문번호와 회원 ID를 함께 확인합니다. 후속 조회는 이렇게 확인된 주문의 내부 ID를 사용합니다. Repository 자체는 운영자의 접근 권한을 검사하지 않습니다.

| 조회 대상 | 조회 기준 | 결과를 해석할 때 주의할 점 |
| --- | --- | --- |
| 주문 상품 | 주문 ID, 행 번호 오름차순 | 주문 당시 브랜드·판매자와 반품 창고를 조회합니다. 창고가 미정인 상품도 포함합니다. |
| 교환 옵션과 재고 | 상품 ID·색상·사이즈로 옵션 식별 후 옵션 ID 목록으로 재고 조회 | 창고별 보유량과 예약량을 반환합니다. 재고 행이 없는 경우와 전량 예약된 경우를 구분합니다. |
| 클레임 | 주문 ID로 클레임과 대상 상품 이력 조회 | 취소·교환·반품과 처리 상태를 함께 반환합니다. 이력 건수를 교환 완료 횟수로 간주하지 않습니다. |
| 행사와 사은품 | 주문 ID로 상품별 적용 행사와 사은품 이력 조회 | 이미 회수한 사은품도 반환하므로 회수 시각을 확인합니다. |
| 정책 수치 | 문서 ID·버전·기준일 | 적용 시작일과 종료일을 모두 포함합니다. 기준일과 문서 버전은 호출자가 결정합니다. |

목록 조회에 필요한 연관 데이터는 `@EntityGraph`로 함께 읽습니다. [Repository 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/domain/CommerceRepositoryTest.kt)는 영속성 컨텍스트를 비운 뒤 주문 상품, 재고, 클레임 상품, 행사 적용 내역, 사은품 조회가 각각 SQL 한 번으로 끝나는지 확인합니다.

## 조회 서비스와 반환값

[조회 서비스](../src/main/kotlin/ai/jhm/commerceagentserver/query)는 읽기 전용 트랜잭션에서 연관 데이터를 [DTO](../src/main/kotlin/ai/jhm/commerceagentserver/query/dto)로 변환합니다. DB 조회 오류는 호출자에게 전달합니다. 주문 조회에 쓰는 회원 ID는 호출자가 확인된 사용자 정보에서 가져와야 합니다.

| 서비스 | 메서드 | 반환 기준 |
| --- | --- | --- |
| OrderQueryService | `findOrder` | 주문 당시 판매자·브랜드와 배송·회수 정보를 상품 행 번호순으로 제공합니다. |
| ProductQueryService | `findProduct`, `findOption`, `findSizeOption` | 원본 SKU와 같은 상품·색상에서 요청한 사이즈를 찾습니다. |
| InventoryQueryService | `findBySku`, `findBySkus` | 창고별 보유량에서 예약량을 뺀 뒤 전체 가용 수량을 합산합니다. |
| ClaimQueryService | `findHistory` | 클레임별로 대상 상품 행과 교환 SKU를 묶습니다. |
| PromotionQueryService | `findByOrder` | 행별 행사와 주문별 사은품 지급·회수 이력을 제공합니다. |
| PolicyRuleQueryService | `findEffectiveRules` | 지정한 정책 ID와 버전에서 기준일에 유효한 수치 규칙을 반환합니다. |

- 주문번호와 회원 ID가 일치하지 않으면 주문·클레임·행사 조회가 모두 `null`을 반환합니다. 유효한 주문에 이력이 없으면 해당 목록이 비어 있습니다.
- 등록되지 않은 SKU는 단건 조회에서 `null`, 일괄 조회에서 키 누락으로 표시합니다. 등록된 옵션에 재고 행이 없으면 `availableQuantity`는 `null`입니다. 재고가 전량 예약된 경우에는 `0`입니다.
- 정책의 기준일 선택, 반품 가능 금액이나 교환 가능 여부 판정은 조회 서비스에서 수행하지 않습니다.

## 정책 벡터 테이블

[Flyway V2](../src/main/resources/db/migration/V2__policy_vector.sql)가 생성하는 `policy_vector`는 V1 업무 ERD와 별개입니다. Spring AI `PgVectorStore`가 벡터 저장·삭제·검색을 담당합니다. 소규모 정책집을 대상으로 근사 검색 인덱스 없이 코사인 거리를 계산합니다.

| 컬럼 | 타입 | 저장하는 값 |
| --- | --- | --- |
| `id` | UUID, PK | 모델과 조항 내용으로 결정되는 벡터 ID |
| `content` | TEXT | 문서 제목, 조항 제목, 본문 |
| `metadata` | JSONB | 모델명 `model`, 변경 감지 해시 `fingerprint`, 버전이 포함된 조항 키 `key` |
| `embedding` | vector(1536) | 검색용 임베딩 |

[색인](GETTING_STARTED.md#phase-4-정책-검색) 후 모델별 저장 건수와 차원을 확인합니다. 기본 문서로 `mock-v1`만 색인했다면 21건, 1,536차원입니다. 다른 모델의 행은 별도로 유지됩니다.

```sql
SELECT metadata->>'model' AS model, vector_dims(embedding) AS dimensions, count(*) AS chunks
FROM policy_vector
GROUP BY 1, 2
ORDER BY 1;
```

## 상담 세션과 메시지

[Flyway V3](../src/main/resources/db/migration/V3__agent_conversation.sql)는 세션 한 개와 메시지 여러 개를 연결합니다. [ConversationStore](../src/main/kotlin/ai/jhm/commerceagentserver/agent/Conversation.kt)는 메시지를 다시 파싱하지 않고 저장한 업무 상태로 다음 턴을 시작합니다.

| 테이블 | 역할 |
| --- | --- |
| `agent_session` | UUID와 회원 ID로 소유자 확인. `context` JSONB에 업무, 주문, 상품, 수량, 추가 질문 코드 등 저장. `version`으로 충돌 감지. 실제 서버 시각으로 만료 계산 |
| `agent_message` | `session_id` FK와 메시지 순서용 ID. [마스킹](AGENT.md#회원-확인과-개인정보-마스킹)한 사용자 입력, 도구명과 사유 코드, 마스킹한 안내 문안을 각각 `USER`, `TOOL`, `ASSISTANT`로 기록 |

모델 응답을 기다리는 동안에는 세션 저장 트랜잭션을 열지 않습니다. 응답이 준비되면 이전 버전을 다시 확인하고 상태와 메시지를 함께 저장합니다. 중간에 다른 요청이 반영되면 HTTP 409를 반환합니다. 세션 행을 삭제하면 연관 메시지도 삭제되며, 만료만으로 자동 삭제되지는 않습니다.

## 상담 사용량

[Flyway V4](../src/main/resources/db/migration/V4__agent_turn_usage.sql)의 `agent_turn_usage`는 세션 검증을 통과한 상담 요청마다 한 행을 기록합니다. 첫 요청이 실패해 세션이 생성되지 않은 경우도 포함하도록 세션 외래 키를 생략했습니다. 사용자 문장과 회원 번호는 이 테이블에 저장하지 않습니다.

- `DIRECT`는 Kotlin이 업무를 선택한 경우입니다. 정책 검색이면 임베딩 호출이 발생할 수 있습니다. `MODEL`은 채팅 모델로 업무를 선택하는 경로입니다.
- 호출 수는 동기식 Spring AI 모델 호출 시도 기준입니다. 별도 색인 및 테스트 검색, 공급자 내부 재시도는 제외합니다. `mock`도 호출 횟수를 기록하며 토큰은 0입니다. 사용량을 확인하지 못한 호출은 해당 토큰을 NULL로 표시합니다. 캐시 입력은 입력 토큰에 포함됩니다.
- 처리 시간은 업무 선택 경로가 정해진 후부터 응답 저장 또는 실패까지입니다. 사용량 저장 실패 시 경고를 남기고 상담 결과를 유지하므로 과금 명세와 차이가 날 수 있습니다.

아래 쿼리는 최근 상담별 호출 횟수와 토큰, 턴 처리 시간의 95백분위수를 보여 줍니다. 누락된 토큰이 있으면 해당 합계도 NULL로 남깁니다.

```sql
SELECT session_id, mode, count(*) AS turns,
       count(*) FILTER (WHERE NOT successful) AS failures,
       sum(chat_calls) AS chat_calls, sum(embedding_calls) AS embedding_calls,
       CASE WHEN count(input_tokens) = count(*) THEN sum(input_tokens) END AS input_tokens,
       CASE WHEN count(cached_tokens) = count(*) THEN sum(cached_tokens) END AS cached_tokens,
       CASE WHEN count(output_tokens) = count(*) THEN sum(output_tokens) END AS output_tokens,
       CASE WHEN count(embedding_tokens) = count(*) THEN sum(embedding_tokens) END AS embedding_tokens,
       percentile_cont(0.95) WITHIN GROUP (ORDER BY duration_ms) AS p95_ms
FROM agent_turn_usage
GROUP BY session_id, mode
ORDER BY max(created_at) DESC
LIMIT 20;
```
