# Commerce Agent Server

교환·반품 문의에 주문 정보와 정책을 대조해 **접수 가능 여부와 근거**를 안내하는 Kotlin·Spring Boot 서버입니다. 사이즈 교환, 사은품 회수, 합포장, 불량 검수에 필요한 증빙을 상담할 수 있습니다.

> 바지만 반품하면 사은품으로 받은 모자도 보내야 하나요?

[샘플 주문 C305](docs/scenarios/SC-03.md)에서는 35만 원 중 바지 10만 원을 반품하면 행사 대상 금액이 25만 원으로 줄어듭니다. [사은품 지급 기준](docs/policies/PR-001.pdf)인 30만 원에 미달하므로 볼캡도 함께 반품해야 합니다.

**로컬 실습용입니다.** 로그인 대신 서버가 지정한 실습 회원으로 상담합니다. [개인정보 마스킹](docs/AGENT.md#회원-확인과-개인정보-마스킹)은 일부 형식만 인식하므로 가상 데이터만 입력하세요. 실제 접수, 환불, 재고 예약은 수행하지 않습니다.

```mermaid
flowchart TD
    PDF["정책 PDF"] --> P["PDFBox 조항 추출"]
    P --> C["로컬 정책 캐시 · Caffeine"]
    P --> R["Redis 저장 · 변경 알림 (선택)"]
    R --> C2["구독 서버 캐시 동기화"]
    C -->|변경 조항 색인| V[("pgvector")]
    A["상담 요청"] --> B{"업무 선택"}
    B -->|정형 입력| T["업무 처리"]
    B -->|자유로운 표현| M["Spring AI ChatClient"] -->|도구 호출| T
    T --> D["Kotlin 주문 판정"]
    DB[("주문 · 재고 · 행사")] --> D
    C --> D
    T --> S["정책 검색"]
    V --> S
    C --> S
    D --> O["근거를 포함한 안내 또는 추가 질문"]
    S --> O
```

## 로컬 실행

JDK 21과 Docker가 필요합니다. 처음에는 저장소 루트에서 `cp -n .env.example .env`를 실행하고 `.env`에 `POSTGRES_PASSWORD`를 설정하세요. 아래 설정은 Redis와 OpenAI 키 없이 실행됩니다.

```sh
docker compose up -d --wait
./gradlew bootRun --args='--spring.profiles.active=local --server.address=127.0.0.1 --server.port=8080 --policy.redis.enabled=false --agent.fixed-at=2026-12-18T05:00:00Z'
```

`agent.fixed-at`은 샘플 상담 시각을 한국 시간 2026년 12월 18일 14시로 고정합니다. 생략하면 실제 시각에 따라 접수 기한이 지나 `PERIOD_EXPIRED`가 반환될 수 있습니다.

### 정책 검색 실습

샘플 주문 없이 실행할 수 있습니다. 서버가 시작되면 다른 터미널에서 정책을 색인하고 사은품 회수 기준을 검색합니다.

```sh
base=http://127.0.0.1:8080/test/policies
curl -sS -X POST "$base/index"
curl -sS "$base/search" --json '{
  "question":"부분 반품 후 남은 금액이 얼마면 볼캡을 회수하나요?",
  "campaign":"CAP30","asOf":"2026-12-18","topK":3
}'
```

빈 DB에서는 처음에 21개 조항을 색인합니다. 검색 결과 상위 3건에서 사은품 회수 조항 `PR-001-2`를 확인하세요.

### 대화형 상담 실습

주문 상담에는 Git에서 제외한 `local/sample-data.sql`이 필요합니다. [샘플 주문 적재](docs/GETTING_STARTED.md#처음-실행하는-경우) 후 기본 실습 회원 1001의 A123 주문으로 요청합니다. 교환 판정은 정책 색인 없이도 동작합니다.

```sh
curl -sS http://127.0.0.1:8080/api/v1/agent/chat \
  --json '{"message":"A123 L로 교환 1개 미착용 택 부착"}'
```

예상 결과는 `decision=AVAILABLE`, `reasonCode=ELIGIBLE`, `result.availableStock=5`입니다. [여러 번에 나눠 답할 때](docs/AGENT.md#한-번에-하나씩-답하기)는 첫 응답의 `sessionId`를 유지하고 `quickReplies`에서 선택한 문구나 직접 입력한 답을 `message`로 보냅니다.

## AI 호출과 업무 판정

- **주문 판정**은 Kotlin 서비스가 주문·재고와 정책을 확인해 처리합니다. 정해진 요청과 추가 질문에 맞는 단답은 채팅 모델을 거치지 않습니다.
- **자유로운 질문**은 직접 처리 규칙에 맞지 않을 때 Spring AI ChatClient가 호출할 업무 도구를 선택합니다.
- **정책 검색**은 질문을 임베딩해 pgvector에서 관련 조항을 찾습니다. 채팅 모델을 사용하지 않아도 임베딩 호출이 발생할 수 있습니다.

기본 설정은 채팅과 임베딩 모두 모의 모델을 사용합니다. [OpenAI 임베딩](docs/GETTING_STARTED.md#openai-임베딩-선택)과 [채팅 모델](docs/AGENT.md#검증-범위와-제한)을 활성화하면 비용이 발생할 수 있습니다. [세션별 집계 SQL](docs/DATABASE.md#상담-사용량)로 호출 횟수, 토큰, 처리 시간과 실패 건수를 확인할 수 있습니다.

[호출 제한](docs/AGENT.md#호출-제한과-타임아웃)은 서버 한 대에서 회원별 채팅 요청을 최근 60초간 30건까지 허용합니다. 외부 모델의 기본 제한 시간은 호출당 20초입니다.

## 실제 모델 평가

[평가 결과와 문항별 기록](docs/EVALUATION.md)에서 최초 상담 30건 중 19건이 기대 결과와 일치했습니다. 오답 11건은 모두 단순 주문 조회를 잘못 선택한 경우였습니다. 도구 선택 지침을 수정한 뒤 새로운 질문 9건이 모두 통과했습니다. 기존 30건은 수정 후 재평가하지 않았습니다.

정책 검색 10건의 평균 Recall@3은 1.000이었고, 정답이 첫 번째에 나온 질문은 8건이었습니다.

최초 30건 중 9건은 채팅 모델을 호출하지 않았습니다. [처리 시간과 비용 분석](docs/EVALUATION.md#응답-시간과-요청당-비용)에서 직접 처리와 모델 경유 요청의 평균·P95, 토큰 사용량과 추정 비용을 확인할 수 있습니다.

## 테스트와 상세 문서

[상담 API 8개 항목 확인](docs/AGENT.md#상담-api-8개-항목-확인)에서 모의 서버로 주문 접근 권한, 마스킹, 대화 상태, 모델 호출과 요청 제한을 검증할 수 있습니다.

기본 테스트와 코드 스타일 검사는 JDK 21만으로 실행할 수 있습니다.

```sh
./gradlew test ktlintCheck
```

- [로컬 환경과 통합 테스트](docs/GETTING_STARTED.md) · [상담 API](docs/AGENT.md) · [주문·정책 테스트 API](docs/API.md) · [IntelliJ 요청 모음](docs/commerce.http)
- [정책 캐시와 검색 구조](docs/ARCHITECTURE.md) · [DB와 ERD](docs/DATABASE.md) · [상담 시나리오](docs/README.md) · [정책집 PDF](docs/commerce-policy-guide.pdf)
