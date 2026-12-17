-- 주요 밴드 zip에 담을 데이터 파일. 컬렉션마다 행이 있고, 행이 없는 컬렉션은 zip이 없다.
-- 광학 밴드는 표준 이름(common_name)으로 고른다. 표준 이름이 없는 층(S2 scl, Landsat qa_pixel, HLS Fmask, LST)은
-- 밴드 이름이나 에셋 키(name)로 고른다
CREATE TABLE main_band (
    main_band_id  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    collection_id BIGINT      NOT NULL REFERENCES image_collection (collection_id) ON DELETE CASCADE,
    common_name   VARCHAR(20) REFERENCES band_common_name (name),
    name          VARCHAR(50),                                         -- 밴드 이름(Fmask) 또는 에셋 키(scl)
    CONSTRAINT ck_main_band_one_key CHECK ((common_name IS NULL) <> (name IS NULL)),
    CONSTRAINT uq_main_band_common_name UNIQUE (collection_id, common_name),
    CONSTRAINT uq_main_band_name UNIQUE (collection_id, name)
);
