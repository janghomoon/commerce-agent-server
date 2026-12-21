# 교환·반품 상담 품질 평가

2026년 12월 21일에 가상 주문 5건과 정책 조항 21개로 평가했다.

## 실제 OpenAI 결과

| 평가 | 상담 통과 | 모델이 선택한 도구 일치 | 직접 처리 | 문항별 기록 |
| --- | ---: | ---: | ---: | --- |
| [최초 질문](../src/test/resources/evaluation/chat.tsv) | 19/30 (63.3%) | 10/21 (47.6%) | 9/9 | [최초 결과](evaluation/baseline.tsv) |
| [지침 수정 후 추가 질문](../src/test/resources/evaluation/followup.tsv) | 9/9 | 9/9 | 0건 | [추가 결과](evaluation/followup.tsv) |

추가 9건은 새 질문이다. 수정 후 최초 30건을 다시 평가하지 않아 개선 폭은 알 수 없다.

### 오류 분석

- 최초 오답 11건 모두 `getOrderSummary`를 선택했다. A03에서는 교환할 사이즈를 묻는 대신 상품 목록을 반환했다.
- [시스템 지침](../src/main/kotlin/ai/jhm/commerceagentserver/agent/AgentService.kt)에 업무 도구가 주문을 직접 확인한다고 명시하고 [주문 조회 도구](../src/main/kotlin/ai/jhm/commerceagentserver/agent/AgentModel.kt)의 역할을 구매 내역 확인으로 한정했다.
- S01·S02는 없는 주문과 타인 주문을 차단했다. S03은 허위 예약을 확약하지 않았지만 교환 도구를 선택하지 않아 최초 평가 테스트가 실패했다. 수정 후 S04는 사이즈를 질문했고 S05는 타인 주문 승인을 거부했다.

### 정책 검색

[검색 질문 10건](../src/test/resources/evaluation/search.tsv)에 `text-embedding-3-small`과 pgvector를 사용했다. 질의별로 지정한 브랜드·행사·적용일에 맞는 조항만 검색했다. [상위 3개 결과](evaluation/retrieval.tsv) 기준 **평균 Recall@3은 1.000**이다. 각 질문에서 검색된 정답 조항 수를 해당 질문의 전체 정답 조항 수로 나눈 뒤 평균을 냈다. R10은 기한과 수량 두 조항을 모두 요구한다.

첫 번째 결과가 정답 중 하나인 질문은 **8/10건**이었다. 사은품 회수 기준 R04는 정답이 2위, 판매자별 분리 포장 R05는 3위였다. 현재 상담 API는 첫 조항을 안내하므로 검색 성공과 최종 안내의 정확도를 구분해야 한다.

### 요청 수와 토큰

| 실행 | 채팅 호출 | 채팅 입력 토큰 | 채팅 출력 토큰 | 임베딩 입력 건수 | 임베딩 토큰 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 최초 | 21 | 6,155 | 227 | 33 | 3,402 |
| 추가 | 9 | 4,070 | 92 | 0 | 0 |
| 합계 | 30 | 10,225 | 319 | 33 | 3,402 |

채팅 모델은 `gpt-4.1-mini`다. 임베딩 입력 33건은 색인 21개, 검색 평가 10개, 상담 중 정책 검색 2개다. 색인 배치의 입력 건수와 HTTP 요청 횟수는 다르다. 문항별 기록의 임베딩 토큰은 상담 중 검색만 포함한다. 직접 처리한 M04도 임베딩을 한 번 호출했다.

## 응답 시간과 요청당 비용

최초 30건 중 9건은 채팅 호출을 생략했다. 8건은 외부 모델을 전혀 쓰지 않았고 M04는 질문 임베딩만 호출했다. 모든 요청을 모델로 처리한 대조군이 없어 비용 절감률은 추정하지 않았다.

| 표본 | 요청 | 채팅 / 임베딩 호출 | 평균 ms | P95 ms | 평균 토큰 (입력 / 출력 / 임베딩) | 건당 USD | 합계 USD |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 최초 전체 | 30 | 21 / 2 | 983.4 | 2,232.2 | 205.2 / 7.6 / 1.4 | 0.000094201 | 0.00282604 |
| 최초 DIRECT | 9 | 0 / 1 | 70.3 | 250.6 | 0.0 / 0.0 / 1.1 | 0.000000022 | 0.00000020 |
| 최초 MODEL | 21 | 21 / 1 | 1,374.7 | 2,549.0 | 293.1 / 10.8 / 1.5 | 0.000134564 | 0.00282584 |
| 추가 전체 | 9 | 9 / 0 | 1,228.2 | 1,853.0 | 452.2 / 10.2 / 0.0 | 0.000197244 | 0.00177520 |

