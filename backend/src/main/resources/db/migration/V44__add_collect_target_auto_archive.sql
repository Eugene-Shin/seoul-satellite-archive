-- 켜진 수집 대상은 새로 들어온 영상의 파일을 아카이빙 대기열에 넣고, 출처가 갱신한 영상의 파일은 다시 받는다
ALTER TABLE collect_target ADD COLUMN auto_archive BOOLEAN NOT NULL DEFAULT FALSE;
