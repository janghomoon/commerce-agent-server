-- 첫 턴이 실패하면 세션이 생성되지 않아도 사용량을 남길 수 있도록 세션 FK를 두지 않는다.
CREATE TABLE agent_turn_usage (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id UUID NOT NULL,
    route VARCHAR(16) NOT NULL,
    mode VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    successful BOOLEAN NOT NULL,
    duration_ms BIGINT NOT NULL,
    chat_model VARCHAR(255),
    chat_calls INTEGER NOT NULL,
    input_tokens BIGINT,
    cached_tokens BIGINT,
    output_tokens BIGINT,
    embedding_model VARCHAR(255),
    embedding_calls INTEGER NOT NULL,
    embedding_tokens BIGINT
);
CREATE INDEX idx_agent_turn_usage_session ON agent_turn_usage (session_id, id);
