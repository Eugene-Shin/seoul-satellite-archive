import { describe, expect, it } from "vitest";

import {
    conditionItems,
    conditionSummary,
    isJobActive,
} from "@/features/archive/archiveText";
import type { ArchiveJob } from "@/features/archive/types";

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

describe("isJobActive", () => {
    const job: ArchiveJob = {
        jobId: 1,
        filter: {},
        createdAt: "2026-12-16T00:00:00Z",
        images: 1,
        queued: 0,
        archiving: 0,
        archived: 3,
        failed: 1,
    };

    it("대기·받는 중인 파일이 남았을 때만 진행 중이다", () => {
        expect(isJobActive(job)).toBe(false);
        expect(isJobActive({ ...job, archiving: 1 })).toBe(true);
    });
});
