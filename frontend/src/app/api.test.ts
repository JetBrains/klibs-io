import { afterEach, expect, test, vi } from 'vitest';

import { getCurrentUser, searchProjects } from '@/app/api';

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
    [200, { userId: 'user-id', displayName: 'Jane Doe' }],
    [401, null],
])('reads the current user with the session cookie (status %i)', async (status, expected) => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        void input;
        void init;
        return { ok: status === 200, status, json: async () => expected } as Response;
    });
    vi.stubGlobal('fetch', fetchMock);

    await expect(getCurrentUser()).resolves.toEqual(expected);

    const [url, request] = fetchMock.mock.calls[0];
    expect(String(url)).toContain('/auth/current-user');
    expect(request?.credentials).toBe('include');
});

test('fails the current user request when auth is disabled on the backend', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: false, status: 404 }) as Response));

    await expect(getCurrentUser()).rejects.toThrow();
});
