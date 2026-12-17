package com.all4land.seoulsatellitearchive.archive;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import tools.jackson.databind.json.JsonMapper;

// 영상의 주요 밴드 파일과 manifest.json을 묶은 zip. 임시 파일 없이 응답으로 바로 쓴다
public record MainBandZip(String filename, List<Path> files, Manifest manifest) {

    public record Manifest(
            String title,
            String collection,
            String licenseName,
            String licenseUrl,
            String credit,
            List<ManifestFile> files) {}

    public record ManifestFile(String name, List<String> bands, long sizeBytes, String source) {}

    public void write(OutputStream out) throws IOException {
        ZipOutputStream zip = new ZipOutputStream(out);
        // GeoTIFF는 이미 압축돼 있어 다시 압축하지 않는다. STORED는 쓰기 전에 CRC를 알아야 해서
        // 파일을 두 번 읽으므로, 압축 없는 DEFLATED로 한 번만 읽는다
        zip.setLevel(Deflater.NO_COMPRESSION);
        for (Path file : files) {
            zip.putNextEntry(new ZipEntry(file.getFileName().toString()));
            Files.copy(file, zip);
            zip.closeEntry();
        }
        zip.putNextEntry(new ZipEntry("manifest.json"));
        zip.write(JsonMapper.shared().writerWithDefaultPrettyPrinter().writeValueAsBytes(manifest));
        zip.closeEntry();
        zip.finish();
    }
}
