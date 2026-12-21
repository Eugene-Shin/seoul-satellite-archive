import { describe, expect, it } from "vitest";

import {
    conditionItems,
    conditionSummary,
    groupJobFiles,
    isJobActive,
    jobDescription,
} from "@/features/archive/archiveText";
import type { ArchiveJob, QueueFile } from "@/features/archive/types";

describe("conditionItems", () => {
    it("값이 있는 조건만 검색 조건 탭의 이름으로 보여 준다", () => {
        expect(
            conditionItems({
                keyword: "seoul",
                acquiredFrom: "2026-01-01",
                satellites: ["SENTINEL-2A", "SENTINEL-2B"],
                instruments: [],
                sensorTypes: ["SAR"],
                isPaid: false,
                resolutionMin: 10,
                resolutionMax: 60,
                cloudMax: 30,
                bbox: [126.9, 37.5, 127.1, 37.6],
            }),
        ).toEqual([
            { label: "제목", value: "seoul" },
            { label: "촬영일", value: "2026-01-01 ~" },
            { label: "위성", value: "SENTINEL-2A, SENTINEL-2B" },
            { label: "센서 유형", value: "SAR" },
            { label: "유료 여부", value: "무료" },
            { label: "해상도", value: "10 ~ 60 m" },
            { label: "구름량", value: "30% 이하" },
            {
                label: "영역",
                value: "경도 126.90 ~ 127.10, 위도 37.50 ~ 37.60",
            },
        ]);
    });
});

describe("conditionSummary", () => {
    it("한 줄로 잇고, 조건이 없으면 알려 준다", () => {
        expect(
            conditionSummary({ acquiredTo: "2026-01-31", cloudMax: 0 }),
        ).toBe("촬영일: ~ 2026-01-31 / 구름량: 0% 이하");
        expect(conditionSummary({})).toBe("조건 없음");
    });
});

const job: ArchiveJob = {
    jobId: 1,
    kind: "REQUEST",
    filter: {},
    collectRunId: null,
    collectionTitle: null,
    createdAt: "2026-12-16T00:00:00Z",
    images: 1,
    queued: 0,
    archiving: 0,
    archived: 3,
    failed: 1,
};

describe("jobDescription", () => {
    it("요청 작업은 검색 조건, 자동 작업은 수집 실행을 보여 준다", () => {
        expect(jobDescription({ ...job, filter: { keyword: "S2" } })).toBe(
            "제목: S2",
        );
        const auto: ArchiveJob = {
            ...job,
            kind: "AUTO",
            filter: null,
            collectRunId: 33,
            collectionTitle: "Sentinel-2 L2A",
        };
        expect(jobDescription(auto)).toBe(
            "자동 아카이빙 · Sentinel-2 L2A 수집 #33",
        );
        expect(jobDescription({ ...auto, collectRunId: null })).toBe(
            "자동 아카이빙 · Sentinel-2 L2A 수집",
        );
        expect(
            jobDescription({
                ...auto,
                collectRunId: null,
                collectionTitle: null,
            }),
        ).toBe("자동 아카이빙");
    });
});

describe("isJobActive", () => {
    it("대기·받는 중인 파일이 남았을 때만 진행 중이다", () => {
        expect(isJobActive(job)).toBe(false);
        expect(isJobActive({ ...job, archiving: 1 })).toBe(true);
    });
});

describe("groupJobFiles", () => {
    function file(
        fileId: number,
        imageId: number,
        status: QueueFile["status"],
    ): QueueFile {
        return {
            fileId,
            imageId,
            imageTitle: `영상 ${imageId}`,
            fileName: `f${fileId}.tif`,
            status,
            failureReason: status === "FAILED" ? "502" : null,
        };
    }

    it("영상은 한 번씩, 파일은 실패·대기와 아카이빙 중·받음으로 나눈다", () => {
        const groups = groupJobFiles([
            file(1, 10, "ARCHIVED"),
            file(2, 10, "FAILED"),
            file(3, 20, "QUEUED"),
            file(4, 20, "ARCHIVING"),
        ]);

        expect(groups.images).toEqual([
            { imageId: 10, title: "영상 10" },
            { imageId: 20, title: "영상 20" },
        ]);
        expect(groups.failed.map((f) => f.fileId)).toEqual([2]);
        expect(groups.inProgress.map((f) => f.fileId)).toEqual([3, 4]);
        expect(groups.archived.map((f) => f.fileId)).toEqual([1]);
    });
});
