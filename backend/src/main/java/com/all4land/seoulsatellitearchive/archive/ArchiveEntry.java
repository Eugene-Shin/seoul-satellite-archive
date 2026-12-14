package com.all4land.seoulsatellitearchive.archive;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;

// 원본 묶음 안의 파일. size는 압축을 푼 크기
public record ArchiveEntry(String path, long size) {

    // zip 끝의 목차만 읽는다(압축은 풀지 않는다). 폴더 항목은 뺀다
    static List<ArchiveEntry> readZip(Path zip) throws IOException {
        try (ZipFile file = new ZipFile(zip.toFile())) {
            return file.stream()
                    .filter(entry -> !entry.isDirectory())
                    .map(entry -> new ArchiveEntry(entry.getName(), entry.getSize()))
                    .toList();
        }
    }
}
