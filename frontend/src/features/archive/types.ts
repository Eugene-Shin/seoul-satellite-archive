import type { z } from "zod";

import type {
    archiveJobPageSchema,
    archiveJobSchema,
} from "@/features/archive/schemas";

export type ArchiveJob = z.infer<typeof archiveJobSchema>;
export type ArchiveJobPage = z.infer<typeof archiveJobPageSchema>;
