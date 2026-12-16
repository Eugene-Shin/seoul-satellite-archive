import { z } from "zod";

import {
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

export const archiveJobSchema = z.object({
    jobId: z.number(),
    filter: archiveFilterSchema,
    createdAt: z.iso.datetime(),
    images: z.number(),
    queued: z.number(),
    archiving: z.number(),
    archived: z.number(),
    failed: z.number(),
});

export const archiveJobPageSchema = sliceResponseSchema(archiveJobSchema);
