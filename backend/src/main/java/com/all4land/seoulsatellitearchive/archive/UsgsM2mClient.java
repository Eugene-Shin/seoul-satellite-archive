package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// USGS M2M API. 아이디와 토큰은 환경변수 PROVIDER_USGS_USERNAME, PROVIDER_USGS_TOKEN으로만 받는다.
// 로그인으로 받은 키는 여러 워커가 같이 쓰고, 만료됐다는 응답이 오면 한 번만 다시 로그인한다
@Slf4j
@Component
class UsgsM2mClient {

    private static final String USERNAME = "PROVIDER_USGS_USERNAME";
    private static final String TOKEN = "PROVIDER_USGS_TOKEN";
    // 키가 없거나 만료됐을 때 오는 오류 코드(AUTH_INVALID, AUTH_UNAUTHORIZED, AUTH_KEY_INVALID)
    private static final String AUTH_ERROR_PREFIX = "AUTH_";

    private final RestClient restClient;
    private final ArchiveProperties.Usgs properties;
    private final Environment environment;
    private final Clock clock;

    private String apiKey;
    private Instant apiKeyExpiresAt = Instant.MIN;

    UsgsM2mClient(ArchiveProperties properties, Environment environment, Clock clock) {
        this.restClient = RestClient.create();
        this.properties = properties.usgs();
        this.environment = environment;
        this.clock = clock;
    }

    // 영상(dataset, entityId)에서 이름이 fileName인 파일을 받을 주소. 주소는 키 없이 받는다
    String downloadUrl(String dataset, String entityId, String fileName) {
        JsonNode options = call("download-options", Map.of("datasetName", dataset, "entityIds", List.of(entityId)));
        JsonNode file = findFile(options, fileName);
        JsonNode request = call(
                "download-request",
                Map.of(
                        "downloads",
                        List.of(Map.of(
                                "entityId", file.path("entityId").asString(),
                                "productId", file.path("id").asString()))));
        JsonNode available = request.path("availableDownloads").path(0);
        if (!available.isMissingNode()) {
            return available.path("url").asString();
        }
        if (!request.path("preparingDownloads").isEmpty()) {
            throw new ArchiveDownloadException("USGS가 파일을 준비하고 있습니다.", true);
        }
        throw new ArchiveDownloadException("USGS가 다운로드 요청을 받지 않았습니다.");
    }

    // download-options는 받는 방법(묶음 zip, 밴드 파일)마다 한 항목씩 주고, 개별 파일 목록(secondaryDownloads)은
    // 모든 항목에 똑같이 붙여 준다. 파일 단위로 받으므로 받는 방법은 고르지 않고 이름이 맞는 첫 개별 파일을 쓴다
    private static JsonNode findFile(JsonNode options, String fileName) {
        for (JsonNode product : options) {
            for (JsonNode file : product.path("secondaryDownloads")) {
                if (fileName.equals(file.path("displayId").asString())
                        && file.path("available").asBoolean()) {
                    return file;
                }
            }
        }
        throw new ArchiveDownloadException("USGS M2M에서 받을 수 없는 파일입니다.");
    }

    private JsonNode call(String endpoint, Map<String, Object> body) {
        String key = apiKey();
        Response response = post(endpoint, body, key);
        if (response.authError()) {
            log.info("USGS M2M 키가 만료되어 다시 로그인함");
            expire(key);
            response = post(endpoint, body, apiKey());
        }
        return response.data(endpoint);
    }

    private synchronized String apiKey() {
        if (apiKey == null || !clock.instant().isBefore(apiKeyExpiresAt)) {
            apiKey = login();
            apiKeyExpiresAt = clock.instant().plus(properties.keyLifetime());
        }
        return apiKey;
    }

    // 다른 워커가 이미 새 키를 받았으면 그대로 둔다
    private synchronized void expire(String staleKey) {
        if (staleKey.equals(apiKey)) {
            apiKey = null;
        }
    }

    private String login() {
        String username = environment.getProperty(USERNAME);
        String token = environment.getProperty(TOKEN);
        // 실패 사유는 화면에 보이므로 서버 설정 이름은 로그에만 남긴다
        if (!StringUtils.hasText(username) || !StringUtils.hasText(token)) {
            log.warn("환경변수 {}, {}가 없어 USGS M2M에 로그인하지 못함", USERNAME, TOKEN);
            throw new ArchiveDownloadException("USGS 계정이 설정되지 않았습니다.");
        }
        return post("login-token", Map.of("username", username.strip(), "token", token.strip()), null)
                .data("login-token")
                .asString();
    }

    // M2M은 오류도 JSON(errorCode, errorMessage)으로 준다. 상태 코드와 상관없이 본문을 읽는다
    private Response post(String endpoint, Map<String, Object> body, String key) {
        return restClient
                .post()
                .uri(properties.apiUrl() + "/" + endpoint)
                .contentType(MediaType.APPLICATION_JSON)
                .headers(headers -> {
                    if (key != null) {
                        headers.set("X-Auth-Token", key);
                    }
                })
                .body(JsonMapper.shared().writeValueAsString(body))
                .exchange((request, response) -> new Response(
                        response.getStatusCode().value(),
                        JsonMapper.shared()
                                .readTree(StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8))));
    }

    private record Response(int status, JsonNode body) {

        boolean authError() {
            return body.path("errorCode").asString("").startsWith(AUTH_ERROR_PREFIX);
        }

        JsonNode data(String endpoint) {
            String errorCode = body.path("errorCode").asString("");
            if (!errorCode.isEmpty() || status >= 400) {
                String message = body.path("errorMessage").asString("");
                throw new ArchiveDownloadException(
                        "USGS M2M " + endpoint + " 오류(" + status + " " + errorCode + "): " + message, status >= 500);
            }
            return body.path("data");
        }
    }
}
