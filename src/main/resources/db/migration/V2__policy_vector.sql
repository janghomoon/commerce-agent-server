-- 소규모 정책집은 근사 인덱스 없이 코사인 거리로 전수 검색한다.
CREATE TABLE policy_vector (
    id UUID PRIMARY KEY,
    content TEXT NOT NULL,
    metadata JSONB NOT NULL,
    embedding vector(1536) NOT NULL
);
