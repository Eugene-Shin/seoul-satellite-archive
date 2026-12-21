import type { ArchiveJob, QueueFile } from "@/features/archive/types";
import {
    ORBIT_DIRECTION_NAMES,
    SENSOR_TYPE_NAMES,
} from "@/features/image/imageText";
import type { ImageSearchParams } from "@/features/image/types";

export type ConditionItem = { label: string; value: string };

// 검색 조건 중 값이 있는 칸. 이름은 검색 조건 탭과 같다
export function conditionItems(
    conditions: Omit<ImageSearchParams, "sorts" | "cursor" | "size">,
): ConditionItem[] {
    const items: ConditionItem[] = [];

    function add(label: string, value: string | undefined) {
        if (value) {
            items.push({ label, value });
        }
    }

    add("제목", conditions.keyword);
    add("촬영일", periodText(conditions.acquiredFrom, conditions.acquiredTo));
    add("위성", conditions.satellites?.join(", "));
    add("센서", conditions.instruments?.join(", "));
    add(
        "센서 유형",
        conditions.sensorTypes
            ?.map((type) => SENSOR_TYPE_NAMES[type])
            .join(", "),
    );
    add(
        "궤도 방향",
        conditions.orbitDirection &&
            ORBIT_DIRECTION_NAMES[conditions.orbitDirection],
    );
    add("영상 제공 기관", conditions.providers?.join(", "));
    add("유료 여부", paidText(conditions.isPaid));
    add(
        "해상도",
        rangeText(conditions.resolutionMin, conditions.resolutionMax, " m"),
    );
    add("구름량", rangeText(undefined, conditions.cloudMax, "%"));
    add("영역", bboxText(conditions.bbox));
    return items;
}

// 표 한 칸에 넣는 요약
export function conditionSummary(
    conditions: Omit<ImageSearchParams, "sorts" | "cursor" | "size">,
): string {
    const items = conditionItems(conditions);
    if (items.length === 0) {
        return "조건 없음";
    }
    return items.map((item) => `${item.label}: ${item.value}`).join(" / ");
}

function periodText(
    from: string | undefined,
    to: string | undefined,
): string | undefined {
    if (!from && !to) {
        return undefined;
    }
    return `${from ?? ""} ~ ${to ?? ""}`.trim();
}

function rangeText(
    from: number | undefined,
    to: number | undefined,
    unit: string,
): string | undefined {
    if (from !== undefined && to !== undefined) {
        return `${from} ~ ${to}${unit}`;
    }
    if (from !== undefined) {
        return `${from}${unit} 이상`;
    }
    if (to !== undefined) {
        return `${to}${unit} 이하`;
    }
    return undefined;
}

function paidText(isPaid: boolean | undefined): string | undefined {
    if (isPaid === undefined) {
        return undefined;
    }
    return isPaid ? "유료" : "무료";
}

function bboxText(bbox: ImageSearchParams["bbox"]): string | undefined {
    if (!bbox) {
        return undefined;
    }
    const [west, south, east, north] = bbox.map((value) => value.toFixed(2));
    return `경도 ${west} ~ ${east}, 위도 ${south} ~ ${north}`;
}

// 요청 작업은 검색 조건, 자동 작업은 어느 수집에서 넣었는지. 수집 대상을 지웠으면 실행 번호가 없다
export function jobDescription(job: ArchiveJob): string {
    if (job.kind === "REQUEST") {
        return conditionSummary(job.filter ?? {});
    }
    if (!job.collectionTitle) {
        return "자동 아카이빙";
    }
    const run = job.collectRunId === null ? "" : ` #${job.collectRunId}`;
    return `자동 아카이빙 · ${job.collectionTitle} 수집${run}`;
}

export function jobTotal(job: ArchiveJob): number {
    return job.queued + job.archiving + job.archived + job.failed;
}

export type JobFileGroups = {
    images: { imageId: number; title: string }[];
    failed: QueueFile[];
    inProgress: QueueFile[];
    archived: QueueFile[];
};

// 작업 상세 팝업의 칸: 영상(영상마다 한 번), 실패, 대기·아카이빙 중, 받음
export function groupJobFiles(files: QueueFile[]): JobFileGroups {
    const titles = new Map(
        files.map((file) => [file.imageId, file.imageTitle]),
    );
    return {
        images: [...titles].map(([imageId, title]) => ({ imageId, title })),
        failed: files.filter((file) => file.status === "FAILED"),
        inProgress: files.filter(
            (file) => file.status === "QUEUED" || file.status === "ARCHIVING",
        ),
        archived: files.filter((file) => file.status === "ARCHIVED"),
    };
}

// 받을 차례이거나 받는 중인 파일이 남은 작업
export function isJobActive(job: ArchiveJob): boolean {
    return job.queued + job.archiving > 0;
}