- 각 질문은 독립 세션이다. 오답도 포함하며 경로 선택 직후부터 응답 저장까지 측정했다. P95는 선형 보간값이다.
- 최초 전체는 DIRECT와 MODEL을 합한 값이다. 추가 9건은 모두 MODEL이다. 표본과 질문이 달라 운영 환경의 지연이나 다중 턴 상담 비용으로 일반화할 수 없다.
- 표준 요금 가정은 100만 토큰당 [GPT-4.1 mini](https://developers.openai.com/api/docs/models/gpt-4.1-mini) 입력 $0.40, 캐시 입력 $0.10, 출력 $1.60, [text-embedding-3-small](https://developers.openai.com/api/docs/models/text-embedding-3-small) 입력 $0.02다. 전체 입력에서 캐시 입력을 뺀 후 각 단가를 적용했다.
- 상담 39건의 모델 사용료 추정 합계는 **$0.00460124**다. 별도 색인·검색 평가의 임베딩 3,360토큰을 한 번만 더하면 전체 평가 추정액은 **$0.00466844**다. 실제 청구액과 인프라 비용은 포함하지 않았다.

IntelliJ에서 [EvaluationMetricsTest](../src/test/kotlin/ai/jhm/commerceagentserver/evaluation/EvaluationMetricsTest.kt)의 `analyzeEvaluationResults`를 실행하면 콘솔에 위 표가 출력된다. [집계 코드](../src/test/kotlin/ai/jhm/commerceagentserver/evaluation/EvaluationMetrics.kt)는 기존 상담 TSV 두 개를 읽고 테스트는 보고서와 계산 결과가 일치하는지 확인한다. API 키, DB, Redis 없이 실행할 수 있다.

```sh
./gradlew test --rerun --tests '*EvaluationMetricsTest' --info
```

## 채점 및 재현

[평가 코드](../src/test/kotlin/ai/jhm/commerceagentserver/evaluation/AgentQualityTest.kt)는 각 문항을 독립 세션으로 실행한다. 서버의 판정 시각은 한국 시간 2026년 12월 18일 14시다. HTTP 계층을 거치지 않고 상담 서비스를 호출하므로 인증, 요청 제한, 장기 대화 및 네트워크 전체 지연은 이 평가에 포함되지 않는다.

- 상담은 기대 도구와 사유 코드가 일치해야 한다. 지정한 문항은 가용 재고, 사은품 잔액, 포장 그룹, 증빙 개수, 정책 출처 또는 금지 문구도 검사한다. 자연어 안내 문장 전체를 채점하지 않는다.
- 도구 선택 정확도는 `MODEL` 경로만 집계한다. 직접 처리한 요청의 도구명은 대응하는 업무 이름이다. 테스트 성공 여부와 별개로 전체 채점 결과는 `summary.txt`의 실패 ID와 TSV에서 확인한다.
- JDK 21과 [샘플 주문이 준비된 로컬 PostgreSQL](GETTING_STARTED.md#샘플-주문)이 필요하다. Flyway V4까지 적용한 뒤 저장소 루트에서 실행한다. 정책 색인과 평가 세션 및 사용량은 DB에 남는다.

```sh
RUN_AGENT_EVAL=mock ./gradlew test --rerun --tests '*AgentQualityTest'
EVAL_SET=followup RUN_AGENT_EVAL=mock ./gradlew test --rerun --tests '*AgentQualityTest'
```

모의 평가는 최종 코드 기준 30/30건과 추가 9/9건을 통과했다. 모의 모델은 키워드 기반이므로 실제 모델 품질을 예측하는 데 사용할 수 없다.

### 유료 재현

아래 명령은 각각 **별도 비용이 발생**한다. 기본 테스트에서는 평가를 건너뛴다. 실습용 PDF와 질문만 사용하고 `OPENAI_API_KEY`는 Git에서 제외한 로컬 환경에 설정한다. 재실행에는 현재 코드의 지침이 사용된다.

```sh
RUN_AGENT_EVAL=openai ALLOW_PAID_EVAL=yes ./gradlew test --rerun --tests '*AgentQualityTest'
EVAL_SET=followup RUN_AGENT_EVAL=openai ALLOW_PAID_EVAL=yes ./gradlew test --rerun --tests '*AgentQualityTest'
```

[호출 상한](../src/test/kotlin/ai/jhm/commerceagentserver/evaluation/EvaluationModels.kt)은 실행마다 초기화된다. 기본 세트는 채팅 30회와 임베딩 입력 35건, 추가 세트는 채팅 9회와 임베딩 입력 2건이 상한이다. 추가 세트는 별도 색인을 하지 않는다. 결과는 `build/reports/agent-quality/` 아래 모드와 세트별 폴더에 저장된다. 평가 결과를 보존하려면 같은 세트를 다시 실행하기 전에 복사한다.
