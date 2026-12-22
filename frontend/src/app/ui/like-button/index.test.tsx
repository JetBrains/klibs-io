import {ReactNode, useState} from 'react';
import {act, fireEvent, render, screen, waitFor} from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import {afterEach, beforeEach, describe, expect, test, vi} from 'vitest';

import {
    AuthenticationRequiredError, getCurrentUser, getProjectLikeStatus, setProjectLiked, signOut,
} from '@/app/api';
import {currentUser, projectLikeState} from '@/test/fixtures';
import AuthenticationProvider, {useAuthenticationContext} from '@/app/ui/auth-provider';
import ProjectLikesProvider, {useProjectLikesPage} from '@/app/ui/project-likes-provider';
import AuthControl from '@/app/ui/auth-control';
import LikeButton from './index';

vi.mock('@/app/api', () => import('@/test/api'));
vi.mock('@/app/constants', async importOriginal => ({
    ...await importOriginal<typeof import('@/app/constants')>(), AUTH_ENABLED: true,
}));
vi.mock('next/navigation', () => ({
    usePathname: () => window.location.pathname,
    useSearchParams: () => new URLSearchParams(window.location.search),
}));

function buttons(ids = [1], likesCount = 24) {
    return <AuthenticationProvider><ProjectLikesProvider>
        <LikesPage projects={ids.map(id => ({id, likesCount}))}>
            <AuthControl/>
            {ids.map((id, index) => <LikeButton key={`${id}:${index}`} projectId={id} likesCount={likesCount}/>)}
        </LikesPage>
    </ProjectLikesProvider></AuthenticationProvider>;
}

function renderButtons(ids = [1]) {
    return render(buttons(ids));
}

