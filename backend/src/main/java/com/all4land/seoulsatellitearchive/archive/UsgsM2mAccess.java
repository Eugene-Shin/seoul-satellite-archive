package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.archive.ArchiveDownloader.Source;
import com.all4land.seoulsatellitearchive.archive.ArchiveFileRepository.M2mScene;
import com.all4land.seoulsatellitearchive.provider.DownloadAuth;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// USGS 링크(landsatlook)는 로그인 웹 페이지로 보내서 바로 받을 수 없다. M2M에 영상과 파일 이름으로 받을 주소를 물어 그 주소로 받는다.
// M2M 목록에 없는 파일(썸네일, 미리보기 jpeg, MTL.json, STAC 브라우저 웹 페이지)은 받을 수 없어 실패로 남는다
@Component
@RequiredArgsConstructor
class UsgsM2mAccess implements DownloadAccess {

    private final ArchiveFileRepository archiveFileRepository;
    private final UsgsM2mClient client;

    @Override
    public Set<DownloadAuth> supports() {
        return Set.of(DownloadAuth.USGS);
    }

    @Override
    public Source source(SourceFile file) {
        M2mScene scene = archiveFileRepository
                .findM2mScene(file.fileId())
                .orElseThrow(() -> new ArchiveDownloadException("파일이 없습니다."));
        if (scene.getEntityId() == null) {
            throw new ArchiveDownloadException("영상 메타데이터에 USGS 영상 번호(landsat:scene_id)가 없습니다.");
        }
        if (scene.getDataset() == null) {
            throw new ArchiveDownloadException("M2M 데이터셋이 정해지지 않은 위성입니다(" + scene.getSatellite() + ").");
        }
        String fileName = file.href().substring(file.href().lastIndexOf('/') + 1);
        String url = client.downloadUrl(scene.getDataset(), scene.getEntityId(), fileName);
        return new Source(url, file.mediaType(), uri -> Optional.empty());
    }
}
