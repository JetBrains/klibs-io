import { afterEach, expect, test, vi } from 'vitest';

import {
    AuthenticationRequiredError, getCurrentUser, getProjectLikeStatus, searchProjects, setProjectLiked, signOut,
} from '@/app/api';
import { currentUser, projectLikeState } from '@/test/fixtures';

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

test.each([true, false])('saves like state with the session cookie (liked=%s)', async liked => {
    const result = {projectId: 1, likesCount: liked ? 25 : 24, likedByMe: liked};
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify(result)));
    vi.stubGlobal('fetch', fetchMock);
    await expect(setProjectLiked(1, liked)).resolves.toEqual(result);
    const [url, options] = fetchMock.mock.calls[0];
    expect(String(url)).toContain('/user/project-likes');
    expect(options).toMatchObject({method: liked ? 'PUT' : 'DELETE', credentials: 'include', cache: 'no-store'});
    expect(JSON.parse(String(options?.body))).toEqual({projectId: 1});
});

test('loads the personal states in one bounded request', async () => {
    const projects = [projectLikeState(), projectLikeState({projectId: 2, likesCount: 0, likedByMe: false})];
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify({projects})));
    vi.stubGlobal('fetch', fetchMock);
    await expect(getProjectLikeStatus([1, 2])).resolves.toEqual(projects);
    expect(JSON.parse(String(fetchMock.mock.calls[0][1]?.body))).toEqual({projectIds: [1, 2]});
});

test('an expired action session is distinguished from a network or server error', async () => {
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockResolvedValue(new Response(null, {status: 401})));
    await expect(setProjectLiked(1, true)).rejects.toBeInstanceOf(AuthenticationRequiredError);
});

test.each([204, 403, 500])('navigates to provider logout only after local sign-out succeeds (status %i)', async status => {
    const logoutUrl = 'https://hub.example/hub/api/rest/oauth2/logout?client_id=klibs-io';
    let browserUrl = 'https://klibs.example/';
    vi.stubGlobal('window', {location: {assign: (url: string) => { browserUrl = url; }}});
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockResolvedValue(new Response(null, {
        status,
        headers: {Location: logoutUrl},
    })));

    await expect(signOut()).resolves.toBe(status === 204 ? 'redirecting' : 'failed');
    expect(browserUrl).toBe(status === 204 ? logoutUrl : 'https://klibs.example/');
});

test('completes local sign-out when the response has no provider redirect', async () => {
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockResolvedValue(new Response(null, {status: 204})));

    await expect(signOut()).resolves.toBe('signed-out');
});
