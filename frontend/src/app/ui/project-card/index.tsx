import Link from "next/link";
import { Fragment } from "react";
import cn from 'classnames';
import { isFeaturedProject, isGrantWinner, kFormatter } from "@/app/types";
import { getProjectLink, getTargetGroupNames, ProjectSearchResults } from "@/app/types";
import { cardCn } from '@rescui/card';
import { textCn } from '@rescui/typography';
import { StarIcon, ReadIcon, WinIcon, RocketIcon } from '@rescui/icons';
import PlatformTag from "@/app/ui/platform-tag";
import CompareToggle from "@/app/ui/compare-toggle";
import SearchTextWrap from "@/app/ui/search-text-wrap";

import styles from './styles.module.css';
import { trackEvent, GAEvent } from "@/app/analytics";
import { ANDROIDX_OWNER_LOGIN, JETBRAINS_KOTLIN_OWNER_LOGINS } from "@/app/constants";

interface ProjectCardProps {
	featuredProject?: ProjectSearchResults;
	className?: string;
	search?: string;
	/** Where the card is shown, for the click event. */
	eventLabel?: "trending" | "category";
}

export default function ProjectCard({ featuredProject, className, search, eventLabel }: ProjectCardProps) {
	const projectLink = featuredProject ? getProjectLink(featuredProject) : null;
	const isJetBrainsKotlinOwner = JETBRAINS_KOTLIN_OWNER_LOGINS.some(ownerLogin => ownerLogin === featuredProject?.ownerLogin);
	const affiliation = isJetBrainsKotlinOwner
		? {
			type: 'jetbrains-kotlin' as const,
		}
		: featuredProject?.ownerLogin === ANDROIDX_OWNER_LOGIN
			? {
				type: 'androidx' as const,
			}
			: null;

	const hasTags = featuredProject && featuredProject.tags && featuredProject.tags.length > 0;
	const tagsContent = featuredProject && featuredProject.tags && featuredProject.tags.map((tag, i) => <Fragment key={tag}>
		{i !== 0 ? ', ' : null}
		<SearchTextWrap search={search}>{`#${tag}`}</SearchTextWrap>
	</Fragment>);

	const showGrantWinner = featuredProject && isGrantWinner(featuredProject);
	const showFeaturedProject = featuredProject && isFeaturedProject(featuredProject);

	const targetGroups = featuredProject?.targetGroups ? getTargetGroupNames(featuredProject.targetGroups) : [];

	return (
		// Solution for <Link> href error: https://stackoverflow.com/questions/66821351/nextjs-error-message-failed-prop-type-the-prop-href-expects-a-string-or-o
		<Link
			className={cn(cardCn({
				isClickable: true, paddings: 16, disableBorder: true
			}), styles.card, className, {
				[styles.featuredProject]: showFeaturedProject,
				[styles.grantProject]: showGrantWinner,
				[styles.jetbrainsProject]: affiliation?.type === 'jetbrains-kotlin' && !showGrantWinner && !showFeaturedProject,
				[styles.androidxProject]: affiliation?.type === 'androidx' && !showGrantWinner && !showFeaturedProject,
			})}
			data-project-affiliation={affiliation?.type}
			href={String(projectLink)}
			title={featuredProject && featuredProject.name}
			onClick={() => trackEvent(GAEvent.PROJECT_CARD_CLICK, {
				eventCategory: `${featuredProject?.name}`,
				...(eventLabel ? { eventLabel } : {}),
			})}
		>
			{featuredProject &&
				<>

					{/*Card content*/}

					<div className={styles.bodyWrapper}>
						{/*Heading row*/}
						<div className={styles.headingWrapper}>

							{/*Title & author*/}
							<div className={styles.headingLeftSideWrapper}>

								{/*Title*/}
								<h4 className={cn(textCn('rs-h4'), styles.title)}>
									<SearchTextWrap search={search}>{featuredProject.name}</SearchTextWrap>
								</h4>

								{/*Author */}
								<div className={styles.headingAuthorWrapper}>
									<p className={cn(textCn('rs-text-3', { hardness: 'hard' }), styles.authorLabel)}>
										by {featuredProject.ownerLogin}
									</p>

									{(showGrantWinner || showFeaturedProject) &&
										<div className={styles.featuredIconWrapper}>
											{showGrantWinner &&
												<div className={styles.featuredWrapper}>
													<WinIcon size={'m'} className={styles.featuredIcon} />
													<span className={cn(textCn('rs-h5'), styles.featuredTitle)}>Kotlin grant winner</span>
												</div>
											}

											{showFeaturedProject && !showGrantWinner &&
												<div className={styles.featuredWrapper}>
													<RocketIcon size={'m'} className={styles.featuredIcon} />
													<span className={cn(textCn('rs-h5'), styles.featuredTitle)}>Featured</span>
												</div>
											}
										</div>
									}
								</div>
							</div>

							{/*GH stars*/}
							<div className={styles.headingRightSideWrapper}>

								<StarIcon size={'s'} />

								{/*GH star value*/}
								<p className={cn(textCn('rs-text-1', { hardness: 'hard' }))}>
									{kFormatter(featuredProject.scmStars)}
								</p>
							</div>
						</div>

						{/*Description*/}
						<p className={cn(textCn('rs-text-3', { hardness: 'hard' }), styles.cardDescription)}>
							<SearchTextWrap search={search}>{featuredProject.description}</SearchTextWrap>
						</p>

						{/*Tags*/}
						{hasTags && <p className={cn(textCn('rs-text-3'), styles.tagsRow)}
							title={'#' + featuredProject.tags?.join(', #')}>
							{tagsContent}
						</p>}
					</div>

					{/*Footer section*/}
					<div className={styles.footerWrapper}>

						{/*Target groups*/}
						<div className={styles.footerPlatforms}>
							{targetGroups.map(group => (
								<PlatformTag key={group}>
									{group}
								</PlatformTag>
							))}
						</div>

						{/*License*/}
						<div className={styles.footerRow}>
							<ReadIcon size={'m'} className={styles.licenseIcon} />
							<p className={cn(textCn('rs-text-3'))}>
								{featuredProject.licenseName || 'Unknown license'}
							</p>
							<div className={styles.compareToggle}>
								<CompareToggle
									ownerLogin={featuredProject.ownerLogin}
									name={featuredProject.name}
								/>
							</div>
						</div>
					</div>
				</>
			}
		</Link>
	);
}
