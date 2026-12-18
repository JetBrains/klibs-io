import { disableAutoSnapshot, takeSnapshot } from '@uiverify/vitest';
import { render } from 'vitest-browser-react';
import { page } from 'vitest/browser';
import { expect, test, vi } from 'vitest';

import { projectSearchResult, trendingProject } from '@/test/fixtures';
import TrendingResults from './index';

vi.mock('@/app/api', () => ({
    getTrending: async () => ({
        signal: 'github_stars',
        day: '2026-12-15',
        projects: [1, 2, 3].map((id) =>
            trendingProject({ project: projectSearchResult({ id, name: `Project ${id}` }) }),
        ),
    }),
}));

test('trending page list', async () => {
    disableAutoSnapshot();
    await page.viewport(1280, 900);

    await render(<TrendingResults />);

    await expect.element(page.getByText('Project 3')).toBeVisible();
    await takeSnapshot('trending page list');
});
