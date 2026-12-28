import { act, render, screen, waitFor } from '@testing-library/react';
import { ReactNode } from 'react';
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';

import { getTrending } from '@/app/api';
import { ProjectSearchResults, TrendingResponse } from '@/app/types';
import { projectSearchResult, trendingProject, trendingResponse } from '@/test/fixtures';
import TrendingResults, { TRENDING_PAGE_SIZE } from './index';

vi.mock('@/app/api', () => ({
    getTrending: vi.fn(),
}));

vi.mock('@rescui/tooltip', () => ({
    Tooltip: ({ children }: { children: ReactNode }) => <>{children}</>,
}));

vi.mock('@/app/ui/project-card-horizontal', () => ({
    default: ({ project, eventLabel }: { project: ProjectSearchResults; eventLabel?: string }) => (
        <div data-event-label={eventLabel}>{project.name}</div>
    ),
}));

class MockIntersectionObserver {
    static instances: MockIntersectionObserver[] = [];

    constructor(private readonly callback: IntersectionObserverCallback) {
        MockIntersectionObserver.instances.push(this);
    }

    observe() {}

    disconnect() {}

    trigger() {
        this.callback([{ isIntersecting: true } as IntersectionObserverEntry], this as unknown as IntersectionObserver);
    }
}

const response = (fromId: number, count: number): TrendingResponse => ({
    signal: 'github_stars',
    day: '2026-12-15',
    projects: Array.from({ length: count }, (_, i) =>
        trendingProject({ project: projectSearchResult({ id: fromId + i, name: `Project ${fromId + i}` }) }),
    ),
});

describe('TrendingResults', () => {
    beforeEach(() => {
        vi.mocked(getTrending).mockReset();
        MockIntersectionObserver.instances = [];
        vi.stubGlobal('IntersectionObserver', MockIntersectionObserver);
    });

    afterEach(() => {
        vi.unstubAllGlobals();
    });

    test('loads the next 10 projects when the end of the list comes into view', async () => {
        vi.mocked(getTrending)
            .mockResolvedValueOnce(response(1, TRENDING_PAGE_SIZE))
            .mockResolvedValueOnce(response(11, 3));
        render(<TrendingResults />);

        expect(await screen.findByText('Project 10')).toBeVisible();
        expect(getTrending).toHaveBeenLastCalledWith(1, 10);

        await waitFor(() => expect(MockIntersectionObserver.instances.length).toBeGreaterThan(0));
        await act(async () => MockIntersectionObserver.instances.at(-1)!.trigger());

        expect(await screen.findByText('Project 13')).toBeVisible();
        expect(getTrending).toHaveBeenLastCalledWith(2, 10);
        await waitFor(() => expect(screen.queryByAltText('Kodee spinning')).toBeNull());
        expect(getTrending).toHaveBeenCalledTimes(2);
    });

    test('stops after a short page', async () => {
        vi.mocked(getTrending).mockResolvedValueOnce(response(1, 4));
        const instancesBefore = MockIntersectionObserver.instances.length;
        render(<TrendingResults />);

        expect(await screen.findByText('Project 4')).toBeVisible();
        await waitFor(() => expect(screen.queryByAltText('Kodee spinning')).toBeNull());
        expect(MockIntersectionObserver.instances).toHaveLength(instancesBefore);
    });

    test('labels card clicks as trending', async () => {
        vi.mocked(getTrending).mockResolvedValueOnce(response(1, 3));
        render(<TrendingResults />);

        expect(await screen.findByText('Project 1')).toHaveAttribute('data-event-label', 'trending');
    });

    test('says so when nothing is trending', async () => {
        vi.mocked(getTrending).mockResolvedValueOnce(trendingResponse(0));
        render(<TrendingResults />);

        expect(await screen.findByText('Nothing was gaining stars faster than usual')).toBeVisible();
    });

    test('says when the list was last updated when the day is stale', async () => {
        vi.mocked(getTrending).mockResolvedValueOnce(trendingResponse(3, { day: '2026-12-22', stale: true }));
        render(<TrendingResults />);

        expect(await screen.findByText('Last updated on Dec 22. Trending data may be out of date.')).toBeVisible();
        expect(screen.getByText('Project 1')).toBeVisible();
    });

    test('says the data is unavailable when no day was ever published', async () => {
        vi.mocked(getTrending).mockResolvedValueOnce(trendingResponse(0, { day: null }));
        render(<TrendingResults />);

        expect(await screen.findByText('Trending data is temporarily unavailable')).toBeVisible();
    });

    test('says the data is unavailable when the request failed', async () => {
        vi.mocked(getTrending).mockResolvedValueOnce(null);
        render(<TrendingResults />);

        expect(await screen.findByText('Trending data is temporarily unavailable')).toBeVisible();
    });
});
