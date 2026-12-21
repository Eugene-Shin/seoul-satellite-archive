-- 받는 중인 서버가 살아 있다는 표시. 오래 갱신되지 않은 ARCHIVING은 서버가 죽은 것으로 보고 다시 대기열에 넣는다
ALTER TABLE archive_file ADD COLUMN heartbeat_at TIMESTAMPTZ;
