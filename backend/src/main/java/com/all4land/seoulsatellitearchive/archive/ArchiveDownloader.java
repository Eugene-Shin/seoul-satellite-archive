package com.all4land.seoulsatellitearchive.archive;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

// 출처 파일을 {경로}.part에 받고 다 받으면 이름을 바꾼다. 끊기면 .part를 남겨 두고 다음에 Range + If-Range로 이어받는다.
// 받는 도중 60초 동안 데이터가 오지 않으면 실패하도록 HttpURLConnection(SimpleClientHttpRequestFactory)을 쓴다.
// JDK HttpClient의 시간 제한은 응답 헤더까지만 걸린다.
// 리다이렉트는 주소마다 토큰을 보낼지 다시 정하려고 직접 따라간다
@Component
class ArchiveDownloader {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(60);

    private static final int MAX_REDIRECTS = 5;
    private static final Set<Integer> REDIRECTS = Set.of(301, 302, 303, 307, 308);
    // 출처 서버나 그 앞단이 잠시 응답하지 못한 것
    private static final Set<Integer> RETRYABLE = Set.of(502, 503, 504);
    // 오류 응답에서 사유를 찾으려고 읽는 앞부분. 큰 오류 페이지를 다 읽지 않는다
    private static final int ERROR_BODY_LIMIT = 2048;

