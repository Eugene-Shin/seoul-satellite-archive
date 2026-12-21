package com.all4land.seoulsatellitearchive.archive;

import static org.assertj.core.api.Assertions.assertThat;

import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.provider.DownloadAuth;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ArchiveCredentialsTest {

    private final ArchiveCredentials credentials = new ArchiveCredentials(
            new ArchiveProperties(
                    null,
                    Duration.ofMinutes(10),
                    Map.of(DownloadAuth.EARTHDATA, List.of("earthdatacloud.nasa.gov")),
                    500,
                    List.of(),
                    null),
            new MockEnvironment().withProperty("PROVIDER_NASA_CMR_TOKEN", " secret "));

    @Test
    void sendsTokenOnlyToAllowedHttpsHosts() {
        assertThat(token("https://data.lpdaac.earthdatacloud.nasa.gov/a.tif")).contains("secret");
        assertThat(token("https://earthdatacloud.nasa.gov/a.tif")).contains("secret");

        assertThat(token("http://data.lpdaac.earthdatacloud.nasa.gov/a.tif")).isEmpty();
        assertThat(token("https://evilearthdatacloud.nasa.gov/a.tif")).isEmpty();
        assertThat(token("https://earthdatacloud.nasa.gov.evil.com/a.tif")).isEmpty();
        assertThat(token("https://earthdatacloud.nasa.gov@evil.com/a.tif")).isEmpty();
        assertThat(token("https://bucket.s3.us-west-2.amazonaws.com/a.tif")).isEmpty();
    }

    @Test
    void sendsNothingForOtherAuthOrMissingToken() {
        URI uri = URI.create("https://data.lpdaac.earthdatacloud.nasa.gov/a.tif");

        assertThat(credentials.token("nasa-cmr", DownloadAuth.NONE, uri)).isEmpty();
        assertThat(credentials.token("usgs", DownloadAuth.EARTHDATA, uri)).isEmpty();
    }

    private Optional<String> token(String uri) {
        return credentials.token("nasa-cmr", DownloadAuth.EARTHDATA, URI.create(uri));
    }
}
