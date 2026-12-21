import type {
    ArchiveEntry,
    ArchiveStatus,
    Collection,
    ImageFile,
    ImageFileRole,
    ImageResponse,
    LookDirection,
    OrbitDirection,
    Provider,
    SensorType,
} from "@/features/image/types";
import { formatKstDateTime } from "@/shared/utils/date";

export const SENSOR_TYPE_NAMES: Record<SensorType, string> = {
    OPTICAL: "광학",
    SAR: "SAR",
};

export const ORBIT_DIRECTION_NAMES: Record<OrbitDirection, string> = {
    ASCENDING: "상향",
    DESCENDING: "하향",
};

export const LOOK_DIRECTION_NAMES: Record<LookDirection, string> = {
    LEFT: "좌측",
    RIGHT: "우측",
};

export const IMAGE_FILE_ROLE_NAMES: Record<ImageFileRole, string> = {
    ORIGINAL: "원본",
    DATA: "데이터",
    PREVIEW: "미리보기",
    THUMBNAIL: "썸네일",
    METADATA: "메타데이터",
};

export const ARCHIVE_STATUS_NAMES: Record<ArchiveStatus, string> = {
    QUEUED: "대기 중",
    ARCHIVING: "아카이빙 중",
    ARCHIVED: "아카이빙 완료",
    FAILED: "아카이빙 실패",
};

export function isArchiveActive(status: ArchiveStatus | null): boolean {
    return status === "QUEUED" || status === "ARCHIVING";
}

// 원본 묶음 안 파일의 확장자별 개수. 많은 순, 같으면 이름 순(xml 24 · xsd 9 · tiff 6).
// 이름 순은 영어 기준이라 "확장자 없음"은 같은 개수 중 맨 뒤에 온다
export function entryExtensionSummary(entries: ArchiveEntry[]): string {
    const counts = new Map<string, number>();
    for (const entry of entries) {
        const extension = entryExtension(entry.path);
        counts.set(extension, (counts.get(extension) ?? 0) + 1);
    }
    return [...counts]
        .map(([extension, count]) => ({ extension, count }))
        .sort(
            (a, b) =>
                b.count - a.count ||
                a.extension.localeCompare(b.extension, "en"),
        )
        .map(({ extension, count }) => `${extension} ${count}`)
        .join(" · ");
}

// 원본 묶음 안의 폴더·파일. 폴더의 size·fileCount는 그 아래 모든 파일의 합
export type EntryNode = {
    name: string;
    folder: boolean;
    size: number;
    fileCount: number;
    children: EntryNode[];
};

// 경로를 "/"로 나눠 폴더 트리로 만든다. 같은 단계에서 폴더를 먼저, 그다음 이름 순
export function entryTree(entries: ArchiveEntry[]): EntryNode[] {
    const root = folderNode("");
    for (const entry of entries) {
        const names = entry.path.split("/");
        const fileName = names.pop() ?? "";
        let parent = root;
        for (const name of names) {
            parent.size += entry.size;
            parent.fileCount++;
            parent = childFolder(parent, name);
        }
        parent.size += entry.size;
        parent.fileCount++;
        parent.children.push({
            name: fileName,
            folder: false,
            size: entry.size,
            fileCount: 1,
            children: [],
        });
    }
    return sortTree(root.children);
}

function folderNode(name: string): EntryNode {
    return { name, folder: true, size: 0, fileCount: 0, children: [] };
}

function childFolder(parent: EntryNode, name: string): EntryNode {
    const found = parent.children.find(
        (child) => child.folder && child.name === name,
    );
    if (found) {
        return found;
    }
    const created = folderNode(name);
    parent.children.push(created);
    return created;
}

function sortTree(nodes: EntryNode[]): EntryNode[] {
    return nodes
        .map((node) => ({ ...node, children: sortTree(node.children) }))
        .sort(
            (a, b) =>
                Number(b.folder) - Number(a.folder) ||
                a.name.localeCompare(b.name, "en"),
        );
}

// 파일 이름의 마지막 점 뒤. 점이 없으면 "확장자 없음"
function entryExtension(path: string): string {
    const name = path.slice(path.lastIndexOf("/") + 1);
    const dot = name.lastIndexOf(".");
    return dot > 0 ? name.slice(dot + 1).toLowerCase() : "확장자 없음";
}

