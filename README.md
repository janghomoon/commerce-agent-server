# Commerce Agent Server

## 목표

운영팀의 교환 검토를 돕는 AI 에이전트를 만듭니다. 주문 상태와 재고, 교환 정책을 바탕으로 교환 가능 여부와 근거를 제시하고 고객 안내 문구를 작성합니다.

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