describe('Project likes', () => {
    beforeEach(() => {
        vi.clearAllMocks();
        vi.mocked(signOut).mockReset().mockResolvedValue('signed-out');
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        vi.mocked(getProjectLikeStatus).mockReset().mockImplementation(async ids => ids.map(projectId =>
            projectLikeState({projectId, likesCount: 24, likedByMe: false})));
        vi.mocked(setProjectLiked).mockReset().mockImplementation(async (id, liked) =>
            projectLikeState({projectId: id, likedByMe: liked, likesCount: liked ? 25 : 24}));
        window.history.replaceState(null, '', '/search?q=ktor#results');
    });

    afterEach(() => vi.restoreAllMocks());

    test('loads the initial count and batches personal states for all displayed projects', async () => {
        renderButtons([1, 2]);
        await waitFor(() => expect(screen.getAllByRole('button', {name: 'Like project'})
            .every(button => !button.hasAttribute('disabled'))).toBe(true));
        expect(screen.getAllByText('24')).toHaveLength(2);
        expect(getProjectLikeStatus).toHaveBeenCalledWith([1, 2]);
    });

    test('a shared user action waits for the initial account check', async () => {
        let finish!: (value: ReturnType<typeof currentUser>) => void;
        vi.mocked(getCurrentUser).mockReturnValue(new Promise(resolve => {finish = resolve;}));
        render(<AuthenticationProvider><UserActionProbe/></AuthenticationProvider>);
        await userEvent.click(screen.getByRole('button', {name: 'Run action'}));
        expect(screen.queryByText('Done')).not.toBeInTheDocument();
        await act(async () => finish(currentUser()));
        expect(await screen.findByText('Done')).toBeInTheDocument();
    });

    test('keeps the like highlighted and blocks shared actions while leaving for Hub', async () => {
        vi.mocked(signOut).mockResolvedValue('redirecting');
        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState()]);
        render(<AuthenticationProvider><ProjectLikesProvider>
            <LikesPage projects={[{id: 1, likesCount: 25}]}>
                <LikeButton projectId={1} likesCount={25}/>
                <UserActionProbe/>
            </LikesPage>
        </ProjectLikesProvider></AuthenticationProvider>);
        const like = await screen.findByRole('button', {name: 'Unlike project'});
        await waitFor(() => expect(like).toBeEnabled());
        await userEvent.click(screen.getByRole('button', {name: 'Log out'}));

        expect(like).toHaveAttribute('aria-pressed', 'true');
        expect(like).toHaveTextContent('25');
        await userEvent.click(screen.getByRole('button', {name: 'Run action'}));
        expect(screen.queryByText('Done')).not.toBeInTheDocument();
        await userEvent.click(like);
        await waitFor(() => expect(like).toHaveAttribute('aria-pressed', 'true'));
        expect(like).toHaveTextContent('25');
        expect(setProjectLiked).not.toHaveBeenCalled();
    });

    test('a guest sees a sign-in notification and stays on the current page', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(null);
        renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        expect(await screen.findByRole('alert')).toHaveTextContent('Please sign in to continue.');
        expect(window.location.pathname + window.location.search + window.location.hash)
            .toBe('/search?q=ktor#results');
        expect(setProjectLiked).not.toHaveBeenCalled();
        expect(getProjectLikeStatus).not.toHaveBeenCalled();
        expect(button).toHaveTextContent('24');
    });

    test('displays the exact count without abbreviation', async () => {
        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 2456})]);
        render(buttons([1], 2456));
        expect(await screen.findByRole('button', {name: 'Unlike project'})).toHaveTextContent('2,456');
    });

    test('updates immediately and then uses the server total', async () => {
        let finish!: (value: ReturnType<typeof projectLikeState>) => void;
        vi.mocked(setProjectLiked).mockReturnValue(new Promise(resolve => {finish = resolve;}));
        renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        expect(button).toHaveTextContent('25');
        expect(button).toHaveAttribute('aria-pressed', 'true');
        expect(button).toBeDisabled();
        await act(async () => finish(projectLikeState({likesCount: 27})));
        expect(button).toHaveTextContent('27');
        expect(button).toBeEnabled();
    });

    test('an existing like can be removed', async () => {
        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 24})]);
        renderButtons();
        const button = await screen.findByRole('button', {name: 'Unlike project'});
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveAttribute('aria-pressed', 'false'));
        expect(setProjectLiked).toHaveBeenCalledWith(1, false);
    });

    test('a network error restores the previous count and permits retry', async () => {
        vi.mocked(setProjectLiked).mockRejectedValueOnce(new Error('Network failed'));
        renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveTextContent('24'));
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
        expect(button).toHaveAttribute('aria-pressed', 'false');
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveAttribute('aria-pressed', 'true'));
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });

    test('an expired session shows a sign-in notification and clears the account state', async () => {
        vi.mocked(setProjectLiked).mockRejectedValue(new AuthenticationRequiredError());
        renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        expect(await screen.findByRole('alert')).toHaveTextContent('Please sign in to continue.');
        expect(await screen.findByRole('link', {name: 'Sign in'})).toBeInTheDocument();
        expect(button).toHaveTextContent('24');
    });

    test('duplicate appearances share the saved total and like state', async () => {
        renderButtons([1, 1]);
        const buttons = screen.getAllByRole('button', {name: 'Like project'});
        await waitFor(() => expect(buttons[0]).toBeEnabled());
        await userEvent.click(buttons[0]);
        await waitFor(() => expect(buttons[1]).toHaveTextContent('25'));
        expect(buttons[1]).toHaveAttribute('aria-pressed', 'true');
        expect(getProjectLikeStatus).toHaveBeenCalledWith([1]);
    });

    test('removing a duplicate card preserves the remaining button state', async () => {
        const view = renderButtons([1, 1]);
        const button = screen.getAllByRole('button', {name: 'Like project'})[0];
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(screen.getAllByRole('button', {name: 'Unlike project'})).toHaveLength(2));

        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState()]);
        view.rerender(buttons([1]));

        const remaining = await screen.findByRole('button', {name: 'Unlike project'});
        await waitFor(() => expect(remaining).toBeEnabled());
        expect(remaining).toHaveTextContent('25');
        expect(remaining).toBeEnabled();
        await userEvent.click(remaining);
        await waitFor(() => expect(remaining).toHaveAttribute('aria-pressed', 'false'));
        expect(remaining).toHaveTextContent('24');
    });

    test('remounting the last card shows its page count until fresh status arrives', async () => {
        const view = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveTextContent('25'));
        view.rerender(buttons([]));
        let finish!: (value: ReturnType<typeof projectLikeState>[]) => void;
        vi.mocked(getProjectLikeStatus).mockReturnValue(new Promise(resolve => {finish = resolve;}));

        view.rerender(buttons([1], 24));

        const returned = screen.getByRole('button', {name: 'Like project'});
        expect(returned).toHaveTextContent('24');
        expect(returned).toBeDisabled();
        await act(async () => finish([projectLikeState({likesCount: 30, likedByMe: false})]));
        await waitFor(() => expect(returned).toBeEnabled());
        expect(returned).toHaveTextContent('30');
    });

    test('replacing the last card on the same page reloads its personal state', async () => {
        const view = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveTextContent('25'));
        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState()]);

        view.rerender(<AuthenticationProvider><ProjectLikesProvider>
            <LikesPage projects={[{id: 1, likesCount: 24}]}>
                <AuthControl/>
                <LikeButton key="replacement" projectId={1} likesCount={24}/>
            </LikesPage>
        </ProjectLikesProvider></AuthenticationProvider>);

        expect(await screen.findByRole('button', {name: 'Unlike project'})).toHaveTextContent('25');
    });

    test('personal likes recover after a temporary network failure', async () => {
        vi.mocked(getProjectLikeStatus).mockRejectedValueOnce(new Error('Network failed'));
        await act(async () => { renderButtons(); });
        const button = screen.getByRole('button', {name: 'Like project'});
        expect(button).toBeDisabled();
        expect(button).not.toHaveAttribute('title');
        fireEvent(window, new Event('online'));
        await waitFor(() => expect(button).toBeEnabled());
        expect(button).not.toHaveAttribute('title');
    });

    test('fresh server totals replace a saved mutation without remounting the provider', async () => {
        const view = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveTextContent('25'));

        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 30})]);
        view.rerender(buttons([1], 30));
        await waitFor(() => expect(button).toHaveTextContent('30'));
        expect(button).toHaveAttribute('aria-pressed', 'true');

        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 24})]);
        view.rerender(buttons([1], 24));
        await waitFor(() => expect(button).toHaveTextContent('24'));
    });

    test('navigation replaces the temporary count even when the new server total equals the old baseline', async () => {
        const view = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveTextContent('25'));

        window.history.replaceState(null, '', '/project/arrow-kt/arrow');
        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 24})]);
        view.rerender(buttons([1], 24));
        await waitFor(() => expect(button).toHaveTextContent('24'));
    });

    test('a fresh server total updates duplicate appearances of the same project', async () => {
        const view = renderButtons([1, 1]);
        const button = screen.getAllByRole('button', {name: 'Like project'})[0];
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(screen.getAllByText('25')).toHaveLength(2));

        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 30})]);
        view.rerender(buttons([1, 1], 30));
        await waitFor(() => expect(screen.getAllByText('30')).toHaveLength(2));
    });

    test('a late mutation response cannot replace a newer server total', async () => {
        let finish!: (value: ReturnType<typeof projectLikeState>) => void;
        vi.mocked(setProjectLiked).mockReturnValue(new Promise(resolve => {finish = resolve;}));
        const view = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);

        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 30})]);
        view.rerender(buttons([1], 30));
        await act(async () => finish(projectLikeState({likesCount: 25})));
        await waitFor(() => expect(button).toBeEnabled());
        expect(button).toHaveTextContent('30');
        expect(button).toHaveAttribute('aria-pressed', 'true');
    });

    test('navigation during a write synchronizes after that write completes', async () => {
        let committed = false;
        let finish!: (value: ReturnType<typeof projectLikeState>) => void;
        vi.mocked(getProjectLikeStatus).mockImplementation(async () => [projectLikeState({
            likesCount: committed ? 25 : 24, likedByMe: committed,
        })]);
        vi.mocked(setProjectLiked).mockReturnValue(new Promise(resolve => {finish = resolve;}));
        const view = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        window.history.replaceState(null, '', '/project/arrow-kt/arrow');
        view.rerender(buttons([1], 24));

        await act(async () => {
            committed = true;
            finish(projectLikeState());
        });
        await waitFor(() => expect(button).toBeEnabled());
        expect(button).toHaveTextContent('25');
        expect(button).toHaveAttribute('aria-pressed', 'true');
        expect(getProjectLikeStatus).toHaveBeenCalledTimes(2);
    });

    test('a fresh status replaces the saved like and determines the next action', async () => {
        renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveAttribute('aria-pressed', 'true'));

        vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
        fireEvent(document, new Event('visibilitychange'));
        await waitFor(() => expect(button).toHaveAttribute('aria-pressed', 'false'));
        await waitFor(() => expect(button).toBeEnabled());
        expect(button).toHaveTextContent('24');
        await userEvent.click(button);
        expect(setProjectLiked).toHaveBeenLastCalledWith(1, true);
    });

    test('returning to a previously visited page reads its current state again', async () => {
        const view = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        await waitFor(() => expect(button).toHaveTextContent('25'));

        window.history.replaceState(null, '', '/faq');
        view.rerender(buttons([]));
        window.history.replaceState(null, '', '/search?q=ktor#results');
        view.rerender(buttons([1], 24));
        const returned = await screen.findByRole('button', {name: 'Like project'});
        await waitFor(() => expect(returned).toBeEnabled());
        expect(returned).toHaveTextContent('24');
        expect(returned).toHaveAttribute('aria-pressed', 'false');
    });

    test('remounting loads the saved server count and state', async () => {
        const first = renderButtons();
        const button = screen.getByRole('button', {name: 'Like project'});
        await waitFor(() => expect(button).toBeEnabled());
        await userEvent.click(button);
        first.unmount();
        vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState()]);
        render(buttons([1], 25));
        expect(await screen.findByRole('button', {name: 'Unlike project'})).toHaveTextContent('25');
    });

    describe('loading more results', () => {
        const firstPage = [{id: 1, likesCount: 24}];
        const bothPages = [...firstPage, {id: 2, likesCount: 7}];

        function results(projects: typeof firstPage) {
            return <AuthenticationProvider><ProjectLikesProvider>
                <LikesPage projects={projects}>
                    {projects.map(({id, likesCount}) => <LikeButton key={id} projectId={id} likesCount={likesCount}/>)}
                </LikesPage>
            </ProjectLikesProvider></AuthenticationProvider>;
        }

        async function renderFirstPageAndLike() {
            const view = render(results(firstPage));
            const button = screen.getByRole('button');
            await waitFor(() => expect(button).toBeEnabled());
            await userEvent.click(button);
            await waitFor(() => expect(button).toHaveTextContent('25'));
            return {view, button};
        }

        test('keeps the loaded likes and requests only the added projects', async () => {
            const {view, button} = await renderFirstPageAndLike();
            let finish!: (value: ReturnType<typeof projectLikeState>[]) => void;
            vi.mocked(getProjectLikeStatus).mockReturnValue(new Promise(resolve => {finish = resolve;}));

            view.rerender(results(bothPages));

            expect(button).toHaveAttribute('aria-pressed', 'true');
            expect(button).toHaveTextContent('25');
            expect(getProjectLikeStatus).toHaveBeenLastCalledWith([2]);
            await act(async () => finish([projectLikeState({projectId: 2, likesCount: 8})]));
            const added = screen.getAllByRole('button')[1];
            await waitFor(() => expect(added).toBeEnabled());
            expect(added).toHaveAttribute('aria-pressed', 'true');
            expect(added).toHaveTextContent('8');
            expect(button).toHaveAttribute('aria-pressed', 'true');
            expect(button).toHaveTextContent('25');
        });

        test('returning to the tab meanwhile refreshes every project', async () => {
            const {view, button} = await renderFirstPageAndLike();
            vi.mocked(getProjectLikeStatus).mockReturnValueOnce(new Promise(() => {}))
                .mockResolvedValue([
                    projectLikeState({projectId: 1, likesCount: 30, likedByMe: false}),
                    projectLikeState({projectId: 2, likesCount: 8}),
                ]);
            view.rerender(results(bothPages));

            fireEvent(window, new Event('online'));

            await waitFor(() => expect(button).toHaveTextContent('30'));
            expect(getProjectLikeStatus).toHaveBeenLastCalledWith([1, 2]);
            expect(button).toHaveAttribute('aria-pressed', 'false');
        });
    });
});

function UserActionProbe() {
    const {runAuthenticatedAction, logout} = useAuthenticationContext();
    const [done, setDone] = useState(false);
    return <>
        <button onClick={() => runAuthenticatedAction(async () => setDone(true))}>
            {done ? 'Done' : 'Run action'}
        </button>
        <button onClick={logout}>Log out</button>
    </>;
}

function LikesPage({projects, children}: {
    projects: {id: number; likesCount: number}[];
    children: ReactNode;
}) {
    useProjectLikesPage(projects);
    return children;
}
