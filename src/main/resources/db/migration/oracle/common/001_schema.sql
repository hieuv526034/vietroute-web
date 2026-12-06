-- common (Oracle 26ai): bảng nhật ký API đã lọc.

CREATE TABLE IF NOT EXISTS api_request_journal (
    id RAW(16) PRIMARY KEY,
    recorded_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    instance_id VARCHAR2(36 CHAR) NOT NULL,
    trace_id VARCHAR2(64 CHAR) NOT NULL,
    method VARCHAR2(12 CHAR) NOT NULL,
    endpoint VARCHAR2(180 CHAR) NOT NULL,
    controller VARCHAR2(200 CHAR) NOT NULL,
    http_status NUMBER(10) NOT NULL,
    duration_ms NUMBER(19) NOT NULL,
    code VARCHAR2(16 CHAR),
    message_key VARCHAR2(120 CHAR),
    diagnostic VARCHAR2(40 CHAR),
    sql_state VARCHAR2(5 CHAR),
    replay_path VARCHAR2(240 CHAR) NOT NULL,
    query_json CLOB NOT NULL,
    request_body CLOB,
    response_body CLOB,
    content_kind VARCHAR2(12 CHAR) NOT NULL,
    created_by NUMBER(19) DEFAULT 0 NOT NULL,
    updated_by NUMBER(19) DEFAULT 0 NOT NULL,
    request_user_id NUMBER(19),
    CONSTRAINT api_request_journal_duration_ms_check CHECK (duration_ms >= 0),
    CONSTRAINT api_request_journal_http_status_check CHECK (http_status >= 100 AND http_status <= 599),
    CONSTRAINT api_request_journal_query_json_check CHECK (query_json IS JSON)
);

CREATE INDEX IF NOT EXISTS idx_api_journal_created_by ON api_request_journal (created_by);
CREATE INDEX IF NOT EXISTS idx_api_journal_recorded ON api_request_journal (recorded_at, id);
CREATE INDEX IF NOT EXISTS idx_api_journal_request_user ON api_request_journal (request_user_id, recorded_at DESC);
CREATE INDEX IF NOT EXISTS idx_api_journal_status ON api_request_journal (http_status, recorded_at);
CREATE INDEX IF NOT EXISTS idx_api_journal_trace ON api_request_journal (trace_id, recorded_at);
CREATE INDEX IF NOT EXISTS idx_api_journal_updated_by ON api_request_journal (updated_by);
