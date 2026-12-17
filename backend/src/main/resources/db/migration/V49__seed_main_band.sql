-- 컬렉션별 주요 밴드
INSERT INTO main_band (collection_id, common_name, name)
SELECT c.collection_id, v.common_name, v.name
FROM (VALUES ('sentinel-2-c1-l2a', 'blue', NULL), ('sentinel-2-c1-l2a', 'green', NULL),
             ('sentinel-2-c1-l2a', 'red', NULL), ('sentinel-2-c1-l2a', 'nir', NULL),
             ('sentinel-2-c1-l2a', 'swir16', NULL), ('sentinel-2-c1-l2a', 'swir22', NULL),
             ('sentinel-2-c1-l2a', NULL, 'scl'),
             ('landsat-c2l2-sr', 'blue', NULL), ('landsat-c2l2-sr', 'green', NULL),
             ('landsat-c2l2-sr', 'red', NULL), ('landsat-c2l2-sr', 'nir08', NULL),
             ('landsat-c2l2-sr', 'swir16', NULL), ('landsat-c2l2-sr', 'swir22', NULL),
             ('landsat-c2l2-sr', NULL, 'qa_pixel'),
             ('landsat-c2l2-st', 'lwir11', NULL), ('landsat-c2l2-st', NULL, 'qa_pixel'),
             -- HLS L30, S30
             ('C2021957657-LPCLOUD', 'blue', NULL), ('C2021957657-LPCLOUD', 'green', NULL),
             ('C2021957657-LPCLOUD', 'red', NULL), ('C2021957657-LPCLOUD', 'nir08', NULL),
             ('C2021957657-LPCLOUD', NULL, 'Fmask'),
             ('C2021957295-LPCLOUD', 'blue', NULL), ('C2021957295-LPCLOUD', 'green', NULL),
             ('C2021957295-LPCLOUD', 'red', NULL), ('C2021957295-LPCLOUD', 'nir08', NULL),
             ('C2021957295-LPCLOUD', NULL, 'Fmask'),
             -- ECOSTRESS. MODIS는 층이 모두 .hdf 하나에 들어 있어 그 파일이 담긴다
             ('C3998139651-LPCLOUD', NULL, 'LST'), ('C3998139651-LPCLOUD', NULL, 'QC'),
             ('C1748058432-LPCLOUD', NULL, 'LST_Day_1km'), ('C1748046084-LPCLOUD', NULL, 'LST_Day_1km'))
         AS v (code, common_name, name)
JOIN image_collection c ON c.code = v.code;