const SIZE_UNITS = ["B", "KB", "MB", "GB", "TB"];

// 1024 단위, 소수 한 자리(1.2 GB). 바이트는 정수로
export function fileSizeText(bytes: number | null): string {
    if (bytes === null) {
        return "";
    }
    let size = bytes;
    let unit = 0;
    while (size >= 1024 && unit < SIZE_UNITS.length - 1) {
        size /= 1024;
        unit++;
    }
    return unit === 0 ? `${size} B` : `${size.toFixed(1)} ${SIZE_UNITS[unit]}`;
}

// 픽셀 간격과 밴드 이름. 같은 이름도 제품마다 뜻이 달라서(HLS B05: L30 nir08, S30 rededge) 표준 이름을 괄호로 붙인다.
// 출처에 이름이 없는 밴드는 표준 이름, 그것도 없으면 번호로 보여준다
export function imageFileDetailText({
    pixelSpacingMeters,
    bands,
}: Pick<ImageFile, "pixelSpacingMeters" | "bands">): string {
    const spacing =
        pixelSpacingMeters === null ? [] : [`${pixelSpacingMeters} m`];
    const bandNames = bands.map(bandText);
    return [
        ...spacing,
        ...(bandNames.length ? [bandNames.join(", ")] : []),
    ].join(" · ");
}

function bandText({
    bandIndex,
    bandName,
    commonName,
}: ImageFile["bands"][number]): string {
    if (bandName === null) {
        return commonName ?? `밴드 ${bandIndex}`;
    }
    if (commonName === null || commonName === bandName) {
        return bandName;
    }
    return `${bandName} (${commonName})`;
}

export function satelliteText({
    satellite,
    instruments,
}: Pick<ImageResponse, "satellite" | "instruments">): string {
    return instruments ? `${satellite} (${instruments.join(", ")})` : satellite;
}

export function sensorTypeText({
    sensorType,
}: Pick<ImageResponse, "sensorType">): string {
    return SENSOR_TYPE_NAMES[sensorType];
}

export function acquiredAtText({
    acquiredAt,
}: Pick<ImageResponse, "acquiredAt">): string {
    return formatKstDateTime(acquiredAt);
}

export function acquiredEndAtText({
    acquiredEndAt,
}: Pick<ImageResponse, "acquiredEndAt">): string {
    return acquiredEndAt ? formatKstDateTime(acquiredEndAt) : "-";
}

export function resolutionText({
    resolution,
}: Pick<ImageResponse, "resolution">): string {
    if (resolution === null) {
        return "-";
    }
    const { minMeters, maxMeters } = resolution;
    return minMeters === maxMeters
        ? `${minMeters} m`
        : `${minMeters} ~ ${maxMeters} m`;
}

export function cloudCoverText({
    cloudCover,
}: Pick<ImageResponse, "cloudCover">): string {
    return cloudCover === null ? "-" : `${cloudCover}%`;
}

export function orbitDirectionText({
    orbitDirection,
}: Pick<ImageResponse, "orbitDirection">): string {
    return orbitDirection ? ORBIT_DIRECTION_NAMES[orbitDirection] : "-";
}

export function sourceUpdatedAtText({
    sourceUpdatedAt,
}: Pick<ImageResponse, "sourceUpdatedAt">): string {
    return sourceUpdatedAt ? formatKstDateTime(sourceUpdatedAt) : "-";
}

export function providerText({
    provider,
}: Pick<ImageResponse, "provider">): string {
    return `${provider.name} (${provider.isPaid ? "유료" : "무료"})`;
}

// 표기 문구에 촬영 연도(UTC)를 붙인다. 표기 의무가 없으면 null
export function creditText({
    collection,
    acquiredAt,
}: Pick<ImageResponse, "collection" | "acquiredAt">): string | null {
    return (
        collection.creditText &&
        `${collection.creditText} ${new Date(acquiredAt).getUTCFullYear()}`
    );
}

export function providerName(code: string, providers: Provider[]): string {
    return providers.find((provider) => provider.code === code)?.name ?? code;
}

export function collectionOptionLabel(
    collection: Collection,
    providers: Provider[],
): string {
    return `${providerName(collection.providerCode, providers)} · ${collection.title}`;
}
