-- 켜진 수집 대상은 출처가 바꾸지 않은 영상의 메타데이터도 수집할 때마다 지금 규칙으로 다시 만들어 저장한다
ALTER TABLE collect_target ADD COLUMN update_existing BOOLEAN NOT NULL DEFAULT FALSE;

-- 실행을 등록할 때의 대상 설정. 실행은 이 값으로 한다
ALTER TABLE collect_run ADD COLUMN update_existing BOOLEAN NOT NULL DEFAULT FALSE;
