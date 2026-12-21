# Commerce Agent Server

교환·반품 문의에 주문, 재고, 정책을 대조해 **처리 가능 여부와 근거**를 안내하는 Kotlin·Spring Boot 상담 API입니다. 실제 접수, 환불, 재고 예약은 실행하지 않습니다.

> 바지만 반품하면 사은품으로 받은 모자도 보내야 하나요?

[주문 C305](docs/scenarios/SC-03.md)는 바지 반품 후 결제액이 35만 원에서 25만 원으로 줄어듭니다. [사은품 지급 기준](docs/policies/PR-001.pdf)인 30만 원에 미달해 모자도 함께 반품해야 합니다.

## 동작 방식

명확한 요청은 서버가 직접 처리합니다. 그 외에는 Spring AI가 업무 도구를 선택하고, Kotlin 서비스가 주문 소유권과 적용 조건을 확인해 판정합니다.

```mermaid
flowchart TD
    PDF["정책 PDF"] -->|PDFBox| C["Caffeine 정책 캐시"]
    C -->|변경분 공유| R["Redis · 선택"] --> S["구독 서버 캐시"]
    C -->|색인| V[("pgvector")]
    Q["상담 요청"] -->|정형 요청·단답| T["업무 선택"]
    Q -->|자유로운 표현| AI["Spring AI ChatClient"] --> T
    T --> D["Kotlin 주문 판정"]
    DB[("주문·재고·행사")] --> D
    C --> D
    T --> P["정책 검색"]
    V --> P
    C --> P
    D --> A["근거 안내 또는 추가 질문"]
    P --> A
```

## 실제 모델 평가

| 항목 | 결과 |
| --- | --- |
| 최초 상담 30건 | 직접 처리 9/9건, 모델 도구 선택 10/21건 일치 |
| 지침 수정 후 새 질문 9건 | 9/9건 일치. 기존 30건은 재평가하지 않음 |
| 정책 검색 10건 | 평균 Recall@3 100%, 첫 결과에 정답 포함 8/10건 |

최초 오답 11건은 모두 주문 조회를 잘못 선택한 사례였습니다. [오류 분석과 문항별 결과](docs/EVALUATION.md) · [응답 시간과 비용](docs/EVALUATION.md#응답-시간과-요청당-비용)

## 시작하기

- **JDK 21**로 기본 테스트와 코드 스타일 검사 실행 — `./gradlew test ktlintCheck`
- **Docker**가 있으면 [로컬 서버 실행](docs/GETTING_STARTED.md) 후 [정책 검색](docs/API.md#정책-검색-테스트)을 체험할 수 있습니다. OpenAI 키와 Redis는 필요 없습니다.
- **주문 상담**은 별도 샘플 SQL이 필요합니다. [주문 준비](docs/GETTING_STARTED.md#샘플-주문) · [교환 상담 예시](docs/AGENT.md) · [IntelliJ 요청 모음](docs/commerce.http)

로컬 실습에서는 로그인 없이 고정 회원을 사용합니다. 가상 데이터만 입력하세요.

[아키텍처](docs/ARCHITECTURE.md) · [DB와 ERD](docs/DATABASE.md) · [시나리오와 정책 PDF](docs/README.md)
