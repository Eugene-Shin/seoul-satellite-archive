"use client";

import { ChevronDownIcon, ChevronRightIcon } from "lucide-react";
import { useState } from "react";

import {
    entryExtensionSummary,
    type EntryNode,
    entryTree,
    fileSizeText,
} from "@/features/image/imageText";
import type { ArchiveEntry } from "@/features/image/types";

// 받은 원본 묶음(zip)만 펼칠 수 있다. 확장자별 개수를 먼저, 펼치면 폴더 트리. 길면 칸 안에서 스크롤
export function ArchiveEntryList({
    entries,
}: {
    entries: ArchiveEntry[] | null;
}) {
    const [open, setOpen] = useState(false);
    if (!entries || entries.length === 0) {
        return null;
    }
    const Icon = open ? ChevronDownIcon : ChevronRightIcon;
    const summary = `내부 파일 ${entries.length}개 · ${entryExtensionSummary(entries)}`;
    const tree = open ? entryTree(entries) : [];

    return (
        <div className="flex flex-col gap-1 pl-2">
            <button
                type="button"
                className="flex w-fit items-center gap-1 text-muted-foreground hover:text-foreground"
                aria-expanded={open}
                onClick={() => setOpen(!open)}
            >
                <Icon className="size-4" />
                {summary}
            </button>
            {open && (
                <ul className="flex max-h-60 flex-col overflow-auto rounded-md border p-2 text-xs">
                    {tree.map((node) => (
                        <EntryTreeNode key={nodeKey(node)} node={node} top />
                    ))}
                </ul>
            )}
        </div>
    );
}

// 맨 위 폴더만 열어 둔다(SAFE처럼 최상위 폴더가 하나면 바로 하위 폴더가 보인다)
function EntryTreeNode({
    node,
    top = false,
}: {
    node: EntryNode;
    top?: boolean;
}) {
    const [open, setOpen] = useState(top);
    const size = fileSizeText(node.size);

    if (!node.folder) {
        return (
            <li className="flex gap-2 pl-5">
                <span className="break-all">{node.name}</span>
                <span className="shrink-0 text-muted-foreground">{size}</span>
            </li>
        );
    }

    const Icon = open ? ChevronDownIcon : ChevronRightIcon;
    const folderSummary = `${node.fileCount}개 · ${size}`;

    return (
        <li className="flex flex-col">
            <button
                type="button"
                className="flex w-fit items-center gap-1 text-left"
                aria-expanded={open}
                onClick={() => setOpen(!open)}
            >
                <Icon className="size-4 shrink-0" />
                <span className="break-all">{node.name}/</span>
                <span className="shrink-0 text-muted-foreground">
                    {folderSummary}
                </span>
            </button>
            {open && (
                <ul className="flex flex-col pl-4">
                    {node.children.map((child) => (
                        <EntryTreeNode key={nodeKey(child)} node={child} />
                    ))}
                </ul>
            )}
        </li>
    );
}

// 같은 폴더 안에 같은 이름의 폴더와 파일이 있을 수 있다
function nodeKey(node: EntryNode): string {
    return node.folder ? `${node.name}/` : node.name;
}
