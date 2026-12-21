-- 이미 저장돼 있고 내용도 같아서 고치지 않은 영상 수
ALTER TABLE collect_run ADD COLUMN unchanged INTEGER NOT NULL DEFAULT 0;

-- 성공한 실행은 찾은 영상을 모두 처리했으므로 나머지가 변경 없음이다. 취소·실패한 실행은 처리하지 않은 영상도 찾은 수에 들어 있어 0으로 둔다
UPDATE collect_run
SET unchanged = found - inserted - updated - skipped
WHERE status = 'SUCCEEDED';
