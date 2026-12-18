import { afterEach, expect, test, vi } from 'vitest';

import { getCurrentUser, searchProjects } from '@/app/api';
import { currentUser } from '@/test/fixtures';

afterEach(() => {
    vi.unstubAllGlobals();
});

test('sends category filters in project search requests', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        void input;
        void init;
        return { json: async () => [] } as Response;
    });
    vi.stubGlobal('fetch', fetchMock);

    await searchProjects({
        page: 2,
        limit: 15,
        markers: ['FEATURED'],
        sort: 'most-dependents',
    });

    expect(fetchMock).toHaveBeenCalledOnce();
    const [url, request] = fetchMock.mock.calls[0];
    expect(String(url)).toContain('/search/projects?page=2&limit=15');
    expect(JSON.parse(String(request?.body))).toEqual({
        sortBy: 'most-dependents',
        tags: [],
        markers: ['FEATURED'],
        targetGroupFilters: [],
    });
});

test.each([
    {status: 200, user: currentUser()},
    {status: 401, user: null},
    {status: 404, user: undefined},
])('reads the current user with the session cookie (status $status)', async ({status, user}) => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify(user), {status}));
    vi.stubGlobal('fetch', fetchMock);

    await expect(getCurrentUser()).resolves.toEqual(user);

    const [url, request] = fetchMock.mock.calls[0];
    expect(String(url)).toContain('/auth/current-user');
    expect(request?.credentials).toBe('include');
});

test.each([403, 429, 500, 503])('reports a retriable current user failure (status %i)', async status => {
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockResolvedValue(new Response(null, {status})));

    await expect(getCurrentUser()).rejects.toThrow();
});
