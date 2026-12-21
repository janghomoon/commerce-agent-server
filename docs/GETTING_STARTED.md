# 로컬 실행

JDK 21과 Docker Compose가 필요합니다. 저장소 루트에서 실행하세요. 기본 실습은 모의 채팅과 모의 임베딩을 사용합니다.

## PostgreSQL로 서버 실행

처음에는 `cp -n .env.example .env`로 설정 파일을 만들고 `POSTGRES_PASSWORD`를 입력합니다. 기존 DB에는 최초 비밀번호를 사용합니다.

```sh
docker compose up -d --wait
./gradlew bootRun --args='--spring.profiles.active=local --server.address=127.0.0.1 --server.port=8080 --policy.redis.enabled=false --agent.fixed-at=2026-12-18T05:00:00Z'
```

[서버 상태](http://127.0.0.1:8080/actuator/health)가 `UP`이면 준비된 상태입니다. `agent.fixed-at`은 샘플 상담 시각을 한국 시간 2026년 12월 18일 14시로 고정합니다. 생략하면 `PERIOD_EXPIRED`가 나올 수 있습니다.

| 해볼 일 | 필요한 데이터 |
| --- | --- |
| [정책 색인과 검색](API.md#정책-검색-테스트) | 저장소에 포함된 정책 PDF |
| [주문별 판정](API.md#요청과-응답)과 [대화형 상담](AGENT.md) | 아래 샘플 주문 5건 |
| [응답 시간과 비용 재계산](EVALUATION.md#응답-시간과-요청당-비용) | 저장된 TSV만 사용. 서버 불필요 |

첫 기동 시 Flyway가 V1~V4를 적용합니다. [스키마](DATABASE.md)에 문제가 있다면 다른 터미널에서 각 버전의 `success`와 `vector` 확장을 확인합니다.

```sh
docker exec commerce-agent-postgres psql -U commerce -d commerce_agent \
  -c "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank" \
  -c "SELECT extversion FROM pg_extension WHERE extname='vector'"
```

## 샘플 주문

`local/sample-data.sql`은 Git에 포함되지 않습니다. [A123 조회](http://127.0.0.1:8080/test/orders/A123?memberId=1001)에 `JK01-NAVY-M`이 보이면 적재를 건너뜁니다. **샘플이 없는 로컬 DB에서만** 서버 기동 후 실행하세요.

```sh
docker exec -i commerce-agent-postgres psql -X -v ON_ERROR_STOP=1 -U commerce -d commerce_agent < local/sample-data.sql
```

## PDF와 청크 확인

```sh
./gradlew -q readPolicies --args=PR-001.pdf
./gradlew -q chunkPolicies --args=PR-001-2
curl -sS 'http://127.0.0.1:8080/test/chunks?asOf=2026-12-18'
curl -sS -X POST http://127.0.0.1:8080/test/chunks/refresh
```

Gradle 명령에서 `--args`를 빼면 전체를 출력합니다. PDF 10개에서 청크 23개를 추출합니다. 문서를 변경하면 캐시 갱신 후 [다시 색인](API.md#정책-검색-테스트)해야 합니다. PostgreSQL 없이 청크만 확인하려면 `./gradlew bootTestRun`으로 H2 서버를 실행합니다.

## 로컬에서 발행과 구독 확인하기

Redis가 `127.0.0.1:6379`에서 실행 중일 때만 필요합니다. 동일한 키의 발행 서버는 한 대만 두고, 아래 두 명령을 각각 별도 터미널에서 순서대로 실행합니다.

```sh
./gradlew bootTestRun --args='--server.port=18082 --policy.redis.enabled=true --policy.redis.role=publisher'
./gradlew bootTestRun --args='--server.port=18083 --policy.redis.enabled=true --policy.redis.role=subscriber'
```

```sh
redis-cli PUBSUB NUMSUB commerce-agent:local:policies:v1:refresh
curl -sS -X POST http://127.0.0.1:18082/test/chunks/refresh
curl -sS 'http://127.0.0.1:18083/test/chunks/PR-001-2?asOf=2026-12-18'
```

두 서버만 실행하면 구독자는 1개입니다. PDF 변경이 없으면 기존 10개 파일을 재사용하며 알림은 발행하지 않습니다. [동기화 구조](ARCHITECTURE.md#정책-캐시-동기화)

## OpenAI 선택 설정

실제 모델 사용 시 비용이 발생합니다. Git에서 제외한 `.env`에 `OPENAI_API_KEY`를 설정하고 위 실행 명령의 프로필을 `local,openai`로 바꾸세요.

- 임베딩은 `text-embedding-3-small`을 사용합니다. 전환 후 해당 모델로 색인하세요.
- 채팅은 `--agent.mode=openai`를 추가해야 `gpt-4.1-mini`를 사용합니다. 모의 채팅에서는 외부 임베딩을 부르는 정책 검색을 차단합니다.

## 테스트

```sh
# JDK 21만 필요
./gradlew test ktlintCheck

# PostgreSQL과 Flyway V4
RUN_POLICY_VECTOR_TEST=true ./gradlew test --rerun --tests '*PolicySearchTest'

# 샘플 주문 필요
RUN_SAMPLE_QUERY_TEST=true ./gradlew test --rerun --tests '*SampleQueryTest' --tests '*SampleDecisionTest' --tests '*SampleOrderHttpTest'
RUN_AGENT_TEST=true ./gradlew test --rerun --tests '*AgentSampleTest'

# 로컬 Redis 필요
RUN_REDIS_TEST=true ./gradlew test --rerun --tests '*RedisPolicyIntegrationTest'
```

상담 HTTP 테스트는 DB에 이력을 남깁니다. [모델 품질 평가와 재현 방법](EVALUATION.md#채점-및-재현)은 별도로 정리했습니다.
