import { disableAutoSnapshot, takeSnapshot } from '@uiverify/vitest';
import { render } from 'vitest-browser-react';
import { page } from 'vitest/browser';
import { beforeEach, expect, test, vi } from 'vitest';

import { getTrending } from '@/app/api';
import { trendingResponse } from '@/test/fixtures';
import TrendingResults from './index';

vi.mock('@/app/api', () => ({
    getTrending: vi.fn(),
}));

beforeEach(async () => {
    disableAutoSnapshot();
    await page.viewport(1280, 900);
});

test('trending page list', async () => {
    vi.mocked(getTrending).mockResolvedValue(trendingResponse(3));
    await render(<TrendingResults />);

    await expect.element(page.getByText('Project 3')).toBeVisible();
    await takeSnapshot('trending page list');
});

test('trending page when nothing is trending', async () => {
    vi.mocked(getTrending).mockResolvedValue(trendingResponse(0));
    await render(<TrendingResults />);

    await expect.element(page.getByText('Nothing was gaining stars faster than usual')).toBeVisible();
    await takeSnapshot('trending page empty');
});

test('trending page when the day is stale', async () => {
    vi.mocked(getTrending).mockResolvedValue(trendingResponse(3, { day: '2026-12-22', stale: true }));
    await render(<TrendingResults />);

    await expect.element(page.getByText('Last updated on Dec 22. Trending data may be out of date.')).toBeVisible();
    await takeSnapshot('trending page stale');
});

test('trending page when the data is unavailable', async () => {
    vi.mocked(getTrending).mockResolvedValue(null);
    await render(<TrendingResults />);

    await expect.element(page.getByText('Trending data is temporarily unavailable')).toBeVisible();
    await takeSnapshot('trending page unavailable');
});
