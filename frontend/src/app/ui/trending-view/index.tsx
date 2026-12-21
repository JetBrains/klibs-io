import Link from "next/link";
import { textCn } from '@rescui/typography';
import { Tooltip } from '@rescui/tooltip';
import { Button } from "@rescui/button";
import { ArrowRightIcon, InfoOutlineIcon } from '@rescui/icons';
import { TrendingProject } from "@/app/types";
import ProjectCard from "@/app/ui/project-card";
import Container from "@/app/ui/container";
import {
    TRENDING_MIN_HISTORY_WEEKS,
    TRENDING_MIN_NEW_STARS,
    TRENDING_WINDOW_DAYS,
} from "@/app/constants";

import styles from './styles.module.css';

export const HOME_TRENDING_CARDS = 6;
const MIN_CARDS = 3;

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
    /** Up to HOME_TRENDING_CARDS + 1 projects; the extra one only tells whether there are more. */
    projects: TrendingProject[];
}

export default function TrendingView({ projects }: TrendingViewProps) {
    if (projects.length < MIN_CARDS) {
        return null;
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
            <Container mode="wrapper" cardGrid>
                {projects.slice(0, HOME_TRENDING_CARDS).map((entry) => (
                    <ProjectCard key={entry.project.id} featuredProject={entry.project} eventLabel="trending" />
                ))}
            </Container>
        </section>
    );
}
