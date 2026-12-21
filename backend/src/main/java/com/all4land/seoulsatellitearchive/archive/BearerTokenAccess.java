package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.archive.ArchiveDownloader.Source;
import com.all4land.seoulsatellitearchive.provider.DownloadAuth;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 링크 그대로 받는다. 정해 둔 호스트로 갈 때만 제공 기관 토큰을 Bearer로 보낸다(인증이 없으면 보내지 않는다)
@Component
@RequiredArgsConstructor
class BearerTokenAccess implements DownloadAccess {

    private final ArchiveCredentials credentials;

    @Override
    public Set<DownloadAuth> supports() {
        return Set.of(DownloadAuth.NONE, DownloadAuth.EARTHDATA);
    }

    @Override
    public Source source(SourceFile file) {
        return new Source(
                file.href(), file.mediaType(), uri -> credentials.token(file.providerCode(), file.auth(), uri));
    }
}
