# 로컬 실행 가이드

[프로젝트 소개](../README.md) · [캐시 동작](ARCHITECTURE.md) · [DB 설계와 ERD](DATABASE.md) · [주문·상담 API 실습](API.md)

JDK 21을 사용하고 모든 명령은 저장소 루트에서 실행합니다. OpenAI API 키는 실제 OpenAI 임베딩 또는 채팅을 선택할 때만 필요합니다.

| 확인할 내용 | 준비물 |
| --- | --- |
| [청크 조회 API](#브라우저에서-청크-조회) | JDK 21과 내장 H2 |
| [PDF 읽기와 JSON 내보내기](#정책-pdf-읽기) | JDK 21 |
| [Phase 5 대화형 상담](AGENT.md) | JDK 21, Docker, 주문 판정은 개인용 샘플 SQL 필요 |
| [Phase 4 정책 검색](#phase-4-정책-검색) | JDK 21, Docker, 로컬 PostgreSQL 비밀번호 |
| [Flyway와 pgvector](#postgresql로-서버-실행) | JDK 21, Docker |
| [두 서버의 캐시 동기화](#로컬에서-발행과-구독-확인하기) | JDK 21, 로컬 Redis, redis-cli |

## Phase 3 로컬 실습

[주문·상담 API](API.md)의 예제 포트는 **8080**입니다. 같은 포트에서 H2로 실행하는 `bootTestRun`에는 샘플 주문이 없습니다. 개인용 SQL이 없으면 [기본 판정 테스트](#업무-판단-테스트)부터 실행하세요.

### 이미 서버가 실행 중인 경우

[서버 상태](http://127.0.0.1:8080/actuator/health)가 `UP`이고 [A123 주문](http://127.0.0.1:8080/test/orders/A123?memberId=1001)에 `JK01-NAVY-M`이 보이면 DB 준비를 건너뜁니다. [IntelliJ 요청 모음](commerce.http)의 각 요청 옆 실행 버튼을 누르거나 [curl 예시](API.md#요청과-응답)를 사용하세요.

### 처음 실행하는 경우

1. [데이터베이스 준비](#1-데이터베이스-준비)에 따라 `.env`와 PostgreSQL을 준비합니다. 개인용 SQL은 `local/sample-data.sql`에 둡니다. 두 파일은 Git에서 제외됩니다.
2. 첫 번째 터미널에서 아래 명령으로 서버를 시작합니다. Flyway가 V1부터 V4까지 순서대로 적용한 뒤 Hibernate가 스키마를 검증합니다. Redis 없이 로컬 PDF를 읽습니다.

```sh
./gradlew bootRun --args='--spring.profiles.active=local --server.address=127.0.0.1 --server.port=8080 --policy.redis.enabled=false'
```

3. 서버 기동 후 다른 터미널을 열고 **샘플이 없는 로컬 DB에만** 아래 명령을 실행합니다. 주문번호 A123, B204, C305, D406, E507과 상품 행 8개가 준비됩니다.

```sh
docker exec -i commerce-agent-postgres psql -X -v ON_ERROR_STOP=1 -U commerce -d commerce_agent < local/sample-data.sql
```

4. [C305 반품 요청](API.md#요청과-응답)을 실행합니다. 35만 원 주문에서 두 번째 상품 10만 원을 반품하면 잔액 25만 원과 `GIFT_RETURN`이 반환됩니다. 시나리오를 재현할 때는 예시의 `requestedAt`을 그대로 사용합니다.

### 조회부터 HTTP까지 한 번에 검증

샘플 적재 후 PostgreSQL만 실행 중이면 됩니다. 테스트가 임시 포트를 사용하므로 8080 서버를 유지해도 됩니다.

```sh
RUN_SAMPLE_QUERY_TEST=true ./gradlew test --rerun --tests '*SampleQueryTest' --tests '*SampleDecisionTest' --tests '*SampleOrderHttpTest'
```

총 11개 테스트가 실행됩니다. 주문 조회가 404이면 포트와 `local` 프로필, 주문번호와 회원 ID 조합, 샘플 적재 여부를 확인합니다. `POLICY_UNKNOWN`이면 요청 시각과 정책 PDF, `policy_rule`의 버전·적용 기간을 확인합니다.

## 브라우저에서 청크 조회

아래 명령으로 서버를 시작한 뒤 표의 링크를 엽니다.

```sh
./gradlew bootTestRun
```

테스트 서버는 H2를 사용하며 Docker나 OpenAI API 키가 필요 없습니다. 이미 8080 포트에서 최신 코드의 로컬 서버를 실행 중이라면 해당 서버를 사용해도 됩니다.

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

수동 갱신 응답에서 `parsed`는 새로 파싱한 파일 수, `reused`는 재사용한 파일 수, `removed`는 제외한 파일 수입니다. 샘플이 그대로라면 `files=10, chunks=23, parsed=0, reused=10, removed=0`입니다. 입력 경로와 갱신 간격은 `policy.directory`, `policy.refresh-delay`로 변경할 수 있습니다.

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

전체 실행 시 샘플 기준으로 마지막 줄에 `읽기 완료: 10개 파일, 10페이지`가 표시됩니다. 통합 정책집은 중복을 피하기 위해 일괄 읽기에서 제외합니다. [PDF 리더 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/policy/reader/PdfPolicyReaderTest.kt)는 개별 PDF의 조항 ID 23개와 통합본의 페이지 구분을 검증합니다.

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

## PostgreSQL로 서버 실행

JDK 21과 Docker Desktop을 준비합니다. Spring Boot는 로컬에서 실행하고, PostgreSQL과 pgvector는 컨테이너 하나에서 사용합니다.

### 1. 데이터베이스 준비

처음 설정할 때만 프로젝트 루트에서 `cp -n .env.example .env`를 실행하고, `.env`의 `POSTGRES_PASSWORD`에 비밀번호를 입력합니다. 기존 DB를 사용한다면 초기화할 때 설정한 비밀번호를 유지합니다.

```sh
docker compose up -d --wait
```

처음 생성한 DB에는 [초기화 스크립트](../docker/init.sql)가 `vector` 확장을 설치합니다. 이후에는 Docker Desktop에서 `commerce-agent-postgres`를 시작하거나 중지할 수 있습니다.

### 2. 서버 실행

[Compose 설정](../compose.yaml)은 PostgreSQL만 시작합니다. 기본 `local` 프로필은 로컬 Redis를 사용합니다. Redis 없이 DB와 정책 조회만 확인하려면 아래 명령을 실행합니다.

```sh
./gradlew bootRun --args='--policy.redis.enabled=false'
```

Redis가 `127.0.0.1:6379`에서 실행 중이면 다음 명령을 사용하거나 IntelliJ에서 `CommerceAgentServerApplication.kt`를 실행합니다.

```sh
./gradlew bootRun
```

기본 `local` 프로필은 `.env`를 읽고 `localhost:5432/commerce_agent`에 `commerce` 사용자로 접속합니다. [서버 상태](http://localhost:8080/actuator/health)에서 `UP`을 확인합니다.

로컬 서버에서 다음 명령을 실행하면 HTTP 200과 `{"message":"spring controller 확인"}` 응답을 확인할 수 있습니다. 이 경로는 `local`, `test` 프로필에서만 활성화됩니다.

```sh
curl -i http://localhost:8080/test
```

### 3. Flyway 테이블 생성 확인

서버가 시작되면 Flyway가 [마이그레이션 SQL](../src/main/resources/db/migration)을 버전 순서대로 실행합니다. 재기동 시에는 기존 이력을 검증하고 새 버전만 적용합니다. 초기 마이그레이션에는 샘플 데이터가 없습니다.

[V1 초기 스키마](../src/main/resources/db/migration/V1__init_schema.sql)는 업무 테이블 14개와 조회용 B-tree 인덱스 10개를 `IF NOT EXISTS`로 생성하고 테이블, 컬럼, 외래 키에 설명을 등록합니다. 같은 이름의 테이블과 인덱스는 유지합니다. 기존 테이블은 V1에서 참조하는 컬럼과 제약조건을 갖춰야 합니다.

Flyway 이력이 없는 빈 DB에서는 첫 기동 시 V1부터 V4까지 순서대로 실행됩니다. 이미 다른 테이블이 있는 DB는 스키마와 적용 이력을 먼저 확인해야 합니다. V1 적용 후 테이블이 누락된 경우에는 재기동으로 복구되지 않습니다.

아래 명령으로 각 버전의 `success`가 `t`인지 확인합니다. 테이블 목록에는 업무 테이블 14개, [벡터 테이블](DATABASE.md#정책-벡터-테이블) `policy_vector`, [상담 테이블 2개](DATABASE.md#상담-세션과-메시지), [사용량 테이블](DATABASE.md#상담-사용량)과 `flyway_schema_history`가 표시됩니다.

```sh
docker exec commerce-agent-postgres psql -U commerce -d commerce_agent \
  -c "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank" \
  -c '\dt public.*'
```

모든 업무 테이블의 `id`는 PostgreSQL이 자동 생성하므로 INSERT 시 생략합니다. 적용한 파일은 유지하고 다음 변경은 `V5__설명.sql` 형식의 새 파일로 추가합니다. Hibernate는 스키마 검증만 수행하며 H2 기반 `test` 프로필에서는 Flyway를 비활성화합니다.

### 4. pgvector 확인

아래 명령으로 확장 버전과 동일한 두 벡터의 코사인 거리(`0`)를 확인합니다.

```sh
docker exec commerce-agent-postgres psql -U commerce -d commerce_agent \
  -c "SELECT extversion, '[1,0,0]'::vector <=> '[1,0,0]'::vector AS distance FROM pg_extension WHERE extname = 'vector';"
```

## 로컬에서 발행과 구독 확인하기

`local` 프로필은 기본적으로 발행 서버입니다. `test` 프로필은 기본적으로 Redis 없이 동작합니다. Redis 연결은 `127.0.0.1:6379`로 고정되어 있습니다. 같은 키를 쓰는 서버 중 한 대만 `publisher`로 실행합니다.

다른 발행 서버가 같은 키를 사용 중이라면 먼저 중지합니다. 로컬 Redis가 실행 중이면 다음 명령을 각각 다른 터미널에서 실행합니다. 첫 번째 서버가 기동한 뒤 두 번째를 시작합니다.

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

[Redis 통합 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/policy/cache/RedisPolicyIntegrationTest.kt)는 임시 키와 30초 TTL을 사용합니다. 기본 키를 분리하려면 두 서버에 같은 `--policy.redis.key`를 지정하세요. 채널 이름은 키 뒤에 `:refresh`를 붙입니다.

## Phase 4 정책 검색

JDK 21, Docker, 프로젝트 루트의 `.env`에 설정한 `POSTGRES_PASSWORD`가 필요합니다. 처음이면 [데이터베이스 준비](#1-데이터베이스-준비)를 먼저 확인합니다. 샘플 주문은 없어도 됩니다. 기존 DB라면 `vector` 확장이 설치되어 있어야 합니다. [V2](../src/main/resources/db/migration/V2__policy_vector.sql)는 검색 전용 테이블 `policy_vector`를 추가합니다.

```sh
docker compose up -d --wait
./gradlew bootRun --args='--spring.profiles.active=local --server.address=127.0.0.1 --server.port=8080 --policy.redis.enabled=false'
```

다른 터미널에서 아래 요청을 순서대로 실행합니다. [IntelliJ HTTP 요청](commerce.http)에서도 실행할 수 있습니다.

```sh
base=http://127.0.0.1:8080/test/policies
curl -sS -X POST "$base/index"
curl -sS "$base/search" --json '{"question":"부분 반품 후 남은 금액이 얼마면 볼캡을 회수하나요?","asOf":"2026-12-18","campaign":"CAP30","topK":3}'
```

- 첫 색인은 21건을 저장합니다. 같은 요청을 반복하면 `indexed=0`, `unchanged=21`입니다. PDF 수정 후 `POST /test/chunks/refresh`로 캐시를 갱신하고 다시 색인합니다. 캐시 갱신만으로 임베딩을 호출하지 않습니다.
- 모델명, 조항 키, 문서 제목, 조항 제목과 본문의 해시로 변경을 판별합니다. 변경본을 추가하고 해당 모델의 낡은 벡터를 같은 트랜잭션에서 제거합니다. 출처와 적용 조건은 항상 현재 캐시에서 읽습니다. 색인되지 않은 새 조항은 결과에 나타나지 않습니다.
- `asOf`는 필수입니다. `brand`와 `campaign`을 생략하면 공통 조항만 검색합니다. `documentId`로 범위를 좁힐 수 있습니다. 상담 사례와 같은 조항의 중복 유효 버전은 제외합니다. `topK`는 1~10이며 기본값은 3입니다.
- 결과의 `score`는 코사인 유사도입니다. 예시에서는 상위 3건 중 `PR-001-2`의 `chunk.metadata.source`와 `page`를 확인합니다. 금액, 기한, 재고 및 최종 판정은 기존 Kotlin 서비스가 담당합니다.

[검색 조건별 요청과 기대 결과](API.md#정책-검색-테스트)에서 행사·브랜드 불일치와 과거 사례 제외를 확인할 수 있습니다.

V2 적용 후 아래 명령으로 로컬 PostgreSQL 통합 테스트를 실행합니다. 테스트 데이터는 롤백합니다.

```sh
RUN_POLICY_VECTOR_TEST=true ./gradlew test --rerun --tests '*PolicySearchTest'
```

### OpenAI 임베딩 선택

기본 `local`은 문자 두 개씩의 출현 빈도를 사용하는 `mock` 모드입니다. 실제 의미 검색 품질은 별도로 평가해야 합니다. 유료 호출 전 결제 수단, 잔액, 키와 사용 한도를 확인합니다. `.env`에 `OPENAI_API_KEY`를 설정하고 위 실행 명령에서 `--spring.profiles.active=local,openai`로 변경합니다. 이 조합에서만 키를 Spring AI에 연결합니다. 서버 기동만으로는 과금되지 않습니다.

모드 전환 후 해당 모델로 색인을 한 번 실행합니다. OpenAI 모드에서는 변경된 조항과 검색 질문을 외부로 전송하므로 개인정보를 입력하지 마세요. [text-embedding-3-small](https://developers.openai.com/api/docs/models/text-embedding-3-small)은 [기본 1,536차원](https://developers.openai.com/api/docs/guides/embeddings/)을 사용합니다. 입력 100만 토큰당 $0.02 기준으로 색인과 검색에 총 1만 토큰을 사용하면 약 $0.0002입니다. 실제 사용량에 따라 비용이 달라집니다.

## 업무 데이터 조회 테스트

기본 테스트는 H2에서 자체 데이터를 생성하고 트랜잭션을 롤백합니다. 로컬 주문이 없어도 실행할 수 있습니다.

```sh
./gradlew test --tests '*CommerceQueryServiceTest'
```

로컬 PostgreSQL에 V1과 [기본 시나리오](README.md)의 샘플 주문 A123, B204, C305, D406, E507을 적재한 경우 아래 [추가 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/query/SampleQueryTest.kt)를 실행합니다. 개인용 샘플 SQL은 저장소에 포함하지 않습니다. 이 테스트는 Flyway와 Redis를 끄고 기존 주문과 정책을 조회합니다.

```sh
RUN_SAMPLE_QUERY_TEST=true ./gradlew test --rerun --tests '*SampleQueryTest'
```

## 업무 판단 테스트

서버를 별도로 실행할 필요가 없습니다. 첫 명령은 실제 정책 PDF와 테스트용 조회 결과를 조합해 시나리오 30건과 경계값을 확인합니다.

```sh
./gradlew test --tests '*CommerceDecisionTest'
```

아래 [로컬 검증](../src/test/kotlin/ai/jhm/commerceagentserver/decision/SampleDecisionTest.kt)은 PostgreSQL에 기본 주문 5건과 정책 수치가 적재된 경우에만 실행합니다. 2026년 12월 18일 14시(한국 시간)를 요청 시각으로 사용합니다. Flyway와 Redis는 끄고 주문과 정책을 읽습니다.

```sh
RUN_SAMPLE_QUERY_TEST=true ./gradlew test --rerun --tests '*SampleDecisionTest'
```
