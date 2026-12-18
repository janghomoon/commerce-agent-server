# Commerce Agent Server

커머스 운영팀이 교환·반품 문의를 검토할 때 주문 정보와 정책 조항을 함께 확인하고 고객 안내 초안을 작성하도록 돕는 AI 에이전트 프로젝트입니다.

[로컬 실행](docs/GETTING_STARTED.md) · [정책 조회 아키텍처](docs/ARCHITECTURE.md) · [DB 설계와 ERD](docs/DATABASE.md) · [시나리오와 평가 기준](docs/README.md) · [정책집 PDF](docs/commerce-policy-guide.pdf) · [주문·상담 API 실습](docs/API.md)

## Phase 3 로컬 검증

| 준비된 환경 | 확인 방법 |
| --- | --- |
| JDK 21과 저장소만 있음 | [기본 판정 테스트](docs/GETTING_STARTED.md#업무-판단-테스트)로 시나리오 30건과 추가 사례 5건을 확인합니다. |
| PostgreSQL과 개인용 샘플 SQL이 있음 | [DB 준비부터 HTTP 검증까지](docs/GETTING_STARTED.md#phase-3-로컬-실습)를 따라갑니다. |
| 샘플 주문과 서버가 준비됨 | IntelliJ에서 [commerce.http](docs/commerce.http)를 열거나 [curl 예시](docs/API.md#요청과-응답)를 실행합니다. |

세 경로 모두 OpenAI API 키가 필요 없습니다. 샘플 SQL은 Git에 포함되지 않습니다.

## 현재 구현 범위

```mermaid
flowchart LR
    PDF["정책 PDF 10개"] --> P["조항 23개 추출·검증"]
    P --> C["서버별 Caffeine"]
    P --> R["Redis 저장 및 변경 알림"]
    R --> C
    C --> D["Kotlin 업무 판단"]
    DB["PostgreSQL<br/>주문·재고·클레임·정책 수치"] --> Q["조회 서비스"]
    Q --> D
    A["상담 요청<br/>대상 상품·수량·상태"] --> D
    D --> O["판정·사유·정책 출처"]
```

- **정책 조회** · 정책 PDF를 조항별로 나눠 본문과 출처를 제공합니다. [테스트 서버에서 사은품 조항 조회하기](docs/GETTING_STARTED.md#브라우저에서-청크-조회)
- **캐시 동기화** · 변경된 PDF만 다시 읽고 Redis Pub/Sub으로 변경을 알립니다. 각 서버는 요청을 받을 때 로컬 캐시에서 조회합니다. [변경 알림을 놓쳤을 때의 동작](docs/ARCHITECTURE.md#알림과-정기-점검을-함께-쓰는-이유)
- **업무 데이터** · Flyway로 PostgreSQL에 주문·재고·클레임 등 [업무 테이블 14개](docs/DATABASE.md)를 생성합니다. [조회 서비스](docs/DATABASE.md#조회-서비스와-반환값)에서 주문·옵션·재고·클레임·행사·정책 기준을 읽습니다.
- **업무 판단** · [판단 서비스](docs/ARCHITECTURE.md#상담-판단)는 주문 정보와 정책 조항을 대조해 교환·반품 가능 여부, 사은품 회수, 포장 그룹, 필요한 증빙을 반환합니다.

현재 입력은 주문번호와 선택 상품, 요청 수량, 증상 등 구조화된 값입니다. 아래 안내문은 작성 예시입니다. 벡터 검색과 AI 답변 생성은 구현 전입니다.

## 부분 반품을 하면 사은품도 돌려줘야 할까요?

> 35만 원을 결제하고 볼캡을 받았어요. 10만 원짜리 바지만 반품하면 모자도 보내야 하나요?

**API에서 확인할 값** · [C305 반품 요청](docs/API.md#요청과-응답)을 실행하면 `decision=AVAILABLE`, `reasonCode=GIFT_RETURN`, `remainingAmount=250000`, `giftReturnRequired=true`가 반환됩니다. 반품할 수 있고 사은품은 돌려줘야 한다는 뜻입니다.

**고객 안내 예시**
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
