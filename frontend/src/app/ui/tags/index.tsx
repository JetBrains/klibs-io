import cn from "classnames";
import React from "react";
import Link from "next/link";
import styles from './styles.module.css';
import { textCn } from "@rescui/typography";
import { getTagSearchLink } from "@/app/helpers";
import { trackEvent, GAEvent } from "@/app/analytics";

interface TagsProps {
    className?: string;
    tags: string[];
    projectName: string;
}

export default function Tags({ className, tags, projectName }: TagsProps) {
    return (
        <ul className={cn(styles.row, textCn("rs-text-3"),className)}>
            {tags.map((tag,) => (
                <li key={tag} className={styles.tag}>
                    <Link
                        href={getTagSearchLink(tag)}
                        className={styles.tagLink}
                        onClick={() => trackEvent(GAEvent.PROJECT_TAG_CLICK, {eventCategory: projectName, eventLabel: tag})}
                    >
                        #{tag}
                    </Link>
                </li>
            ))}
        </ul>
    );
}