# Commerce Agent Server

커머스 운영팀이 교환·반품 문의를 검토할 때 **질문과 관련된 정책을 찾고, 주문 정보로 실제 적용 여부를 판정**하는 Kotlin·Spring Boot 서버입니다. 실습용 주문과 정책을 사용합니다.

> “바지만 반품하면 사은품으로 받은 모자도 보내야 하나요?”

[정책 검색](#정책-검색-실습)으로 사은품 회수 조항을 찾고, [주문 C305의 반품 판정](#부분-반품을-하면-사은품도-돌려줘야-할까요)으로 반품 후 잔액과 회수 여부를 확인할 수 있습니다. 이제 [대화형 상담 API](docs/AGENT.md)에서도 주문번호와 상품 상태를 여러 메시지로 받아 같은 판정 서비스를 호출합니다. 기본 모드는 외부 모델을 호출하지 않습니다.

[로컬 실행](docs/GETTING_STARTED.md) · [아키텍처](docs/ARCHITECTURE.md) · [DB와 ERD](docs/DATABASE.md) · [테스트 API](docs/API.md) · [IntelliJ 요청](docs/commerce.http) · [시나리오](docs/README.md) · [정책집 PDF](docs/commerce-policy-guide.pdf)

## 단계별 구현 범위

| 단계 | 구현한 기능 | 확인 방법 |
| --- | --- | --- |
| Phase 1 · 개발 환경과 시나리오 | JDK 21, Kotlin, Spring Boot, PostgreSQL 19와 pgvector, 기본 주문 5건의 상담 시나리오 | [환경 준비](docs/GETTING_STARTED.md#postgresql로-서버-실행) |
| Phase 2 · 정책 처리 | PDFBox로 PDF 10개에서 조항 23개 추출, 변경 파일 재파싱, Caffeine 조회와 Redis Pub/Sub 동기화 | [조항 조회](docs/GETTING_STARTED.md#브라우저에서-청크-조회) · [두 서버 동기화](docs/GETTING_STARTED.md#로컬에서-발행과-구독-확인하기) |
| Phase 3 · 주문 조회와 판정 | Flyway V1 업무 테이블 14개, JPA 조회, 교환·반품·합포장·불량 증빙 판정 | [기본 판정 테스트](docs/GETTING_STARTED.md#업무-판단-테스트) · [샘플 주문 실습](docs/GETTING_STARTED.md#phase-3-로컬-실습) |
| Phase 4 · 정책 검색 | Flyway V2 검색 테이블, Spring AI와 pgvector로 조항 21개 증분 색인 및 유사도 검색 | [검색 실습](#정책-검색-실습) · [필터 검증](docs/API.md#정책-검색-테스트) |
| Phase 5 · 대화형 상담 | Spring AI ChatClient와 업무 도구, Flyway V3 세션·메시지, [모델 호출 최소화](docs/AGENT.md#채팅-모델-호출-기준)와 추가 질문 | [채팅 실습](docs/AGENT.md) |
| Phase 6 · 사용량 측정 | Flyway V4로 상담별 채팅·임베딩 호출 횟수, 토큰, 처리 시간과 성공 여부 기록 | [세션별 집계 SQL](docs/DATABASE.md#상담-사용량) |

## 대화형 상담 실습

[로컬 실습](docs/AGENT.md#로컬-실습)에 따라 8080 포트에서 서버를 시작합니다. 기본 실습 회원 1001의 A123 주문을 사용합니다.

```sh
curl -sS http://127.0.0.1:8080/api/v1/agent/chat --json '{"message":"A123 주문을 L로 교환하고 싶어요. 미착용 1개 택 부착"}'
```

샘플 기준 시각에서는 `decision=AVAILABLE`, `reasonCode=ELIGIBLE`, `result.availableStock=5`입니다. 조건이 부족하면 같은 `sessionId`로 이어서 답합니다. [두 번에 나눠 요청하기](docs/AGENT.md#교환-상담-재현)에서 확인할 수 있습니다. 현재 인증 연동 전이므로 로컬 서버의 고정 실습 회원만 지원합니다.

## 정책 검색 실습

JDK 21과 Docker를 준비하고 저장소 루트에서 실행합니다. 이 예제는 로컬 PDF와 모의 임베딩을 사용합니다. 샘플 주문 SQL, Redis, OpenAI 키 없이 실행할 수 있습니다.

**1. DB와 서버 실행**

처음에는 `cp -n .env.example .env`를 실행하고 `.env`에 `POSTGRES_PASSWORD`를 설정합니다. 기존 DB는 최초 설정한 비밀번호를 사용합니다.

```sh
docker compose up -d --wait
./gradlew bootRun --args='--spring.profiles.active=local --server.address=127.0.0.1 --server.port=8080 --policy.redis.enabled=false'
```

**2. 다른 터미널에서 정책 색인**

```sh
base=http://127.0.0.1:8080/test/policies
curl -sS -X POST "$base/index"
```

빈 DB에서 처음 색인하면 아래 결과가 나옵니다. 과거 상담 사례 2건은 제외합니다.

```json
{"model":"mock-v1","indexed":21,"unchanged":0,"removed":0}
```

같은 요청을 다시 보내면 `indexed=0`, `unchanged=21`입니다. PDF를 수정했다면 `POST /test/chunks/refresh`로 캐시를 갱신한 뒤 색인을 다시 실행하세요. 캐시 갱신만으로는 새 벡터가 생성되지 않습니다.

**3. 사은품 회수 근거 검색**

```sh
curl -sS "$base/search" --json '{
  "question": "바지만 돌려보내면 모자도 같이 보내야 해요?",
  "asOf": "2026-12-18",
  "campaign": "CAP30",
  "topK": 3
}'
```

결과 배열에서 `chunk.chunkId`가 `PR-001-2`인 항목을 찾습니다. `chunk.content`는 회수 기준, `chunk.metadata.source`와 `page`는 [PR-001.pdf](docs/policies/PR-001.pdf) 1쪽을 가리킵니다. `score`는 질문과 조항 사이의 코사인 유사도입니다. 반품 승인 확률을 뜻하지 않습니다.

`CAP30`은 샘플 주문의 행사 코드입니다. 현재 테스트 API에서는 호출자가 적용일과 행사·브랜드를 지정합니다. 행사 코드를 생략하면 해당 행사 전용 조항은 제외됩니다. 채팅의 주문별 정책 검색은 서버가 주문 상품과 프로모션을 조회해 이 조건을 채웁니다.

## 현재 구현 범위

```mermaid
flowchart TD
    PDF["정책 PDF 10개"] --> P["PDFBox 파싱 · 조항 23개"]
    P --> C["서버별 정책 스냅샷 · Caffeine"]
    P --> R["Redis 저장과 변경 알림 · 선택"]
    R --> C
    C --> I["색인 요청 · 정책과 매뉴얼 21개 중 변경분 임베딩"]
    I --> V[("pgvector")]
    Q["자연어 질문과 적용 조건"] --> F["적용 조항 선별 · 질문 임베딩"]
    C --> F
    F --> V
    V --> H["유사도 순위와 조항 식별 정보"]
    H --> S["정책 원문 · 출처 · 점수"]
    C --> S
    CHAT["채팅 메시지 · 세션 ID"] --> AG["정형 요청 직접 처리 · 모호한 요청은 ChatClient로 도구 선택"]
    AG <--> MEM[("상담 세션 · 메시지")]
    AG --> Q
    AG --> A
    A["주문번호 · 상품 · 수량 · 상태"] --> D["Kotlin 업무 판단"]
    DB[("PostgreSQL 업무 테이블")] --> J["JPA 조회 서비스"]
    J --> D
    C --> D
    D --> O["판정 · 사유 · 근거 조항"]
```

### Redis와 Caffeine을 유지하는 이유

| 구성 요소 | 현재 역할 |
| --- | --- |
| Redis | 발행 서버가 파싱한 조항과 파일 해시를 공유하고 구독 서버에 변경을 알립니다. 단일 서버에서는 끌 수 있습니다. |
| 로컬 정책 스냅샷과 Caffeine | 조항 ID로 정책을 조회하고 주문 판정의 근거를 확인합니다. 벡터 검색도 같은 스냅샷에서 적용 대상을 고르고 원문과 출처를 가져옵니다. |
| PostgreSQL과 pgvector | 업무 테이블에 주문·재고·행사·수치 기준을 보관합니다. 별도 `policy_vector` 테이블에서 모델별 벡터를 검색합니다. |

[업무 판단](docs/ARCHITECTURE.md#상담-판단)은 필요한 조항과 주문 데이터를 직접 조회하므로 벡터 색인이나 모델 호출 없이 동작합니다. [정책 검색](docs/ARCHITECTURE.md#정책-벡터-검색)은 현재 메모리에서 적용 조건을 검사하므로 pgvector만으로 실행할 수 없습니다.

### API 오류와 업무 판정

[전역 예외 처리기](src/main/kotlin/ai/jhm/commerceagentserver/controller/GlobalExceptionHandler.kt)는 요청 검증 실패와 서버 오류를 [공통 JSON 형식](docs/API.md#공통-오류-응답)으로 반환합니다. 예를 들어 `topK=11`은 HTTP 400과 `fields=["topK"]`를 반환합니다. 재고 부족이나 추가 증빙 요청처럼 정상적으로 평가한 결과는 HTTP 200과 `decision`, `reasonCode`로 확인합니다.

### 검증 방법과 한계

```sh
# JDK 21만으로 기본 테스트와 코드 스타일 검사
./gradlew test ktlintCheck

# 로컬 PostgreSQL에 V2 적용 후 증분 색인, 적용 조건, 상위 3건 검증
RUN_POLICY_VECTOR_TEST=true ./gradlew test --rerun --tests '*PolicySearchTest'
```

- [기본 판정 테스트](docs/GETTING_STARTED.md#업무-판단-테스트)는 시나리오 30건과 추가 사례 5건을 검증합니다. 주문 HTTP 실습에는 Git에서 제외한 개인용 샘플 SQL이 필요합니다.
- [검색 테스트](src/test/kotlin/ai/jhm/commerceagentserver/policy/search/PolicySearchTest.kt)는 모의 모델로 질문 4건의 기대 조항이 각각 상위 3개에 드는지 확인합니다. 문자 두 개씩의 출현 빈도를 사용하므로 표현이 달라지면 관련 없는 조항도 반환할 수 있습니다.
- [OpenAI 모드](docs/GETTING_STARTED.md#openai-임베딩-선택)는 `local,openai` 프로필에서 `text-embedding-3-small`을 사용합니다. 모델별로 색인을 실행해야 하며 변경 조항과 검색 질문을 외부로 전송할 때 비용이 발생합니다. 실제 OpenAI 검색 품질은 아직 검증하지 않았습니다.
- 테스트 API는 로컬 실습용입니다. 실제 교환 접수, 재고 예약, 환불, 고객 발송은 수행하지 않습니다. 운영자 권한과 개인정보 보호, 운영 환경의 지연 시간과 실제 비용 평가는 Phase 6 후속 작업입니다.

## 부분 반품을 하면 사은품도 돌려줘야 할까요?

> 35만 원을 결제하고 볼캡을 받았어요. 10만 원짜리 바지만 반품하면 모자도 보내야 하나요?

**API에서 확인할 값** · [C305 반품 요청](docs/API.md#요청과-응답)을 실행하면 `decision=AVAILABLE`, `reasonCode=GIFT_RETURN`, `remainingAmount=250000`, `giftReturnRequired=true`가 반환됩니다. 반품할 수 있고 사은품은 돌려줘야 한다는 뜻입니다.

**고객 안내 예시** (수동 작성)

바지를 반품하시면 행사 대상 구매 금액이 25만 원으로 줄어듭니다. 사은품 지급 기준인 30만 원에 미달해 볼캡도 함께 보내 주세요.

운영자는 [주문 C305](docs/scenarios/SC-03.md)에서 상품별 할인 후 결제액과 볼캡 지급·회수 이력을 확인합니다. [행사 정책 PR-001-2](docs/policies/PR-001.pdf)에서는 남은 금액이 **30만 원 미만**일 때만 회수하도록 정했습니다. 따라서 299,999원이면 회수하고, 정확히 300,000원이면 고객이 보유합니다. 지급 이력을 조회하지 못하면 회수를 확정하지 않습니다.

## 시나리오별 정책 검토

모든 주문과 정책은 실습용 가상 자료입니다. 시나리오에서 예상 판정을 확인하고 오른쪽 PDF에서 근거 조항을 대조할 수 있습니다.

| 시나리오 | 검토할 질문 | 관련 문서 PDF |
|---|---|---|
| [일반 교환](docs/scenarios/SC-01.md) | 재고 0개와 조회 오류를 구분하는가? | [일반 교환](docs/policies/EX-001.pdf) |
| [시즌오프 교환](docs/scenarios/SC-02.md) | 행사 제한을 풀어도 최초 1회와 재고 조건을 확인하는가? | [행사 제한](docs/policies/EX-002.pdf) · [브랜드 예외](docs/policies/EX-003.pdf) |
| [사은품 부분 반품](docs/scenarios/SC-03.md) | 할인 후 금액으로 계산하고 이미 회수한 사은품을 제외하는가? | [부분 반품](docs/policies/RT-001.pdf) · [사은품](docs/policies/PR-001.pdf) |
| [혼합 반품](docs/scenarios/SC-04.md) | 회수지가 같아도 판매자가 다르면 포장을 분리하는가? | [자사](docs/policies/LG-001.pdf) · [입점](docs/policies/LG-002.pdf) |
| [불량 의심 문의](docs/scenarios/SC-05.md) | 필요한 증빙만 요청하고 검수 전 환불 확답을 피하는가? | [지퍼·봉제](docs/policies/QA-001.pdf) · [변형·이염](docs/policies/QA-002.pdf) |

[과거 상담 사례 PDF](docs/policies/CS-001.pdf)는 참고용입니다. 과거에 개별 승인된 예외를 현재 주문의 판단 근거로 사용하지 않습니다.
