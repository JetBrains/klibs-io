import { disableAutoSnapshot, takeSnapshot } from '@uiverify/vitest';
import { render } from 'vitest-browser-react';
import { page } from 'vitest/browser';
import { beforeEach, test } from 'vitest';

import { projectSearchResult, trendingProject, trendingResponse } from '@/test/fixtures';
import TrendingView from './index';

beforeEach(async () => {
    disableAutoSnapshot();
    await page.viewport(1280, 900);
});

test('trending block above the categories', async () => {
    await render(
        <TrendingView
            response={trendingResponse(0, {
                projects: [1, 2, 3].map((id) =>
                    trendingProject({
                        project: projectSearchResult({ id, name: `Project ${id}` }),
                        windowCount: 20 * id,
                        pace: 1.5 + id,
                    }),
                ),
            })}
        />,
    );

    await takeSnapshot('trending block');
});

test('trending block with a single project', async () => {
    await render(<TrendingView response={trendingResponse(1)} />);

    await takeSnapshot('trending block single project');
});

test('trending block when nothing is trending', async () => {
    await render(<TrendingView response={trendingResponse(0)} />);

    await takeSnapshot('trending block empty');
});

test('trending block when the day is stale', async () => {
    await render(<TrendingView response={trendingResponse(3, { day: '2026-12-22', stale: true })} />);

    await takeSnapshot('trending block stale');
});

test('trending block when the day is stale and empty', async () => {
    await render(<TrendingView response={trendingResponse(0, { day: '2026-12-22', stale: true })} />);

    await takeSnapshot('trending block stale empty');
});

test('trending block when the data is unavailable', async () => {
    await render(<TrendingView response={null} />);

    await takeSnapshot('trending block unavailable');
});
