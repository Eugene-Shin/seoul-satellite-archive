-- 작업 종류: REQUEST는 검색 조건으로 요청한 작업, AUTO는 자동 아카이빙이 켜진 수집 대상의 실행 하나가 대기열에 넣은 파일 묶음
ALTER TABLE archive_job
    ADD COLUMN kind           VARCHAR(20) NOT NULL DEFAULT 'REQUEST' CHECK (kind IN ('REQUEST', 'AUTO')),
    -- 자동 작업을 만든 수집 실행. 수집 대상을 지우면 실행 이력과 함께 지워지므로 NULL로 남긴다
    ADD COLUMN collect_run_id BIGINT UNIQUE REFERENCES collect_run (run_id) ON DELETE SET NULL,
    -- 자동 작업이 수집한 컬렉션. 수집 대상을 지워도 어느 컬렉션의 작업이었는지 남긴다
    ADD COLUMN collection_id  BIGINT REFERENCES image_collection (collection_id) ON DELETE SET NULL,
    ALTER COLUMN filter DROP NOT NULL,
    ADD CONSTRAINT ck_archive_job_filter CHECK ((kind = 'REQUEST') = (filter IS NOT NULL));
