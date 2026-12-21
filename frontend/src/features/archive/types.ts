import type { z } from "zod";

import type {
    archiveJobPageSchema,
    archiveJobSchema,
    archiveSummarySchema,
    queueFileSchema,
} from "@/features/archive/schemas";

export type ArchiveJob = z.infer<typeof archiveJobSchema>;
export type ArchiveSummary = z.infer<typeof archiveSummarySchema>;
export type QueueFile = z.infer<typeof queueFileSchema>;
export type ArchiveJobPage = z.infer<typeof archiveJobPageSchema>;
