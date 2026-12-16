import { fireEvent, render, screen } from '@testing-library/react';
import { ReactNode } from 'react';
import { describe, expect, test, vi } from 'vitest';

import { trendingProject, trendingResponse, projectSearchResult } from '@/test/fixtures';
import TrendingView from './index';

const trackEvent = vi.fn();
vi.mock('@rescui/tooltip', () => ({
    Tooltip: ({ children }: { children: ReactNode }) => <>{children}</>,
}));

vi.mock('@rescui/button', () => ({
    Button: ({ children }: { children: ReactNode }) => <span>{children}</span>,
}));

vi.mock('@/app/analytics', () => ({
    trackEvent: (...args: unknown[]) => trackEvent(...args),
    GAEvent: { PROJECT_CARD_CLICK: 'project-card-click' },
}));

const entries = [1, 2, 3].map((id) =>
    trendingProject({ project: projectSearchResult({ id, name: `Project ${id}` }), windowCount: 10 * id, pace: 2.6 }),
);
const day = (projects: typeof entries) => trendingResponse(0, { projects });

describe('TrendingView', () => {
    test('shows each project card under the heading', () => {
        render(<TrendingView response={day(entries)} />);

        expect(screen.getByRole('heading', { name: 'Trending' })).toBeVisible();
        // The last word sits in its own span with the info icon, so match the whole paragraph.
        expect(screen.getByText((_, el) =>
            el?.tagName === 'P' && el.textContent === 'Trending libraries in the last 14 days by GitHub stars',
        )).toBeVisible();
        [1, 2, 3].forEach((id) => expect(screen.getByTitle(`Project ${id}`)).toBeVisible());
        expect(screen.getByLabelText('How we pick')).toBeVisible();
    });

    test('shows the block even when a single project qualifies', () => {
        render(<TrendingView response={day(entries.slice(0, 1))} />);

        expect(screen.getByTitle('Project 1')).toBeVisible();
        expect(screen.queryByTestId('trending-message')).toBeNull();
    });

    test('says nothing is trending when the latest day has no projects', () => {
        render(<TrendingView response={day([])} />);

        expect(screen.getByRole('heading', { name: 'Trending' })).toBeVisible();
        expect(screen.getByText('Nothing was gaining stars faster than usual')).toBeVisible();
    });

    test('says when the list was last updated only when the day is stale', () => {
        const { rerender } = render(<TrendingView response={trendingResponse(0, { projects: entries, day: '2026-12-22', stale: true })} />);

        expect(screen.getByTitle('Project 1')).toBeVisible();
        expect(screen.getByTestId('trending-stale')).toHaveTextContent(
            'Last updated on Dec 22. Trending data may be out of date.',
        );

        rerender(<TrendingView response={day(entries)} />);

        expect(screen.queryByTestId('trending-stale')).toBeNull();
    });

    test('says nothing was trending on a stale empty day, with the date', () => {
        render(<TrendingView response={trendingResponse(0, { day: '2026-12-22', stale: true })} />);

        expect(screen.getByText('Nothing was gaining stars faster than usual')).toBeVisible();
        expect(screen.getByTestId('trending-stale')).toHaveTextContent('Last updated on Dec 22.');
    });

    test('says the data is unavailable when no day was ever published', () => {
        render(<TrendingView response={trendingResponse(0, { day: null })} />);

        expect(screen.getByRole('heading', { name: 'Trending' })).toBeVisible();
        expect(screen.getByText('Trending data is temporarily unavailable')).toBeVisible();
    });

    test('says the data is unavailable when the request failed', () => {
        render(<TrendingView response={null} />);

        expect(screen.getByText('Trending data is temporarily unavailable')).toBeVisible();
    });

    test('labels card clicks as trending', () => {
        render(<TrendingView response={day(entries)} />);

        fireEvent.click(screen.getByTitle('Project 1'));

        expect(trackEvent).toHaveBeenCalledWith('project-card-click', {
            eventCategory: 'Project 1',
            eventLabel: 'trending',
        });
    });

    test('offers See All only when there are more projects than cards', () => {
        const seven = [1, 2, 3, 4, 5, 6, 7].map((id) =>
            trendingProject({ project: projectSearchResult({ id, name: `Project ${id}` }) }),
        );
        const { rerender } = render(<TrendingView response={day(seven)} />);

        expect(screen.getByRole('link', { name: 'See All' })).toHaveAttribute('href', '/trending');
        expect(screen.queryByTitle('Project 7')).toBeNull();

        rerender(<TrendingView response={day(seven.slice(0, 6))} />);

        expect(screen.queryByRole('link', { name: 'See All' })).toBeNull();
    });
});
