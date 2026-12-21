-- Landsat Collection 2 Level-2 두 컬렉션(SR, ST)의 위성별 M2M 데이터셋. Landsat 6은 궤도에 오르지 못해 영상이 없다
INSERT INTO collection_m2m_dataset (collection_id, satellite, dataset)
SELECT c.collection_id, d.satellite, d.dataset
FROM image_collection c,
     (VALUES ('LANDSAT-4', 'landsat_tm_c2_l2'),
             ('LANDSAT-5', 'landsat_tm_c2_l2'),
             ('LANDSAT-7', 'landsat_etm_c2_l2'),
             ('LANDSAT-8', 'landsat_ot_c2_l2'),
             ('LANDSAT-9', 'landsat_ot_c2_l2')) AS d (satellite, dataset)
WHERE c.provider = 'usgs'
  AND c.code IN ('landsat-c2l2-sr', 'landsat-c2l2-st');
