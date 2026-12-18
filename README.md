# Commerce Agent Server

커머스 운영팀이 교환·반품 문의를 검토할 때 주문 정보와 정책 조항을 함께 확인하고 고객 안내 초안을 작성하도록 돕는 AI 에이전트 프로젝트입니다.

**구현 현황** · 정책 PDF 10개에서 조항 23개를 추출해 테스트 API로 조회할 수 있습니다. 로컬에서 Redis Pub/Sub으로 두 서버의 정책 캐시를 동기화했습니다. 아래 고객 답변과 평가 사례 30개는 설계 예시입니다. 벡터 검색과 AI 답변 생성은 아직 구현 전입니다.

[정책집 PDF 보기](docs/commerce-policy-guide.pdf) · [시나리오와 평가 기준](docs/README.md) · [정책 캐시 동기화](#정책-캐시-동기화) · [로컬 실행](#로컬-실행)

## 부분 반품을 하면 사은품도 돌려줘야 할까요?

> 35만 원을 결제하고 볼캡을 받았어요. 10만 원짜리 바지만 반품하면 모자도 보내야 하나요?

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

## 정책 PDF 읽기

JDK 21을 설치한 뒤 프로젝트 루트에서 실행합니다. Spring 서버, Docker, DB, OpenAI API 키 없이도 확인할 수 있습니다.

```sh
# 사은품 정책 한 건
./gradlew -q readPolicies --args=PR-001.pdf

# docs/policies 바로 아래의 PDF 전체
./gradlew -q readPolicies

# PDF 리더 테스트만 실행
./gradlew test --tests '*PdfPolicyReaderTest'
```

한 건을 읽으면 콘솔에 파일명과 페이지 번호, 본문이 표시됩니다. 다음은 출력 일부입니다.

```text
=== PR-001.pdf / 1페이지 ===
업무 정책
PR-001 / v1
겨울 볼캡 증정과 부분 반품
```

전체 실행 시 샘플 기준으로 마지막 줄에 `읽기 완료: 10개 파일, 10페이지`가 표시됩니다. 통합 정책집은 중복을 피하기 위해 일괄 읽기에서 제외합니다. [PDF 리더 테스트](src/test/kotlin/ai/jhm/commerceagentserver/policy/reader/PdfPolicyReaderTest.kt)는 개별 PDF의 조항 ID 23개와 통합본의 페이지 구분을 검증합니다.

현재 리더는 텍스트가 포함된 PDF를 읽고 공통 머리글과 바닥글을 정리합니다. 스캔 이미지에 대한 OCR은 지원하지 않습니다.

## 조항별 청크 저장과 확인

```sh
# 전체 청크를 저장하고 키와 제목을 출력
./gradlew -q chunkPolicies

# 전체를 다시 저장하고 사은품 회수 조항만 콘솔에 출력
./gradlew -q chunkPolicies --args=PR-001-2
```

IntelliJ에서 `build/policies/chunks.json`을 열면 본문과 문서 유형, 적용 기간, 브랜드, 행사, 원본 파일명과 페이지를 확인할 수 있습니다. 샘플 10개에서 조항 23개가 생성됩니다. 과거 상담 사례는 `documentType`이 `case`인 참고 자료입니다.

현재 샘플처럼 페이지마다 정책 머리말이 있고 한 페이지 안에서 각 조항이 끝나는 PDF를 지원합니다. 문서 ID, 버전, 조항 ID로 키를 구성합니다. 예를 들어 `PR-001:v1:PR-001-2`입니다. 파싱과 중복 키 검증이 끝나면 기존 JSON을 교체합니다. `./gradlew clean`으로 삭제된 파일은 위 명령으로 다시 생성할 수 있습니다. DB 저장이나 임베딩은 수행하지 않습니다.

## 브라우저에서 청크 조회

프로젝트 루트에서 `./gradlew bootTestRun`을 실행합니다. 테스트 서버는 H2를 사용하며 Docker나 OpenAI API 키가 필요 없습니다. 이미 8080 포트에서 최신 코드의 로컬 서버를 실행 중이라면 해당 서버를 사용해도 됩니다.

| GET 요청 | 샘플 응답 |
|---|---|
| [전체 청크](http://127.0.0.1:8080/test/chunks?asOf=2026-12-18) | 23개 |
| [사은품 정책 필터](http://127.0.0.1:8080/test/chunks?documentId=PR-001&asOf=2026-12-18) | 3개 |
| [사은품 회수 기준](http://127.0.0.1:8080/test/chunks/PR-001-2?asOf=2026-12-18) | 본문과 출처를 포함한 JSON 객체 |

`local`, `test` 프로필에서만 사용할 수 있습니다. 각 서버는 기동 시 Caffeine에 청크를 한 건씩 저장합니다. 키는 문서 ID, 버전, 조항 ID를 조합한 값(예: `PR-001:v1:PR-001-2`)이고 값은 `PolicyChunk` 하나입니다. 샘플 PDF 10개에서 캐시 항목 23개가 생성됩니다. JSON 내보내기와 독립적으로 동작합니다.

### 조회 조건과 적용 기간

- `asOf`는 적용 기준일이며 기본값은 서울 기준 오늘입니다. 시작일과 종료일을 모두 포함합니다. 샘플은 2026년 12월에만 유효합니다.
- `documentId`는 문서 ID와 정확히 일치해야 합니다. `brand`와 `campaign`은 지정한 값과 공통 범위인 `ALL`을 포함합니다. 생략한 조건은 제한하지 않습니다.
- 목록은 조건에 맞는 모든 버전을, 단건은 유효한 버전 중 가장 높은 버전을 반환합니다. 결과가 없으면 각각 빈 배열과 HTTP 404를 반환합니다. 과거 상담 사례도 확인할 수 있는 테스트용 조회입니다.

```sh
curl 'http://127.0.0.1:8080/test/chunks?documentId=EX-003&brand=GOLF_A&campaign=WINTER26&asOf=2026-12-31'
curl -X POST http://127.0.0.1:8080/test/chunks/refresh
```

### 변경 감지와 갱신

발행 서버와 Redis를 끈 단독 서버는 PDF의 SHA-256을 비교합니다. 새 파일과 내용이 바뀐 파일만 파싱하고 삭제된 파일은 제외합니다. 전체 검증에 성공해야 새 결과를 한 번에 반영합니다. 손상된 PDF, 중복 키 또는 빈 폴더로 갱신이 실패하면 이전 결과를 유지합니다. 최초 기동 시에는 유효한 문서가 필요합니다.

수동 갱신 응답에서 `parsed`는 새로 파싱한 파일 수, `reused`는 재사용한 파일 수, `removed`는 제외한 파일 수입니다. 샘플이 그대로라면 `files=10, chunks=23, parsed=0, reused=10, removed=0`입니다. 입력 경로와 갱신 간격은 `policy.directory`, `policy.refresh-delay`로 변경할 수 있습니다.

## 정책 캐시 동기화

**조회는 각 서버의 메모리에서 처리하고, 정책이 바뀌면 Redis를 통해 공유합니다.** 예를 들어 사은품 회수 기준인 `PR-001-2`가 바뀌면 발행 서버 한 대가 변경된 PDF를 다시 읽습니다. 구독 서버는 PDF 파일 없이도 새 조항을 조회할 수 있습니다.

```mermaid
sequenceDiagram
    participant P as 발행 서버
    participant R as 로컬 Redis
    participant S as 구독 서버
    participant C as 구독 서버의 Caffeine
    P->>P: PDF 해시 비교 및 변경 문서 검증
    opt 데이터 변경 또는 Redis 키 만료
        P->>R: 전체 청크와 해시 저장 (TTL 24시간)
        R-->>S: Pub/Sub으로 updated 알림
    end
    Note over S,R: 최초 기동, 알림 수신, 정기 점검 시 수행
    S->>R: 최신 정책 데이터 조회
    R-->>S: 전체 청크와 파일별 해시
    S->>C: 변경된 경우 검증 후 교체
    S->>S: 조항 ID로 버전별 키 확인
    S->>C: 버전별 키로 조회
    C-->>S: 키마다 청크 한 건 반환
    S->>S: 조회 조건을 만족하는 최신 버전 선택
```

### 알림과 정기 점검을 함께 쓰는 이유

Redis에는 청크와 파일별 해시를 키 하나에 저장합니다. 채널에는 `updated`만 보냅니다. 구독이 끊긴 동안의 알림은 다시 받을 수 없으므로 구독 서버가 기동할 때와 정기 점검 때도 Redis에서 최신 데이터를 읽습니다.

| 동작 | 기본 시점 | 처리 내용 |
|---|---|---|
| 초기 적재 | 서버 기동 시 | 발행 서버는 PDF와 Redis 해시를 비교합니다. 구독 서버는 Redis에 저장된 데이터가 있어야 시작할 수 있습니다. |
| 파일 점검 | 발행 서버에서 60초 간격 | 새 파일과 변경된 파일만 파싱합니다. 변경이 없고 Redis 키가 유효하면 재발행하지 않습니다. |
| 변경 알림 | Redis 저장 직후 | 구독 서버가 다음 점검을 기다리지 않고 새 데이터를 읽습니다. |
| 누락 복구 | 구독 서버에서 60초 간격 | 알림을 놓쳤을 때도 최신 데이터와 대조해 캐시를 갱신합니다. |
| Redis 키 만료 | 저장 후 24시간 | 발행 서버가 다음 점검에서 키를 다시 만듭니다. 기존 JVM 캐시는 계속 사용할 수 있습니다. |

`@EnableScheduling`이 각 JVM에서 `@Scheduled` 작업을 활성화합니다. `policy.refresh-delay`는 첫 실행까지의 대기 시간과 이전 작업이 **끝난 뒤** 다음 실행까지의 간격을 정합니다. 기본값은 `60s`입니다. 변경 직후 확인하려면 발행 서버에 `POST /test/chunks/refresh`를 호출합니다.

**Redis TTL과 업무 정책 유효기간은 별개입니다.** `policy.redis.ttl`은 Redis 데이터의 보관 시간이며 조회할 때 연장되지 않습니다. Caffeine에는 별도 TTL이 없습니다. 각 서버는 조회 시 `asOf`로 적용 기간을 검사하므로 메모리에 남은 조항도 적용 기간이 지나면 반환하지 않습니다.

**장애 시 동작** · 실행 중 검증에 실패하면 기존 캐시를 유지합니다. 발행 서버에서 Redis 저장에 실패하면 발행 서버만 새 정책을 조회할 수 있고, 구독 서버는 이전 데이터를 유지합니다. 발행 서버가 다음 점검에서 저장을 재시도합니다.

### 로컬에서 발행과 구독 확인하기

`local` 프로필은 기본적으로 발행 서버입니다. `test` 프로필은 기본적으로 Redis 없이 동작합니다. Redis 연결은 `127.0.0.1:6379`로 고정되어 있습니다. 같은 키를 쓰는 서버 중 한 대만 `publisher`로 실행합니다.

로컬 Redis가 실행 중이면 다음 명령을 각각 다른 터미널에서 실행합니다. 첫 번째 서버가 기동한 뒤 두 번째를 시작합니다.

```sh
./gradlew bootTestRun --args='--server.port=18082 --policy.redis.enabled=true --policy.redis.role=publisher'
./gradlew bootTestRun --args='--server.port=18083 --policy.redis.enabled=true --policy.redis.role=subscriber'
```

```sh
redis-cli -h 127.0.0.1 TTL commerce-agent:local:policies:v1
redis-cli -h 127.0.0.1 PUBSUB NUMSUB commerce-agent:local:policies:v1:refresh
curl -X POST http://127.0.0.1:18082/test/chunks/refresh
curl 'http://127.0.0.1:18083/test/chunks/PR-001-2?asOf=2026-12-18'
RUN_REDIS_TEST=true ./gradlew test --rerun --tests '*RedisPolicyIntegrationTest'
```

TTL 명령은 남은 초를 표시합니다. 위 두 서버만 실행 중이라면 구독자 수는 1입니다. PDF 변경 없이 수동 갱신하면 `parsed=0`, `reused=10`이며 알림은 발행되지 않습니다.

[Redis 통합 테스트](src/test/kotlin/ai/jhm/commerceagentserver/policy/cache/RedisPolicyIntegrationTest.kt)는 임시 키와 30초 TTL을 사용합니다. 기본 키를 분리하려면 두 서버에 같은 `--policy.redis.key`를 지정하세요. 채널 이름은 키 뒤에 `:refresh`를 붙입니다.

[캐시 조회와 갱신 코드](src/main/kotlin/ai/jhm/commerceagentserver/policy/cache/PolicyCacheService.kt) · [Redis 저장과 구독 코드](src/main/kotlin/ai/jhm/commerceagentserver/policy/cache/LocalPolicyRedis.kt)

## 로컬 실행

JDK 21과 Docker Desktop을 준비합니다. Spring Boot는 로컬에서 실행하고, PostgreSQL과 pgvector는 컨테이너 하나에서 사용합니다.

### 1. 데이터베이스 준비

처음 설정할 때만 프로젝트 루트에서 `cp -n .env.example .env`를 실행하고, `.env`의 `POSTGRES_PASSWORD`에 비밀번호를 입력합니다. 기존 DB를 사용한다면 초기화할 때 설정한 비밀번호를 유지합니다.

```sh
docker compose up -d --wait
```

처음 생성한 DB에는 [초기화 스크립트](docker/init.sql)가 `vector` 확장을 설치합니다. 이후에는 Docker Desktop에서 `commerce-agent-postgres`를 시작하거나 중지할 수 있습니다.

### 2. 서버 실행

프로젝트 루트에서 아래 명령을 실행하거나 IntelliJ에서 `CommerceAgentServerApplication.kt`를 실행합니다.

```sh
./gradlew bootRun
```

기본 `local` 프로필은 `.env`를 읽고 `localhost:5432/commerce_agent`에 `commerce` 사용자로 접속합니다. [서버 상태](http://localhost:8080/actuator/health)에서 `UP`을 확인합니다.

로컬 서버에서 다음 명령을 실행하면 HTTP 200과 `{"message":"spring controller 확인"}` 응답을 확인할 수 있습니다. 이 경로는 `local`, `test` 프로필에서만 활성화됩니다.

```sh
curl -i http://localhost:8080/test
```

### 3. pgvector 확인

아래 명령으로 확장 버전과 동일한 두 벡터의 코사인 거리(`0`)를 확인합니다.

```sh
docker exec commerce-agent-postgres psql -U commerce -d commerce_agent \
  -c "SELECT extversion, '[1,0,0]'::vector <=> '[1,0,0]'::vector AS distance FROM pg_extension WHERE extname = 'vector';"
```

### OpenAI API 키 설정 (선택)

로컬에서 OpenAI를 사용할 때만 프로젝트 루트의 `.env`에 `OPENAI_API_KEY`를 추가합니다. `local` 프로필은 이 값을 `spring.ai.openai.api-key`로 읽습니다. 실제 키는 `.env.example`에 기록하지 않습니다.

기본 빌드와 테스트에는 키가 필요 없습니다. 현재는 키 설정만 준비된 상태이며 서버 기동 시 OpenAI를 호출하지 않습니다.
