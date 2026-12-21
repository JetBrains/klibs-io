import Link from "next/link";
import { textCn } from '@rescui/typography';
import { Tooltip } from '@rescui/tooltip';
import { Button } from "@rescui/button";
import { ArrowRightIcon, InfoOutlineIcon } from '@rescui/icons';
import { TrendingResponse } from "@/app/types";
import ProjectCard from "@/app/ui/project-card";
import Container from "@/app/ui/container";
import {
    TRENDING_MIN_HISTORY_WEEKS,
    TRENDING_MIN_NEW_STARS,
    TRENDING_WINDOW_DAYS,
} from "@/app/constants";

import styles from './styles.module.css';

export const HOME_TRENDING_CARDS = 6;
export const TRENDING_EMPTY_TEXT = 'Nothing is gaining stars faster than usual right now';
export const TRENDING_UNAVAILABLE_TEXT = 'Trending data is temporarily unavailable';

/** No response at all, or no published day recent enough to serve: the pipeline or the backend is down. */
export function isTrendingUnavailable(response: TrendingResponse | null): boolean {
    return response === null || response.day === null;
}

const HOW_WE_PICK = (
    <div className={styles.howWePick}>
        Libraries gaining GitHub stars faster than usual. Shown when a library has at
        least {TRENDING_MIN_NEW_STARS} new stars in the last {TRENDING_WINDOW_DAYS} days and its repository is
        older than {TRENDING_MIN_HISTORY_WEEKS} weeks.
    </div>
);

// Keeps the tooltip off the viewport edge on narrow screens; matches the page side gutter.
const TOOLTIP_MODIFIERS = [{ name: 'preventOverflow' as const, options: { padding: 16 } }];

/** The subtitle with the "How we pick" tooltip, shared by the home block and the trending page. */
export function TrendingSubtitle() {
    return (
        <p className={`${textCn('rs-text-3')} ${styles.subtitle}`}>
            Trending libraries in the last {TRENDING_WINDOW_DAYS} days by GitHub{' '}
            {/* Keeps the icon on the line with the last word instead of wrapping alone or floating at the edge. */}
            <span className={styles.lastWord}>
                stars
                <Tooltip placement="bottom" content={HOW_WE_PICK} modifiers={TOOLTIP_MODIFIERS}>
                    <InfoOutlineIcon className={styles.infoIcon} size="s" tabIndex={0} aria-label="How we pick"/>
                </Tooltip>
            </span>
        </p>
    );
}

interface TrendingViewProps {
    /**
     * Up to HOME_TRENDING_CARDS + 1 projects; the extra one only tells whether there are more.
     * Null when the request failed.
     */
    response: TrendingResponse | null;
}

/** Always shown, whatever the count: empty slots stay blank, and an empty or unavailable day says so. */
export default function TrendingView({ response }: TrendingViewProps) {
    const projects = response?.projects ?? [];

    let content;
    if (isTrendingUnavailable(response)) {
        content = <TrendingMessage text={TRENDING_UNAVAILABLE_TEXT} />;
    } else if (projects.length === 0) {
        content = <TrendingMessage text={TRENDING_EMPTY_TEXT} />;
    } else {
        content = (
            <Container mode="wrapper" cardGrid>
                {projects.slice(0, HOME_TRENDING_CARDS).map((entry) => (
                    <ProjectCard key={entry.project.id} featuredProject={entry.project} eventLabel="trending" />
                ))}
            </Container>
        );
    }

    return (
        <section className={styles.wrapper} data-testid="trending-section">
            <div className={styles.header}>
                <div className={styles.title}>
                    <h2 className={textCn('rs-h2')}>Trending</h2>
                    <TrendingSubtitle />
                </div>
                {projects.length > HOME_TRENDING_CARDS && (
                    <Link href="/trending">
                        <Button
                            data-testid="see-all-button-trending"
                            size="m"
                            mode="clear"
                            icon={<ArrowRightIcon />}
                            iconPosition={'right'}
                            tabIndex={-1}
                        >
                            See All
                        </Button>
                    </Link>
                )}
            </div>
            {content}
        </section>
    );
}

function TrendingMessage({ text }: { text: string }) {
    return <p className={`${textCn('rs-text-2')} ${styles.message}`} data-testid="trending-message">{text}</p>;
}
