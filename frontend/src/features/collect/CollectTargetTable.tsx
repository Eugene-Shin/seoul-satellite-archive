"use client";

import { PencilIcon, PlayIcon, PlusIcon, Trash2Icon } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";

import {
    AUTO_ARCHIVE_HINT,
    type CollectTargetEditing,
    CollectTargetFormDialog,
    ENABLED_HINT,
    UPDATE_EXISTING_HINT,
} from "@/features/collect/CollectTargetFormDialog";
import { DeleteCollectTargetDialog } from "@/features/collect/DeleteCollectTargetDialog";
import {
    useCollectTargets,
    useRunCollectTarget,
    useToggleCollectTarget,
} from "@/features/collect/queries";
import { describeCron } from "@/features/collect/schedule";
import type {
    CollectTarget,
    CollectTargetRequest,
} from "@/features/collect/types";
import { ErrorMessage, toastError } from "@/shared/components/ErrorMessage";
import { IconButton } from "@/shared/components/IconButton";
import { CELL, HEADER_CELL, MANAGE_CELL } from "@/shared/components/tableCells";
import { Button } from "@/shared/components/ui/button";
import { Switch } from "@/shared/components/ui/switch";
import { formatKstDateTime } from "@/shared/utils/date";

export function CollectTargetTable() {
    const { data: targets, error, refetch } = useCollectTargets();
    const [editing, setEditing] = useState<CollectTargetEditing>(null);
    const [deleting, setDeleting] = useState<CollectTarget | null>(null);

    return (
        <div className="flex max-h-[40%] min-h-0 shrink-0 flex-col gap-3">
            <div className="flex justify-end">
                <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setEditing("new")}
                >
                    <PlusIcon />
                    추가
                </Button>
            </div>
            <ErrorMessage error={error} onRetry={() => refetch()} />
            <div className="min-h-0 flex-1 overflow-auto rounded-lg border">
                <table className="w-full text-sm">
                    <thead className="sticky top-0 z-10 bg-muted">
                        <tr>
                            <th className={HEADER_CELL}>컬렉션</th>
                            <th className={HEADER_CELL}>일정</th>
                            <th className={HEADER_CELL}>다음 실행</th>
                            <th className={HEADER_CELL}>재조회 기간</th>
                            <th className={HEADER_CELL} title={ENABLED_HINT}>
                                메타데이터 정기 수집
                            </th>
                            <th
                                className={HEADER_CELL}
                                title={UPDATE_EXISTING_HINT}
                            >
                                수집마다 메타데이터 갱신
                            </th>
                            <th
                                className={HEADER_CELL}
                                title={AUTO_ARCHIVE_HINT}
                            >
                                파일 아카이빙
                            </th>
                            <th
                                className={`${MANAGE_CELL} bg-muted font-medium`}
                            >
                                관리
                            </th>
                        </tr>
                    </thead>
                    <tbody>
                        {(targets ?? []).map((target) => (
                            <CollectTargetRow
                                key={target.targetId}
                                target={target}
                                onEdit={() => setEditing(target)}
                                onDelete={() => setDeleting(target)}
                            />
                        ))}
                    </tbody>
                </table>
                <EmptyNotice targets={targets} />
            </div>
            <CollectTargetFormDialog
                editing={editing}
                onClose={() => setEditing(null)}
            />
            <DeleteCollectTargetDialog
                target={deleting}
                onClose={() => setDeleting(null)}
            />
        </div>
    );
}

function EmptyNotice({ targets }: { targets: CollectTarget[] | undefined }) {
    if (!targets || targets.length > 0) {
        return null;
    }
    return (
        <p className="p-4 text-center text-sm text-muted-foreground">
            수집 대상이 없습니다.
        </p>
    );
}

type CollectTargetRowProps = {
    target: CollectTarget;
    onEdit: () => void;
    onDelete: () => void;
};

function CollectTargetRow({ target, onEdit, onDelete }: CollectTargetRowProps) {
    const toggle = useToggleCollectTarget(target);
    const run = useRunCollectTarget(target.targetId);
    const title = target.collection.title;
    const schedule = describeCron(target.scheduleCron) ?? target.scheduleCron;
    const nextRun = target.nextRunAt
        ? formatKstDateTime(target.nextRunAt)
        : "꺼짐";

    function runNow() {
        run.mutate(undefined, {
            onSuccess: () => toast.success("수집을 등록했습니다."),
            onError: toastError,
        });
    }

    // 나머지 칸은 화면의 대상 값으로 채워 보내므로, 요청 중에 누른 것은 덮어쓰지 않게 무시한다.
    // 스위치를 disabled로 막으면 누르지 않은 스위치까지 흐려져 깜빡인다
    function change(changes: Partial<CollectTargetRequest>) {
        if (toggle.isPending) {
            return;
        }
        toggle.mutate(changes, {
            onError: toastError,
        });
    }

    return (
        <tr className="border-b">
            <td className={CELL}>
                <span className="block max-w-56 truncate" title={title}>
                    {title}
                </span>
            </td>
            <td className={CELL} title={target.scheduleCron}>
                {schedule}
            </td>
            <td className={CELL}>{nextRun}</td>
            <td className={CELL}>{target.lookbackDays}일</td>
            <td className={CELL}>
                <Switch
                    aria-label={`${title} 메타데이터 정기 수집`}
                    checked={target.enabled}
                    onCheckedChange={(enabled) => change({ enabled })}
                />
            </td>
            <td className={CELL}>
                <Switch
                    aria-label={`${title} 수집마다 메타데이터 갱신`}
                    checked={target.updateExisting}
                    onCheckedChange={(updateExisting) =>
                        change({ updateExisting })
                    }
                />
            </td>
            <td className={CELL}>
                <Switch
                    aria-label={`${title} 파일 아카이빙`}
                    checked={target.autoArchive}
                    onCheckedChange={(autoArchive) => change({ autoArchive })}
                />
            </td>
            <td className={`${MANAGE_CELL} bg-background`}>
                <IconButton
                    label={`${title} 지금 실행`}
                    variant="ghost"
                    size="icon-xs"
                    disabled={run.isPending}
                    onClick={runNow}
                >
                    <PlayIcon />
                </IconButton>
                <IconButton
                    label={`${title} 수정`}
                    variant="ghost"
                    size="icon-xs"
                    onClick={onEdit}
                >
                    <PencilIcon />
                </IconButton>
                <IconButton
                    label={`${title} 삭제`}
                    variant="ghost"
                    size="icon-xs"
                    onClick={onDelete}
                >
                    <Trash2Icon />
                </IconButton>
            </td>
        </tr>
    );
}
