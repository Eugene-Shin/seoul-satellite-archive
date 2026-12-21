-- 검색 조건으로 요청한 아카이빙. 대기열은 archive_file 하나이고, 작업은 그 파일들을 묶어 진행률을 센다.
-- 상태 칸은 두지 않는다. 연결된 파일의 상태 개수로 진행 중인지 끝났는지 안다
CREATE TABLE archive_job (
    job_id     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    filter     JSONB       NOT NULL, -- 요청 당시 검색 조건
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 이미 받았거나 다른 요청이 넣은 파일도 연결한다. 영상을 지우면 파일 행과 함께 연결도 지워진다
CREATE TABLE archive_job_file (
    job_id  BIGINT NOT NULL REFERENCES archive_job (job_id) ON DELETE CASCADE,
    file_id BIGINT NOT NULL REFERENCES archive_file (file_id) ON DELETE CASCADE,
    PRIMARY KEY (job_id, file_id)
);

CREATE INDEX ix_archive_job_file_file ON archive_job_file (file_id);
