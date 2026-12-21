-- 지운 archive_file 행의 경로. 행이 어떻게 지워지든(영상 삭제 CASCADE, 링크 제거) 트리거가 남기고,
-- 아카이브 정리 작업이 디스크 파일을 지운 뒤 이 행을 지운다. 롤백되면 함께 사라진다
CREATE TABLE archive_trash (
    trash_id     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    archive_path TEXT NOT NULL
);

CREATE FUNCTION archive_file_to_trash() RETURNS trigger AS $$
BEGIN
    INSERT INTO archive_trash (archive_path) VALUES (OLD.archive_path);
    RETURN OLD;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tr_archive_file_to_trash
    AFTER DELETE ON archive_file
    FOR EACH ROW
    WHEN (OLD.archive_path IS NOT NULL)
    EXECUTE FUNCTION archive_file_to_trash();
