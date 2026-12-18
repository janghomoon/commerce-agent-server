-- 1. 상품 및 판매 정보
CREATE TABLE IF NOT EXISTS brand (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    brand_code VARCHAR(50) NOT NULL UNIQUE,
    brand_name VARCHAR(150) NOT NULL
);

CREATE TABLE IF NOT EXISTS seller (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    seller_code VARCHAR(50) NOT NULL UNIQUE,
    seller_name VARCHAR(150) NOT NULL,
    seller_type VARCHAR(20) NOT NULL CHECK (seller_type IN ('DIRECT', 'PARTNER'))
);

CREATE TABLE IF NOT EXISTS warehouse (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    warehouse_code VARCHAR(50) NOT NULL UNIQUE,
    warehouse_name VARCHAR(150) NOT NULL
);

CREATE TABLE IF NOT EXISTS product (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_code VARCHAR(50) NOT NULL UNIQUE,
    product_name VARCHAR(200) NOT NULL,
    brand_id BIGINT NOT NULL REFERENCES brand(id),
    seller_id BIGINT NOT NULL REFERENCES seller(id),
    price NUMERIC(15, 2) NOT NULL CHECK (price >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS product_option (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES product(id),
    sku VARCHAR(80) NOT NULL UNIQUE,
    color_code VARCHAR(50) NOT NULL,
    size_code VARCHAR(50) NOT NULL,
    UNIQUE (product_id, color_code, size_code)
);

COMMENT ON TABLE brand IS '브랜드별 행사 예외 적용 대상';
COMMENT ON TABLE seller IS '판매자 구분 DIRECT 자사, PARTNER 입점';
COMMENT ON TABLE warehouse IS '재고 보관 및 반품 회수 거점';
COMMENT ON TABLE product IS '판매자와 브랜드가 지정된 상품';
COMMENT ON TABLE product_option IS '색상과 사이즈별 상품 옵션';

-- 2. 주문
CREATE TABLE IF NOT EXISTS orders (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_no VARCHAR(50) NOT NULL UNIQUE,
    member_id BIGINT NOT NULL,
    order_status VARCHAR(30) NOT NULL,
    total_amount NUMERIC(15, 2) NOT NULL CHECK (total_amount >= 0),
    ordered_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS order_item (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id),
    line_no INTEGER NOT NULL CHECK (line_no > 0),
    product_option_id BIGINT NOT NULL REFERENCES product_option(id),
    brand_id BIGINT NOT NULL REFERENCES brand(id),
    seller_id BIGINT NOT NULL REFERENCES seller(id),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    payment_amount NUMERIC(15, 2) NOT NULL CHECK (payment_amount >= 0),
    delivery_status VARCHAR(30) NOT NULL,
    delivered_at TIMESTAMPTZ,
    return_warehouse_id BIGINT REFERENCES warehouse(id),
    pickup_method VARCHAR(30),
    UNIQUE (order_id, line_no),
    UNIQUE (order_id, id)
);

COMMENT ON TABLE orders IS '주문 헤더';
COMMENT ON TABLE order_item IS '주문 상품별 결제액과 배송 및 회수 정보';

-- 3. 재고
CREATE TABLE IF NOT EXISTS inventory (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_option_id BIGINT NOT NULL REFERENCES product_option(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouse(id),
    on_hand_quantity INTEGER NOT NULL CHECK (on_hand_quantity >= 0),
    reserved_quantity INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (reserved_quantity BETWEEN 0 AND on_hand_quantity),
    UNIQUE (product_option_id, warehouse_id)
);

COMMENT ON TABLE inventory IS '옵션과 창고별 재고, 가용 수량은 보유 수량에서 예약 수량을 차감';

-- 4. 취소·교환·반품
CREATE TABLE IF NOT EXISTS claim (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    claim_no VARCHAR(50) NOT NULL UNIQUE,
    order_id BIGINT NOT NULL REFERENCES orders(id),
    claim_type VARCHAR(20) NOT NULL CHECK (claim_type IN ('CANCEL', 'RETURN', 'EXCHANGE')),
    status VARCHAR(30) NOT NULL,
    reason_code VARCHAR(60) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CHECK (completed_at IS NULL OR completed_at >= created_at),
    UNIQUE (order_id, id)
);

CREATE TABLE IF NOT EXISTS claim_item (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id BIGINT NOT NULL,
    claim_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    allocated_amount NUMERIC(15, 2) NOT NULL CHECK (allocated_amount >= 0),
    exchange_option_id BIGINT REFERENCES product_option(id),
    FOREIGN KEY (order_id, claim_id) REFERENCES claim(order_id, id),
    FOREIGN KEY (order_id, order_item_id) REFERENCES order_item(order_id, id),
    UNIQUE (claim_id, order_item_id)
);

COMMENT ON TABLE claim IS '주문별 취소, 반품 및 교환 이력';
COMMENT ON TABLE claim_item IS '동일 주문에 속하는 클레임과 대상 주문 상품';

-- 5. 행사 및 사은품
CREATE TABLE IF NOT EXISTS promotion (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    campaign_code VARCHAR(50) NOT NULL UNIQUE,
    promotion_name VARCHAR(200) NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    CHECK (starts_at < ends_at)
);

CREATE TABLE IF NOT EXISTS order_item_promotion (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_item_id BIGINT NOT NULL REFERENCES order_item(id),
    promotion_id BIGINT NOT NULL REFERENCES promotion(id),
    UNIQUE (order_item_id, promotion_id)
);

CREATE TABLE IF NOT EXISTS order_gift (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id),
    promotion_id BIGINT NOT NULL REFERENCES promotion(id),
    gift_option_id BIGINT NOT NULL REFERENCES product_option(id),
    issued_at TIMESTAMPTZ NOT NULL,
    recovered_at TIMESTAMPTZ,
    CHECK (recovered_at IS NULL OR recovered_at >= issued_at),
    UNIQUE (order_id, promotion_id, gift_option_id)
);

COMMENT ON TABLE promotion IS '시즌오프와 사은품 지급 행사';
COMMENT ON TABLE order_item_promotion IS '주문 당시 상품별 행사 적용 이력';
COMMENT ON TABLE order_gift IS '주문과 행사별 사은품 지급 및 회수 이력';

-- 6. 정책 판단 기준
CREATE TABLE IF NOT EXISTS policy_rule (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    policy_id VARCHAR(50) NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    chunk_id VARCHAR(80) NOT NULL,
    rule_code VARCHAR(60) NOT NULL,
    rule_value NUMERIC(15, 2) NOT NULL CHECK (rule_value >= 0),
    unit VARCHAR(20) NOT NULL CHECK (unit IN ('DAYS', 'KRW', 'COUNT')),
    effective_from DATE NOT NULL,
    effective_to DATE NOT NULL,
    CHECK (effective_from <= effective_to),
    UNIQUE (policy_id, version, chunk_id, rule_code)
);

COMMENT ON TABLE policy_rule IS '정책 문서의 버전 및 조항과 연결된 정량 판단 기준';

-- 7. 조회 인덱스
-- PK와 UNIQUE로 생성되는 B-tree 인덱스의 선행 컬럼은 중복 생성하지 않는다.
CREATE INDEX IF NOT EXISTS idx_product_brand ON product (brand_id);
CREATE INDEX IF NOT EXISTS idx_product_seller ON product (seller_id);
CREATE INDEX IF NOT EXISTS idx_orders_member_ordered ON orders (member_id, ordered_at DESC);
CREATE INDEX IF NOT EXISTS idx_order_item_option ON order_item (product_option_id);
CREATE INDEX IF NOT EXISTS idx_order_item_seller ON order_item (seller_id);
CREATE INDEX IF NOT EXISTS idx_inventory_warehouse ON inventory (warehouse_id);
CREATE INDEX IF NOT EXISTS idx_claim_order_created ON claim (order_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_claim_item_order_item ON claim_item (order_item_id, claim_id);
CREATE INDEX IF NOT EXISTS idx_order_item_promotion_promotion ON order_item_promotion (promotion_id);
CREATE INDEX IF NOT EXISTS idx_order_gift_promotion ON order_gift (promotion_id);

-- 8. 컬럼 및 외래 키 설명
COMMENT ON COLUMN brand.id IS '브랜드 ID (자동 증가 기본 키)';
COMMENT ON COLUMN brand.brand_code IS '고유 브랜드 코드';
COMMENT ON COLUMN brand.brand_name IS '브랜드명';

COMMENT ON COLUMN seller.id IS '판매자 ID (자동 증가 기본 키)';
COMMENT ON COLUMN seller.seller_code IS '고유 판매자 코드';
COMMENT ON COLUMN seller.seller_name IS '판매자명';
COMMENT ON COLUMN seller.seller_type IS '판매 유형 (DIRECT 자사, PARTNER 입점)';

COMMENT ON COLUMN warehouse.id IS '창고 ID (자동 증가 기본 키)';
COMMENT ON COLUMN warehouse.warehouse_code IS '고유 창고 코드';
COMMENT ON COLUMN warehouse.warehouse_name IS '재고 보관 또는 회수 거점명';

COMMENT ON COLUMN product.id IS '상품 ID (자동 증가 기본 키)';
COMMENT ON COLUMN product.product_code IS '고유 상품 코드';
COMMENT ON COLUMN product.product_name IS '상품명';
COMMENT ON COLUMN product.brand_id IS '상품 브랜드 (brand.id)';
COMMENT ON COLUMN product.seller_id IS '상품 판매자 (seller.id)';
COMMENT ON COLUMN product.price IS '상품 판매 단가';
COMMENT ON COLUMN product.created_at IS '상품 등록 시각';

COMMENT ON COLUMN product_option.id IS '상품 옵션 ID (자동 증가 기본 키)';
COMMENT ON COLUMN product_option.product_id IS '옵션이 속한 상품 (product.id)';
COMMENT ON COLUMN product_option.sku IS '재고 관리에 사용하는 옵션별 고유 코드';
COMMENT ON COLUMN product_option.color_code IS '상품 색상 코드';
COMMENT ON COLUMN product_option.size_code IS '상품 사이즈 코드';

COMMENT ON COLUMN orders.id IS '주문 ID (자동 증가 기본 키)';
COMMENT ON COLUMN orders.order_no IS '고객 조회용 고유 주문번호';
COMMENT ON COLUMN orders.member_id IS '주문자 회원 ID (외부 회원 시스템)';
COMMENT ON COLUMN orders.order_status IS '주문 전체의 처리 상태';
COMMENT ON COLUMN orders.total_amount IS '원주문 총 결제액';
COMMENT ON COLUMN orders.ordered_at IS '주문 접수 시각';
COMMENT ON COLUMN orders.created_at IS '주문 레코드 생성 시각';

COMMENT ON COLUMN order_item.id IS '주문 상품 ID (자동 증가 기본 키)';
COMMENT ON COLUMN order_item.order_id IS '주문 상품이 속한 주문 (orders.id)';
COMMENT ON COLUMN order_item.line_no IS '주문 내 상품 행 번호 (1 이상)';
COMMENT ON COLUMN order_item.product_option_id IS '구매한 상품 옵션 (product_option.id)';
COMMENT ON COLUMN order_item.brand_id IS '주문 당시 브랜드 (brand.id)';
COMMENT ON COLUMN order_item.seller_id IS '주문 당시 판매자 (seller.id)';
COMMENT ON COLUMN order_item.quantity IS '해당 옵션의 주문 수량';
COMMENT ON COLUMN order_item.payment_amount IS '할인 후 해당 주문 행 전체에 배분된 상품 금액, 배송비 제외';
COMMENT ON COLUMN order_item.delivery_status IS '상품별 배송 상태';
COMMENT ON COLUMN order_item.delivered_at IS '기한 계산에 사용하는 배송 완료 시각, 미확인 시 NULL';
COMMENT ON COLUMN order_item.return_warehouse_id IS '반품 회수 창고, 미확정 시 NULL (warehouse.id)';
COMMENT ON COLUMN order_item.pickup_method IS '반품 수거 방식, 미지정 시 NULL';

COMMENT ON COLUMN inventory.id IS '재고 ID (자동 증가 기본 키)';
COMMENT ON COLUMN inventory.product_option_id IS '재고 관리 대상 옵션 (product_option.id)';
COMMENT ON COLUMN inventory.warehouse_id IS '재고를 보유한 창고 (warehouse.id)';
COMMENT ON COLUMN inventory.on_hand_quantity IS '예약분을 포함한 실물 보유 수량';
COMMENT ON COLUMN inventory.reserved_quantity IS '보유 수량 중 이미 예약된 수량';
COMMENT ON COLUMN inventory.updated_at IS '마지막 재고 반영 시각, 변경 시 호출자가 갱신';

COMMENT ON COLUMN claim.id IS '클레임 ID (자동 증가 기본 키)';
COMMENT ON COLUMN claim.claim_no IS '고객 조회용 고유 클레임 번호';
COMMENT ON COLUMN claim.order_id IS '취소·반품·교환을 요청한 원주문 (orders.id)';
COMMENT ON COLUMN claim.claim_type IS '요청 유형 (CANCEL 취소, RETURN 반품, EXCHANGE 교환)';
COMMENT ON COLUMN claim.status IS '클레임 처리 상태';
COMMENT ON COLUMN claim.reason_code IS '취소·반품·교환 사유 코드';
COMMENT ON COLUMN claim.created_at IS '클레임 등록 시각';
COMMENT ON COLUMN claim.completed_at IS '처리 완료 시각, 미완료 시 NULL';

COMMENT ON COLUMN claim_item.id IS '클레임 상품 ID (자동 증가 기본 키)';
COMMENT ON COLUMN claim_item.order_id IS '클레임과 대상 상품이 같은 주문에 속하도록 두 복합 외래 키가 공유하는 주문 ID';
COMMENT ON COLUMN claim_item.claim_id IS '대상 상품이 속한 클레임 (claim(order_id, id))';
COMMENT ON COLUMN claim_item.order_item_id IS '취소·반품·교환 대상 주문 상품 (order_item(order_id, id))';
COMMENT ON COLUMN claim_item.quantity IS '해당 주문 상품의 클레임 요청 수량';
COMMENT ON COLUMN claim_item.allocated_amount IS '부분 취소 및 반품 대상 수량에 배분된 상품 금액';
COMMENT ON COLUMN claim_item.exchange_option_id IS '교환으로 받을 상품 옵션, 미지정 시 NULL (product_option.id)';

COMMENT ON COLUMN promotion.id IS '행사 ID (자동 증가 기본 키)';
COMMENT ON COLUMN promotion.campaign_code IS '고유 캠페인 코드';
COMMENT ON COLUMN promotion.promotion_name IS '행사명';
COMMENT ON COLUMN promotion.starts_at IS '행사 시작 시각';
COMMENT ON COLUMN promotion.ends_at IS '행사 종료 시각';

COMMENT ON COLUMN order_item_promotion.id IS '주문 상품별 행사 적용 이력 ID (자동 증가 기본 키)';
COMMENT ON COLUMN order_item_promotion.order_item_id IS '행사가 적용된 주문 상품 (order_item.id)';
COMMENT ON COLUMN order_item_promotion.promotion_id IS '주문 당시 적용한 행사 (promotion.id)';

COMMENT ON COLUMN order_gift.id IS '사은품 지급 이력 ID (자동 증가 기본 키)';
COMMENT ON COLUMN order_gift.order_id IS '사은품을 지급한 주문 (orders.id)';
COMMENT ON COLUMN order_gift.promotion_id IS '사은품 지급 근거가 된 행사 (promotion.id)';
COMMENT ON COLUMN order_gift.gift_option_id IS '사은품으로 지급한 상품 옵션 (product_option.id)';
COMMENT ON COLUMN order_gift.issued_at IS '사은품 지급 시각';
COMMENT ON COLUMN order_gift.recovered_at IS '사은품 회수 시각, 미회수 시 NULL';

COMMENT ON COLUMN policy_rule.id IS '정책 판단 기준 ID (자동 증가 기본 키)';
COMMENT ON COLUMN policy_rule.policy_id IS '원본 정책 문서 ID (청크 메타데이터의 documentId)';
COMMENT ON COLUMN policy_rule.version IS '원본 정책 문서 버전';
COMMENT ON COLUMN policy_rule.chunk_id IS '판단 근거가 되는 정책 PDF 조항 ID';
COMMENT ON COLUMN policy_rule.rule_code IS '같은 조항의 판단 기준을 구분하는 코드';
COMMENT ON COLUMN policy_rule.rule_value IS '교환 가능 일수, 행사 기준 금액 또는 교환 횟수';
COMMENT ON COLUMN policy_rule.unit IS '기준값의 단위 (DAYS 일, KRW 원, COUNT 횟수)';
COMMENT ON COLUMN policy_rule.effective_from IS '기준 적용 시작일';
COMMENT ON COLUMN policy_rule.effective_to IS '기준 적용 종료일';

-- 외래 키별 참조 대상과 업무상 의미
COMMENT ON CONSTRAINT product_brand_id_fkey ON product IS '상품 브랜드 → brand.id';
COMMENT ON CONSTRAINT product_seller_id_fkey ON product IS '상품 판매자 → seller.id';
COMMENT ON CONSTRAINT product_option_product_id_fkey ON product_option IS '옵션이 속한 상품 → product.id';
COMMENT ON CONSTRAINT order_item_order_id_fkey ON order_item IS '주문 상품이 속한 주문 → orders.id';
COMMENT ON CONSTRAINT order_item_product_option_id_fkey ON order_item IS '구매한 상품 옵션 → product_option.id';
COMMENT ON CONSTRAINT order_item_brand_id_fkey ON order_item IS '주문 당시 브랜드 → brand.id';
COMMENT ON CONSTRAINT order_item_seller_id_fkey ON order_item IS '주문 당시 판매자 → seller.id';
COMMENT ON CONSTRAINT order_item_return_warehouse_id_fkey ON order_item IS '반품 회수 창고, 미확정 시 NULL → warehouse.id';
COMMENT ON CONSTRAINT inventory_product_option_id_fkey ON inventory IS '재고 관리 대상 옵션 → product_option.id';
COMMENT ON CONSTRAINT inventory_warehouse_id_fkey ON inventory IS '재고를 보유한 창고 → warehouse.id';
COMMENT ON CONSTRAINT claim_order_id_fkey ON claim IS '취소·반품·교환을 요청한 원주문 → orders.id';
COMMENT ON CONSTRAINT claim_item_order_id_claim_id_fkey ON claim_item IS '대상 상품이 속한 클레임 → claim(order_id, id)';
COMMENT ON CONSTRAINT claim_item_order_id_order_item_id_fkey ON claim_item IS '취소·반품·교환 대상 주문 상품 → order_item(order_id, id)';
COMMENT ON CONSTRAINT claim_item_exchange_option_id_fkey ON claim_item IS '교환으로 받을 상품 옵션, 미지정 시 NULL → product_option.id';
COMMENT ON CONSTRAINT order_item_promotion_order_item_id_fkey ON order_item_promotion IS '행사가 적용된 주문 상품 → order_item.id';
COMMENT ON CONSTRAINT order_item_promotion_promotion_id_fkey ON order_item_promotion IS '주문 당시 적용한 행사 → promotion.id';
COMMENT ON CONSTRAINT order_gift_order_id_fkey ON order_gift IS '사은품을 지급한 주문 → orders.id';
COMMENT ON CONSTRAINT order_gift_promotion_id_fkey ON order_gift IS '사은품 지급 근거가 된 행사 → promotion.id';
COMMENT ON CONSTRAINT order_gift_gift_option_id_fkey ON order_gift IS '사은품으로 지급한 상품 옵션 → product_option.id';
