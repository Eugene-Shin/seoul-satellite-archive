package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.archive.ArchiveDownloader.Source;
import com.all4land.seoulsatellitearchive.provider.DownloadAuth;
import java.util.Set;

// 제공 기관의 인증 방식마다 출처 파일을 실제로 받을 주소와 보낼 토큰을 정한다.
// 받기 직전(트랜잭션 밖)에 다시 받을 때마다 부른다. 출처가 주는 받을 주소는 시간이 지나면 막힐 수 있다
interface DownloadAccess {

    Set<DownloadAuth> supports();

    Source source(SourceFile file);

    // 받을 파일. 대기열에서 꺼낼 때(트랜잭션 안) 미리 꺼내 둔 값
    record SourceFile(Long fileId, String providerCode, DownloadAuth auth, String href, String mediaType) {}
}
