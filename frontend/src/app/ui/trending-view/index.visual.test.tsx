import { disableAutoSnapshot, takeSnapshot } from '@uiverify/vitest';
import { render } from 'vitest-browser-react';
import { page } from 'vitest/browser';
import { test } from 'vitest';

import { projectSearchResult, trendingProject } from '@/test/fixtures';
import TrendingView from './index';

test('trending block above the categories', async () => {
    disableAutoSnapshot();
    await page.viewport(1280, 900);

    await render(
        <TrendingView
            projects={[1, 2, 3].map((id) =>
                trendingProject({
                    project: projectSearchResult({ id, name: `Project ${id}` }),
                    windowCount: 20 * id,
                    pace: 1.5 + id,
                }),
            )}
        />,
    );

    await takeSnapshot('trending block');
});
