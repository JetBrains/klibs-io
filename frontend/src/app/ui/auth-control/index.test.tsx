import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import {renderToString} from 'react-dom/server';
import { afterEach, beforeAll, beforeEach, describe, expect, test, vi } from 'vitest';

import { getCurrentUser, signOut } from '@/app/api';
import { currentUser } from '@/test/fixtures';

import AuthControl from './index';
import AuthenticationProvider from '@/app/ui/auth-provider';

vi.mock('@/app/constants', async importOriginal => ({
    ...await importOriginal<typeof import('@/app/constants')>(), AUTH_ENABLED: true,
}));
vi.mock('@/app/api', () => import('@/test/api'));
vi.mock('next/navigation', () => ({
    usePathname: () => window.location.pathname,
    useSearchParams: () => new URLSearchParams(window.location.search),
}));

const signInUrl = (returnTo: string) =>
    `https://api.klibs.test/auth/hub/sign-in?returnTo=${encodeURIComponent(returnTo)}`;

describe('AuthControl', () => {
    beforeAll(() => {
        // jsdom has no Web Animations API; the dropdown uses it to wait for CSS transitions.
        Object.defineProperty(Element.prototype, 'getAnimations', {configurable: true, value: () => []});
    });
    beforeEach(() => {
        window.history.replaceState(null, '', '/search?q=ktor');
        vi.mocked(getCurrentUser).mockReset().mockResolvedValue(null);
        vi.mocked(signOut).mockReset().mockResolvedValue('signed-out');
        vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
    });
    afterEach(() => vi.restoreAllMocks());

    test('includes the neutral account icon in the initial server HTML', () => {
        const html = renderToString(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        expect(html).toContain('aria-label="Loading account"');
        expect(html).toContain('<svg');
    });

    test.each([
        {account: 'guest', user: null},
        {account: 'signed-in user', user: currentUser()},
    ])('shows a neutral inactive icon until the session check finishes for a $account', async ({user}) => {
        let finish!: (user: ReturnType<typeof currentUser> | null) => void;
        vi.mocked(getCurrentUser).mockReturnValue(new Promise(resolve => {finish = resolve;}));
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        expect(screen.getByRole('img', {name: 'Loading account'})).toBeVisible();
        expect(screen.queryByRole('link', {name: 'Sign in'})).not.toBeInTheDocument();
        expect(screen.queryByRole('button', {name: 'Account menu'})).not.toBeInTheDocument();

        await act(async () => finish(user));

        expect(screen.queryByRole('img', {name: 'Loading account'})).not.toBeInTheDocument();
        expect(user ? screen.getByRole('button', {name: 'Account menu'}) :
            screen.getByRole('link', {name: 'Sign in'})).toBeInTheDocument();
    });

    test('offers sign-in that returns to the current page', async () => {
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        const link = await screen.findByRole('link', { name: 'Sign in' });
        link.addEventListener('click', event => event.preventDefault());
        await userEvent.click(link);

        expect(link).toHaveAttribute('href', signInUrl('/search?q=ktor'));
    });

    test('updates the sign-in link when only the query changes, without clicking it', async () => {
        const {rerender} = render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const link = await screen.findByRole('link', {name: 'Sign in'});

        window.history.replaceState(null, '', '/search?q=koin#results');
        rerender(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await waitFor(() => expect(link).toHaveAttribute('href', signInUrl('/search?q=koin#results')));
    });

    test('waits for the account check before offering sign-in', async () => {
        let finishLoading!: (user: null) => void;
        vi.mocked(getCurrentUser).mockReturnValue(new Promise(resolve => { finishLoading = resolve; }));
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        expect(screen.queryByRole('link', {name: 'Sign in'})).not.toBeInTheDocument();

        finishLoading(null);
        expect(await screen.findByRole('link', {name: 'Sign in'})).toBeInTheDocument();
    });

    test('signs out a signed-in user', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await userEvent.click(await screen.findByRole('button', { name: 'Account menu' }));
        await userEvent.click(screen.getByRole('menuitem', { name: 'Log out' }));

        expect(await screen.findByRole('link', { name: 'Sign in' })).toBeInTheDocument();
        expect(screen.queryByText('Jane Doe')).not.toBeInTheDocument();
    });

    test('shows the display name of a signed-in user', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser({ displayName: 'Jane Doe' }));
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await userEvent.click(await screen.findByRole('button', { name: 'Account menu' }));

        expect(screen.getByText('Jane Doe')).toBeInTheDocument();
        expect(screen.getByText('jane@example.com')).toBeInTheDocument();
    });

    test('signs in a user without a display name', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser({ displayName: null }));
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await userEvent.click(await screen.findByRole('button', { name: 'Account menu' }));

        expect(screen.getByRole('menuitem', { name: 'Log out' })).toBeInTheDocument();
        expect(screen.getByText('Your account')).toBeInTheDocument();
        expect(screen.queryByText('Jane Doe')).not.toBeInTheDocument();
    });

    test('keeps the user signed in when sign-out fails', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        vi.mocked(signOut).mockResolvedValue('failed');
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await userEvent.click(await screen.findByRole('button', { name: 'Account menu' }));
        await userEvent.click(screen.getByRole('menuitem', { name: 'Log out' }));

        expect(await screen.findByRole('alert')).toHaveTextContent('Sign-out failed. Please try again.');
        expect(screen.getByRole('menuitem', { name: 'Log out' })).toBeInTheDocument();
    });

    test('disables sign-out until the request finishes', async () => {
        let finishSignOut!: (result: Awaited<ReturnType<typeof signOut>>) => void;
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        vi.mocked(signOut).mockReturnValue(new Promise(resolve => { finishSignOut = resolve; }));
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        await userEvent.click(await screen.findByRole('button', {name: 'Account menu'}));

        await userEvent.click(screen.getByRole('menuitem', {name: 'Log out'}));

        expect(screen.getByRole('menuitem', {name: 'Log out'})).toHaveAttribute('aria-disabled', 'true');
        finishSignOut('signed-out');
        expect(await screen.findByRole('link', {name: 'Sign in'})).toBeInTheDocument();
    });

    test('keeps the account visible and sign-out disabled while leaving for Hub', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        vi.mocked(signOut).mockResolvedValue('redirecting');
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        await userEvent.click(await screen.findByRole('button', {name: 'Account menu'}));

        await userEvent.click(screen.getByRole('menuitem', {name: 'Log out'}));

        expect(screen.getByRole('button', {name: 'Account menu'})).toBeInTheDocument();
        expect(screen.queryByRole('link', {name: 'Sign in'})).not.toBeInTheDocument();
        expect(screen.getByRole('menuitem', {name: 'Log out'})).toHaveAttribute('aria-disabled', 'true');
    });

    test('checks the session again when Back restores the page left for Hub', async () => {
        vi.mocked(getCurrentUser).mockResolvedValueOnce(currentUser()).mockResolvedValue(null);
        vi.mocked(signOut).mockResolvedValue('redirecting');
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        await userEvent.click(await screen.findByRole('button', {name: 'Account menu'}));
        await userEvent.click(screen.getByRole('menuitem', {name: 'Log out'}));

        fireEvent(window, new PageTransitionEvent('pageshow', {persisted: true}));

        expect(await screen.findByRole('link', {name: 'Sign in'})).toBeInTheDocument();
        expect(screen.queryByRole('button', {name: 'Account menu'})).not.toBeInTheDocument();
    });

    test('stays hidden when auth is disabled on the backend', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(undefined);
        const {container} = render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await waitFor(() => expect(container).toBeEmptyDOMElement());

        expect(screen.queryByRole('link', { name: 'Sign in' })).not.toBeInTheDocument();
        expect(screen.queryByRole('button', { name: 'Account menu' })).not.toBeInTheDocument();

        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        await act(async () => {
            window.dispatchEvent(new Event('online'));
            document.dispatchEvent(new Event('visibilitychange'));
        });

        expect(container).toBeEmptyDOMElement();
    });

    test.each([
        {event: 'online', error: new TypeError('Network error')},
        {event: 'visibilitychange', error: new Error('Current user request failed with 503')},
    ])(
        'recovers from an account failure on $event without remounting', async ({event, error}) => {
            vi.mocked(getCurrentUser).mockRejectedValueOnce(error).mockResolvedValue(currentUser());
            render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
            await screen.findByRole('img', {name: 'Account unavailable'});

            fireEvent(event === 'online' ? window : document, new Event(event));
            await userEvent.click(await screen.findByRole('button', {name: 'Account menu'}));

            expect(screen.getByText('Jane Doe')).toBeInTheDocument();
            expect(screen.queryByRole('img', {name: 'Account unavailable'})).not.toBeInTheDocument();
        },
    );

    test('waits until the tab becomes visible before retrying a failed account check', async () => {
        vi.mocked(getCurrentUser).mockRejectedValueOnce(new TypeError('Network error')).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        await screen.findByRole('img', {name: 'Account unavailable'});

        vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
        await act(async () => { document.dispatchEvent(new Event('visibilitychange')); });
        expect(screen.getByRole('img', {name: 'Account unavailable'})).toBeInTheDocument();

        vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
        fireEvent(document, new Event('visibilitychange'));
        expect(await screen.findByRole('button', {name: 'Account menu'})).toBeInTheDocument();
    });

    test('can recover on a later event when the first automatic retry also fails', async () => {
        vi.mocked(getCurrentUser)
            .mockRejectedValueOnce(new TypeError('Network error'))
            .mockRejectedValueOnce(new Error('Current user request failed with 503'))
            .mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        await screen.findByRole('img', {name: 'Account unavailable'});

        fireEvent(window, new Event('online'));
        await screen.findByRole('img', {name: 'Account unavailable'});
        fireEvent(document, new Event('visibilitychange'));

        expect(await screen.findByRole('button', {name: 'Account menu'})).toBeInTheDocument();
    });

    test.each([
        {state: 'signed in', user: currentUser()},
        {state: 'signed out', user: null},
    ])('keeps the loaded $state state on network and visibility events', async ({user}) => {
        vi.mocked(getCurrentUser).mockResolvedValue(user);
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const control = await screen.findByRole(user ? 'button' : 'link', {name: user ? 'Account menu' : 'Sign in'});

        vi.mocked(getCurrentUser).mockRejectedValue(new TypeError('Network error'));
        await act(async () => {
            window.dispatchEvent(new Event('online'));
            document.dispatchEvent(new Event('visibilitychange'));
        });

        expect(control).toBeInTheDocument();
        expect(screen.queryByRole('img', {name: 'Account unavailable'})).not.toBeInTheDocument();
    });

    test('can retry sign-out after a temporary network failure', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        vi.mocked(signOut).mockRejectedValueOnce(new TypeError('Network error')).mockResolvedValue('signed-out');
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        await userEvent.click(await screen.findByRole('button', {name: 'Account menu'}));
        await userEvent.click(screen.getByRole('menuitem', {name: 'Log out'}));
        expect(await screen.findByRole('alert')).toHaveTextContent('Sign-out failed. Please try again.');

        await userEvent.click(screen.getByRole('menuitem', {name: 'Log out'}));

        expect(await screen.findByRole('link', {name: 'Sign in'})).toBeInTheDocument();
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });

    test('preserves the query and anchor when starting sign-in', async () => {
        window.history.replaceState(null, '', '/search?q=C%2B%2B#results');
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        const link = await screen.findByRole('link', {name: 'Sign in'});
        expect(link).toHaveAttribute('href', signInUrl('/search?q=C%2B%2B#results'));
    });

    test('opens with the mouse without focusing Log out, then supports opening with the keyboard', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const trigger = await screen.findByRole('button', {name: 'Account menu'});

        await userEvent.click(trigger);
        expect(screen.getByRole('menuitem', {name: 'Log out'})).not.toHaveFocus();

        await userEvent.keyboard('{Escape}');
        await waitFor(() => expect(trigger).toHaveFocus());
        await userEvent.keyboard('{Enter}');

        await waitFor(() => expect(screen.getByRole('menu', {name: 'Account menu'})).toHaveFocus());
    });

    test.each(['{Enter}', ' '])('pressing %s twice opens the account menu without signing out', async key => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const trigger = await screen.findByRole('button', {name: 'Account menu'});
        trigger.focus();

        await userEvent.keyboard(key);
        await waitFor(() => expect(screen.getByRole('menu', {name: 'Account menu'})).toHaveFocus());
        await userEvent.keyboard(key);

        expect(screen.getByRole('menuitem', {name: 'Log out'})).toBeInTheDocument();
        expect(signOut).not.toHaveBeenCalled();
    });

    test('signs out with the keyboard after moving to Log out', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const trigger = await screen.findByRole('button', {name: 'Account menu'});
        trigger.focus();
        await userEvent.keyboard('{Enter}');
        await waitFor(() => expect(screen.getByRole('menu', {name: 'Account menu'})).toHaveFocus());

        await userEvent.keyboard('{ArrowDown}');
        expect(screen.getByRole('menuitem', {name: 'Log out'})).toHaveFocus();
        await userEvent.keyboard('{Enter}');

        expect(await screen.findByRole('link', {name: 'Sign in'})).toBeInTheDocument();
    });

    test('holding Enter on Log out sends one sign-out request', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        vi.mocked(signOut).mockReturnValue(new Promise(() => {}));
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        await userEvent.click(await screen.findByRole('button', {name: 'Account menu'}));
        await userEvent.keyboard('{ArrowDown}');

        await userEvent.keyboard('{Enter>5/}');

        expect(signOut).toHaveBeenCalledOnce();
    });

    test.each(['{Tab}', '{Shift>}{Tab}{/Shift}'])('closes the account menu on %s', async key => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const trigger = await screen.findByRole('button', {name: 'Account menu'});
        trigger.focus();
        await userEvent.keyboard('{Enter}');
        await waitFor(() => expect(screen.getByRole('menu', {name: 'Account menu'})).toHaveFocus());

        await userEvent.keyboard(key);

        await waitFor(() => expect(screen.queryByRole('menu', {name: 'Account menu'})).not.toBeInTheDocument());
        expect(trigger).toHaveAttribute('aria-expanded', 'false');
    });

    test('closes the account menu with Escape and returns focus to its trigger', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const trigger = await screen.findByRole('button', {name: 'Account menu'});
        await userEvent.click(trigger);
        expect(screen.getByRole('menuitem', {name: 'Log out'})).toBeInTheDocument();

        await userEvent.keyboard('{Escape}');

        await waitFor(() => expect(screen.queryByRole('menuitem', {name: 'Log out'})).not.toBeInTheDocument());
        expect(trigger).toHaveFocus();
    });

    test('exposes an account menu with menu items instead of list items or options', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await userEvent.click(await screen.findByRole('button', {name: 'Account menu'}));

        const menu = within(screen.getByRole('menu', {name: 'Account menu'}));
        expect(menu.getByRole('menuitem', {name: 'Log out'})).toBeInTheDocument();
        expect(menu.queryByRole('listitem')).not.toBeInTheDocument();
        expect(menu.queryByRole('option')).not.toBeInTheDocument();
    });

    test('falls back to initials when the avatar cannot load', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser({avatarUrl: 'https://example.com/avatar'}));
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);
        const trigger = await screen.findByRole('button', {name: 'Account menu'});
        const avatar = trigger.querySelector('img');
        expect(avatar).toHaveAttribute('src', 'https://example.com/avatar');

        fireEvent.error(avatar!);
        await userEvent.click(trigger);

        expect(trigger.querySelector('img')).not.toBeInTheDocument();
        expect(trigger).toHaveTextContent('JD');
        expect(screen.getByText('Jane Doe')).toBeInTheDocument();
    });

    test('returns from a cancelled sign-in without a notification', async () => {
        window.history.replaceState(null, '', '/search?q=ktor&signInError=cancelled#top');
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        await screen.findByRole('link', {name: 'Sign in'});

        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
        expect(window.location.pathname + window.location.search + window.location.hash).toBe('/search?q=ktor#top');
    });

    test.each([
        ['expired', 'Your sign-in attempt expired. Please try again.'],
        ['failed', 'Sign-in failed. Please try again.'],
        ['unexpected', 'Sign-in failed. Please try again.'],
        ['__proto__', 'Sign-in failed. Please try again.'],
        ['constructor', 'Sign-in failed. Please try again.'],
        ['toString', 'Sign-in failed. Please try again.'],
    ])('reports a %s sign-in once and drops it from the address', async (error, message) => {
        window.history.replaceState(null, '', `/search?q=ktor&signInError=${error}#top`);
        render(<AuthenticationProvider><AuthControl/></AuthenticationProvider>);

        expect(await screen.findByRole('alert')).toHaveTextContent(message);
        expect(window.location.pathname + window.location.search + window.location.hash).toBe('/search?q=ktor#top');

        await userEvent.click(screen.getByRole('button', { name: 'Close notification' }));
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });
});
