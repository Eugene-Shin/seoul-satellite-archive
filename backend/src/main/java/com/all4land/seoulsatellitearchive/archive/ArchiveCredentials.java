package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.provider.DownloadAuth;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

// 제공 기관 토큰은 환경변수 PROVIDER_{CODE}_TOKEN으로만 받는다(nasa-cmr → PROVIDER_NASA_CMR_TOKEN).
// 링크는 관리자가 아무 주소로나 등록할 수 있고 출처도 다른 서버로 리다이렉트하므로, 정해 둔 https 호스트에만 보낸다
@Component
@RequiredArgsConstructor
class ArchiveCredentials {

    private final ArchiveProperties properties;
    private final Environment environment;

    Optional<String> token(String providerCode, DownloadAuth auth, URI uri) {
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            return Optional.empty();
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        List<String> allowed = properties.tokenHosts().getOrDefault(auth, List.of());
        if (allowed.stream().noneMatch(entry -> host.equals(entry) || host.endsWith("." + entry))) {
            return Optional.empty();
        }
        String name = "PROVIDER_" + providerCode.toUpperCase(Locale.ROOT).replace('-', '_') + "_TOKEN";
        return Optional.ofNullable(environment.getProperty(name))
                .map(String::strip)
                .filter(StringUtils::hasText);
    }
}
