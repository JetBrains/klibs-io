import { fireEvent, render, screen } from '@testing-library/react';
import { ReactNode } from 'react';
import { describe, expect, test, vi } from 'vitest';

import { trendingProject, projectSearchResult } from '@/test/fixtures';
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

describe('TrendingView', () => {
    test('shows each project card under the heading', () => {
        render(<TrendingView projects={entries} />);

        expect(screen.getByRole('heading', { name: 'Trending' })).toBeVisible();
        // The last word sits in its own span with the info icon, so match the whole paragraph.
        expect(screen.getByText((_, el) =>
            el?.tagName === 'P' && el.textContent === 'Trending libraries in the last 14 days by GitHub stars',
        )).toBeVisible();
        [1, 2, 3].forEach((id) => expect(screen.getByTitle(`Project ${id}`)).toBeVisible());
        expect(screen.getByLabelText('How we pick')).toBeVisible();
    });

    test('hides the block when fewer than 3 projects qualify', () => {
        render(<TrendingView projects={entries.slice(0, 2)} />);

        expect(screen.queryByTestId('trending-section')).toBeNull();
    });

    test('labels card clicks as trending', () => {
        render(<TrendingView projects={entries} />);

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
        const { rerender } = render(<TrendingView projects={seven} />);

        expect(screen.getByRole('link', { name: 'See All' })).toHaveAttribute('href', '/trending');
        expect(screen.queryByTitle('Project 7')).toBeNull();

        rerender(<TrendingView projects={seven.slice(0, 6)} />);

        expect(screen.queryByRole('link', { name: 'See All' })).toBeNull();
    });
});
