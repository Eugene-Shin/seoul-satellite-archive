-- USGS M2M API로 파일을 받을 때 영상을 찾는 데이터셋. 같은 컬렉션이라도 센서마다 데이터셋이 다르다
-- (Landsat Collection 2 Level-2: 8·9 OLI/TIRS는 landsat_ot_c2_l2, 7 ETM+는 landsat_etm_c2_l2, 4·5 TM은 landsat_tm_c2_l2)
CREATE TABLE collection_m2m_dataset (
    collection_id BIGINT      NOT NULL REFERENCES image_collection (collection_id) ON DELETE CASCADE,
    satellite     VARCHAR(50) NOT NULL,  -- satellite_image.satellite 값(LANDSAT-9)
    dataset       VARCHAR(50) NOT NULL,
    PRIMARY KEY (collection_id, satellite)
);