    // 경로에 확장자가 없을 때 응답 Content-Type으로 정한다
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/tiff", "tif",
            "image/jpeg", "jpg",
            "image/png", "png",
            "application/zip", "zip",
            "application/xml", "xml",
            "text/xml", "xml",
            "application/json", "json",
            "application/x-hdf", "hdf",
            "application/gzip", "gz");

    private final RestClient restClient;

    ArchiveDownloader() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    // mediaType: 출처가 알려 준 형식(모르면 null). token: 그 주소에 보낼 Bearer 토큰
    record Source(String href, String mediaType, Function<URI, Optional<String>> token) {}

    record Downloaded(Path path, String extension, long sizeBytes) {}

    // 요청 한 번의 결과: 다 받았거나, 다른 주소로 가라고 했거나
    private sealed interface Step permits Done, Redirect {}

    private record Done(Downloaded downloaded) implements Step {}

    private record Redirect(URI to) implements Step {}

    // 파일 하나를 받는 동안 리다이렉트를 따라가도 그대로인 값
    private record Attempt(
            Source source,
            Path target,
            Path part,
            long received,
            String etag,
            boolean revalidate,
            Consumer<String> onEtag) {

        // .part가 있으면 이어받고, 이미 받은 파일이 있으면 그대로인지 묻는다
        static Attempt of(Source source, Path target, String etag, Consumer<String> onEtag) {
            Path part = target.resolveSibling(target.getFileName() + ".part");
            long received = sizeOf(part);
            boolean revalidate = received == 0 && etag != null && Files.exists(target);
            return new Attempt(source, target, part, received, etag, revalidate, onEtag);
        }

        boolean resume() {
            return received > 0 && etag != null;
        }
    }

    // onEtag: 응답의 ETag를 받기 전에 저장해 두어야 끊겼을 때 이어받을 수 있다.
    // 이미 받은 파일을 다시 받을 때는 If-None-Match로 물어서 그대로면(304) 받지 않는다
    Downloaded download(Source source, Path target, String etag, Consumer<String> onEtag) {
        Attempt attempt = Attempt.of(source, target, etag, onEtag);
        URI uri = URI.create(source.href());
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            switch (send(uri, attempt)) {
                case Done done -> {
                    return done.downloaded();
                }
                case Redirect redirect -> uri = redirect.to();
            }
        }
        throw new ArchiveDownloadException("출처가 리다이렉트를 " + MAX_REDIRECTS + "번 넘게 했습니다.");
    }

    private Step send(URI uri, Attempt attempt) {
        return restClient
                .get()
                .uri(uri)
                .headers(headers -> setHeaders(headers, uri, attempt))
                .exchange((request, response) -> handle(uri, response, attempt));
    }

    private static void setHeaders(HttpHeaders headers, URI uri, Attempt attempt) {
        attempt.source().token().apply(uri).ifPresent(headers::setBearerAuth);
        if (attempt.resume()) {
            headers.set(HttpHeaders.RANGE, "bytes=" + attempt.received() + "-");
            headers.set(HttpHeaders.IF_RANGE, attempt.etag());
        } else if (attempt.revalidate()) {
            headers.set(HttpHeaders.IF_NONE_MATCH, attempt.etag());
        }
    }

    private static Step handle(URI uri, ClientHttpResponse response, Attempt attempt) throws IOException {
        int status = response.getStatusCode().value();
        URI location = response.getHeaders().getLocation();
        if (REDIRECTS.contains(status) && location != null) {
            return new Redirect(uri.resolve(location));
        }
        if (attempt.revalidate() && status == 304) {
            Path target = attempt.target();
            return new Done(new Downloaded(
                    target, ArchivePaths.extension(target.getFileName().toString()), Files.size(target)));
        }
        return new Done(save(response, attempt));
    }

    // 206이면 이어 쓰고, 200이면(처음이거나 그사이 파일이 바뀌었으면) 처음부터 쓴다
    private static Downloaded save(ClientHttpResponse response, Attempt attempt) throws IOException {
        int status = response.getStatusCode().value();
        Path part = attempt.part();
        if (status == 416) {
            Files.deleteIfExists(part);
        }
        if (status != 200 && status != 206) {
            throw new ArchiveDownloadException(
                    "출처가 " + status + "로 응답했습니다." + errorDescription(response), RETRYABLE.contains(status));
        }
        HttpHeaders headers = response.getHeaders();
        // 로그인 페이지도 200으로 온다. 받다 만 .part를 덮어쓰지 않게 쓰기 전에 막는다
        if (MediaType.TEXT_HTML.equalsTypeAndSubtype(headers.getContentType())
                && !MediaType.TEXT_HTML_VALUE.equals(attempt.source().mediaType())) {
            throw new ArchiveDownloadException("파일 대신 웹 페이지(HTML)를 받았습니다. 로그인이 필요하거나 토큰이 만료됐을 수 있습니다.");
        }
        if (headers.getETag() != null) {
            attempt.onEtag().accept(headers.getETag());
        }
        boolean append = status == 206;
        Files.createDirectories(part.getParent());
        try (InputStream in = response.getBody();
                OutputStream out = Files.newOutputStream(
                        part,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE,
                        append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
            in.transferTo(out);
        }
        long size = Files.size(part);
        long length = headers.getContentLength();
        long expected = length < 0 ? -1 : (append ? attempt.received() : 0) + length;
        if (expected >= 0 && size != expected) {
            throw new ArchiveDownloadException("받은 크기(" + size + ")가 출처 크기(" + expected + ")와 다릅니다.");
        }
        Path target = attempt.target();
        String extension = ArchivePaths.extension(target.getFileName().toString());
        Path saved = target;
        if (extension.isEmpty()) {
            extension = headerExtension(headers);
            if (!extension.isEmpty()) {
                saved = target.resolveSibling(target.getFileName() + "." + extension);
            }
        }
        Files.move(part, saved, StandardCopyOption.REPLACE_EXISTING);
        return new Downloaded(saved, extension, size);
    }

    // OAuth 형식 오류 응답의 error_description(예: Earthdata 토큰 만료). JSON이 아니거나 없으면 빈 문자열
    private static String errorDescription(ClientHttpResponse response) {
        try (InputStream in = response.getBody()) {
            String description = JsonMapper.shared()
                    .readTree(in.readNBytes(ERROR_BODY_LIMIT))
                    .path("error_description")
                    .asString("");
            return description.isBlank() ? "" : " " + description;
        } catch (IOException | JacksonException e) {
            return "";
        }
    }

    // Content-Disposition 파일 이름이 먼저, 없으면 Content-Type. 못 찾으면 빈 문자열
    private static String headerExtension(HttpHeaders headers) {
        String fileName = headers.getContentDisposition().getFilename();
        if (fileName != null && !ArchivePaths.extension(fileName).isEmpty()) {
            return ArchivePaths.extension(fileName);
        }
        MediaType type = headers.getContentType();
        return type == null ? "" : EXTENSIONS.getOrDefault(type.getType() + "/" + type.getSubtype(), "");
    }

    private static long sizeOf(Path path) {
        try {
            return Files.exists(path) ? Files.size(path) : 0;
        } catch (IOException e) {
            return 0;
        }
    }
}
