"use client"

import React, { useCallback, useEffect, useRef, useState } from "react";
import Image from "next/image";
import { textCn } from "@rescui/typography";
import { getTrending } from "@/app/api";
import { TrendingProject } from "@/app/types";
import Container from "@/app/ui/container";
import ProjectCardHorizontal from "@/app/ui/project-card-horizontal";
import KodeeSpinner from "@/app/ui/kodee-spinner";
import {
    TRENDING_EMPTY_TEXT,
    TRENDING_UNAVAILABLE_TEXT,
    TrendingSubtitle,
    isTrendingUnavailable,
    trendingStaleDay,
} from "@/app/ui/trending-view";
import KodeeSad from "@/app/img/kodee/kodee-sad.png";

export const TRENDING_PAGE_SIZE = 10;

/** Every trending project of the latest day, loaded TRENDING_PAGE_SIZE at a time as the list scrolls. */
export default function TrendingResults() {
    const [projects, setProjects] = useState<TrendingProject[]>([]);
    const [loading, setLoading] = useState(true);
    const [hasMore, setHasMore] = useState(false);
    const [unavailable, setUnavailable] = useState(false);
    const [staleDay, setStaleDay] = useState<string | null>(null);
    const nextPage = useRef(1);
    // Effects run twice in development; one request per page at a time keeps pages from repeating.
    const inFlight = useRef(false);
    const loadMoreRef = useRef<HTMLDivElement | null>(null);

    const loadNextPage = useCallback(async () => {
        if (inFlight.current) return;
        inFlight.current = true;
        const page = nextPage.current;
        const response = await getTrending(page, TRENDING_PAGE_SIZE);
        const results = response?.projects ?? [];
        // Only the first page decides; a failed later page just ends the list.
        if (page === 1) {
            setUnavailable(isTrendingUnavailable(response));
            setStaleDay(trendingStaleDay(response));
        }
        nextPage.current = page + 1;
        inFlight.current = false;
        setProjects(prev => [...prev, ...results]);
        setHasMore(results.length === TRENDING_PAGE_SIZE);
        setLoading(false);
    }, []);

    useEffect(() => {
        loadNextPage();
    }, [loadNextPage]);

    useEffect(() => {
        const refElement = loadMoreRef.current;
        if (!refElement || !hasMore || loading) return;

        const observer = new IntersectionObserver((entries) => {
            if (entries[0].isIntersecting) {
                observer.disconnect();
                setLoading(true);
                loadNextPage();
            }
        }, { threshold: 1.0 });
        observer.observe(refElement);

        return () => observer.disconnect();
    }, [hasMore, loading, loadNextPage]);

    return (
        <>
            <div style={{ margin: '24px 0' }}>
                <h1 className={textCn("rs-h1")} style={{ margin: 0 }}>Trending</h1>
                <TrendingSubtitle staleDay={staleDay} />
            </div>

            {projects.length > 0 ? (
                <Container mode="wrapper" cardColumn>
                    {projects.map((entry) => (
                        <ProjectCardHorizontal key={entry.project.id} project={entry.project} eventLabel="trending" />
                    ))}
                    <div ref={loadMoreRef}></div>
                </Container>
            ) : !loading && (
                <div className="row w-100 justify-content-center text-center py-5">
                    <div className="col-md-2 col-6">
                        <Image src={KodeeSad} alt={"Sad Kodee"} className="rounded img-fluid" />
                    </div>
                    <div className="col-auto align-content-center order-md-last order-first pb-md-0 pb-5">
                        <h4>{unavailable ? TRENDING_UNAVAILABLE_TEXT : TRENDING_EMPTY_TEXT}</h4>
                    </div>
                </div>
            )}

            {loading && (
                <div className="row w-100 justify-content-center py-5">
                    <div className="col-md-1 col-3">
                        <KodeeSpinner />
                    </div>
                </div>
            )}
        </>
    );
}
