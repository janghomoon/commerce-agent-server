# 교환·반품 상담 시나리오

[전체 정책집 PDF](commerce-policy-guide.pdf) · [주문 판정 API](API.md) · [상담 API](AGENT.md) · [모델 품질 평가](EVALUATION.md)

가상 주문 5건을 바탕으로 재고·상품 상태·정책 조건을 바꾼 30개 사례입니다. 각 문서의 고객 안내 문구와 도구명은 예시입니다.

| 시나리오 | 관련 정책 PDF | 검증할 차이 |
|---|---|---|
| [SC-01 일반 상품 사이즈 교환](scenarios/SC-01.md) | [EX-001](policies/EX-001.pdf) | 재고 부족과 조회 오류 |
| [SC-02 시즌오프 상품의 교환 예외](scenarios/SC-02.md) | [EX-001](policies/EX-001.pdf), [EX-002](policies/EX-002.pdf), [EX-003](policies/EX-003.pdf) | 행사 제한과 예외의 적용 순서 |
| [SC-03 사은품을 받은 주문의 부분 반품](scenarios/SC-03.md) | [RT-001](policies/RT-001.pdf), [PR-001](policies/PR-001.pdf) | 30만 원 경계와 기회수 여부 |
| [SC-04 자사·입점 상품 혼합 반품](scenarios/SC-04.md) | [RT-001](policies/RT-001.pdf), [LG-001](policies/LG-001.pdf), [LG-002](policies/LG-002.pdf) | 반품 가능 여부와 합포장 여부 |
| [SC-05 상품 불량 의심 문의](scenarios/SC-05.md) | [QA-001](policies/QA-001.pdf), [QA-002](policies/QA-002.pdf) | 증빙 요청과 품질 검수 |

## 공통 판정 기준

- 기본 시각은 한국 시간 2026년 12월 10일 주문, 15일 배송 완료, 18일 14시 상담입니다.
- 특별한 조건이 없으면 각 상품 1개, 미착용, 택 부착, 기존 접수 이력 없음으로 가정합니다. 실제 상담에서 누락된 조건은 다시 묻습니다.
- 판정은 가능(`AVAILABLE`), 불가(`UNAVAILABLE`), 추가 질문(`NEED_MORE_INFO`), 담당자 확인(`REVIEW_REQUIRED`)으로 나뉩니다.

[업무 판정 테스트](../src/test/kotlin/ai/jhm/commerceagentserver/decision/CommerceDecisionTest.kt)는 실제 PDF 조항과 구조화된 요청으로 판정·사유·근거를 검증합니다. [과거 상담 사례](policies/CS-001.pdf)는 검색과 판정에서 제외합니다.
