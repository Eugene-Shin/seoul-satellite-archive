import type { z } from "zod";

import type {
    archiveJobPageSchema,
    archiveJobSchema,
    archiveSummarySchema,
    failedFileSchema,
} from "@/features/archive/schemas";

export type ArchiveJob = z.infer<typeof archiveJobSchema>;
export type ArchiveSummary = z.infer<typeof archiveSummarySchema>;
export type FailedFile = z.infer<typeof failedFileSchema>;
export type ArchiveJobPage = z.infer<typeof archiveJobPageSchema>;
