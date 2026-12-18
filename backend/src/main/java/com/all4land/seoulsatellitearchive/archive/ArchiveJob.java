package com.all4land.seoulsatellitearchive.archive;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArchiveJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long jobId;

    @Enumerated(EnumType.STRING)
    private ArchiveJobKind kind;

    // 요청 작업만
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String filter;

    // 자동 작업만. 수집 대상을 지우면 null
    private Long collectRunId;

    // 자동 작업만. 수집 대상을 지워도 남는다
    private Long collectionId;

    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    public static ArchiveJob request(String filter) {
        ArchiveJob job = new ArchiveJob();
        job.kind = ArchiveJobKind.REQUEST;
        job.filter = filter;
        return job;
    }

    public static ArchiveJob auto(Long collectRunId, Long collectionId) {
        ArchiveJob job = new ArchiveJob();
        job.kind = ArchiveJobKind.AUTO;
        job.collectRunId = collectRunId;
        job.collectionId = collectionId;
        return job;
    }
}
