package com.all4land.seoulsatellitearchive.global.config;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

// staleAfter: 하트비트가 이보다 오래 멈춘 ARCHIVING은 받던 서버가 죽은 것으로 본다. 하트비트 주기보다 넉넉히 길게
@ConfigurationProperties(prefix = "app.archive")
public record ArchiveProperties(
        Path root, @DefaultValue("PT10M") Duration staleAfter) {}
