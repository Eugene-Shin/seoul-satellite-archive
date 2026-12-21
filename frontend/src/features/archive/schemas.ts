import { z } from "zod";

import {
    archiveStatusSchema,
    orbitDirectionSchema,
    sensorTypeSchema,
} from "@/features/image/schemas";
import { sliceResponseSchema } from "@/shared/api/schemas";

// 서버가 저장한 검색 조건. 값이 있는 칸만 온다
export const archiveFilterSchema = z.object({
    keyword: z.string().optional(),
    acquiredFrom: z.string().optional(),
    acquiredTo: z.string().optional(),
    satellites: z.array(z.string()).optional(),
    instruments: z.array(z.string()).optional(),
    sensorTypes: z.array(sensorTypeSchema).optional(),
    orbitDirection: orbitDirectionSchema.optional(),
    providers: z.array(z.string()).optional(),
    isPaid: z.boolean().optional(),
    resolutionMin: z.number().optional(),
    resolutionMax: z.number().optional(),
    cloudMax: z.number().optional(),
    bbox: z.tuple([z.number(), z.number(), z.number(), z.number()]).optional(),
});

// REQUEST: 검색 조건으로 요청한 작업, AUTO: 파일 아카이빙이 켜진 수집 대상의 수집 실행 하나가 넣은 파일
export const archiveJobKindSchema = z.enum(["REQUEST", "AUTO"]);

export const archiveJobSchema = z.object({
    jobId: z.number(),
    kind: archiveJobKindSchema,
    filter: archiveFilterSchema.nullable(),
    collectRunId: z.number().nullable(),
    collectionTitle: z.string().nullable(),
    createdAt: z.iso.datetime(),
    images: z.number(),
    queued: z.number(),
    archiving: z.number(),
    archived: z.number(),
    failed: z.number(),
});

export const archiveJobPageSchema = sliceResponseSchema(archiveJobSchema);

// 대기열 전체(요청 작업과 자동 아카이빙)의 상태별 파일 수
export const archiveSummarySchema = z.object({
    queued: z.number(),
    archiving: z.number(),
    failed: z.number(),
});

export const queueFileSchema = z.object({
    fileId: z.number(),
    imageId: z.number(),
    imageTitle: z.string(),
    fileName: z.string(),
    status: archiveStatusSchema,
    failureReason: z.string().nullable(),
});
