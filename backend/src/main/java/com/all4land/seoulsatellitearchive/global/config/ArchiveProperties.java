package com.all4land.seoulsatellitearchive.global.config;

import com.all4land.seoulsatellitearchive.provider.DownloadAuth;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

// staleAfter: 하트비트가 이보다 오래 멈춘 ARCHIVING은 받던 서버가 죽은 것으로 본다. 하트비트 주기보다 넉넉히 길게
// tokenHosts: 인증 방식마다 토큰을 보내도 되는 호스트(하위 도메인 포함). 없으면 토큰을 보내지 않는다
// jobMaxImages: 검색 조건 요청 한 번에 넣을 수 있는 영상 수. 조건 없이 누르면 전체가 대상이 되는 것을 막는다
// retryDelays: 출처의 일시적인 오류(502·503·504, 연결 끊김)로 실패했을 때 다시 받기 전에 기다릴 시간. 개수만큼 다시 받는다.
// 그동안 다른 파일은 기다리므로 짧게 둔다
// usgs: USGS M2M API 주소와, 로그인 키를 새로 받기 전까지 쓸 시간(키는 2시간 유효해서 조금 짧게)
@ConfigurationProperties(prefix = "app.archive")
public record ArchiveProperties(
        Path root,
        @DefaultValue("PT10M") Duration staleAfter,
        @DefaultValue Map<DownloadAuth, List<String>> tokenHosts,
        @DefaultValue("500") int jobMaxImages,
        @DefaultValue({"PT10S", "PT30S"}) List<Duration> retryDelays,
        @DefaultValue Usgs usgs) {

    public record Usgs(
            @DefaultValue("https://m2m.cr.usgs.gov/api/api/json/stable")
            String apiUrl,

            @DefaultValue("PT1H50M") Duration keyLifetime) {}
}
