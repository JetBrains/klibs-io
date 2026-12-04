import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, test, vi } from 'vitest';

import { getCurrentUser, signOut } from '@/app/api';
import { currentUser } from '@/test/fixtures';

import AuthControl from './index';

vi.mock('@/app/api', () => import('@/test/api'));
vi.mock('next/navigation', () => ({ usePathname: () => window.location.pathname }));

const signInUrl = (returnTo: string) =>
    `https://api.klibs.test/auth/hub/sign-in?returnTo=${encodeURIComponent(returnTo)}`;

describe('AuthControl', () => {
    beforeEach(() => {
        window.history.replaceState(null, '', '/search?q=ktor');
        vi.mocked(getCurrentUser).mockReset().mockResolvedValue(null);
        vi.mocked(signOut).mockReset().mockResolvedValue(true);
    });

    test('offers sign-in that returns to the current page', async () => {
        render(<AuthControl/>);

        const link = await screen.findByRole('link', { name: 'Sign in' });
        link.addEventListener('click', event => event.preventDefault());
        await userEvent.click(link);

        expect(link).toHaveAttribute('href', signInUrl('/search?q=ktor'));
    });

    test('signs out a signed-in user', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        render(<AuthControl/>);

        await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }));

        expect(await screen.findByRole('link', { name: 'Sign in' })).toBeInTheDocument();
        expect(screen.queryByText('Jane Doe')).not.toBeInTheDocument();
    });

    test('shows the display name of a signed-in user', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser({ displayName: 'Jane Doe' }));
        render(<AuthControl/>);

        expect(await screen.findByText('Jane Doe')).toBeInTheDocument();
    });

    test('signs in a user without a display name', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser({ displayName: null }));
        render(<AuthControl/>);

        expect(await screen.findByRole('button', { name: 'Sign out' })).toBeInTheDocument();
        expect(screen.queryByText('Jane Doe')).not.toBeInTheDocument();
    });

    test('keeps the user signed in when sign-out fails', async () => {
        vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
        vi.mocked(signOut).mockResolvedValue(false);
        render(<AuthControl/>);

        await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }));

        expect(await screen.findByRole('alert')).toHaveTextContent('Sign-out failed. Please try again.');
        expect(screen.getByRole('button', { name: 'Sign out' })).toBeInTheDocument();
    });

    test('stays hidden when auth is unavailable on the backend', async () => {
        vi.mocked(getCurrentUser).mockRejectedValue(new Error('404'));
        render(<AuthControl/>);

        await vi.waitFor(() => expect(getCurrentUser).toHaveBeenCalled());

        expect(screen.queryByRole('link', { name: 'Sign in' })).not.toBeInTheDocument();
        expect(screen.queryByRole('button', { name: 'Sign out' })).not.toBeInTheDocument();
    });

    test.each([
        ['cancelled', 'Sign-in was cancelled.'],
        ['failed', 'Sign-in failed. Please try again.'],
        ['unexpected', 'Sign-in failed. Please try again.'],
    ])('reports a %s sign-in once and drops it from the address', async (error, message) => {
        window.history.replaceState(null, '', `/search?q=ktor&signInError=${error}#top`);
        render(<AuthControl/>);

        expect(await screen.findByRole('alert')).toHaveTextContent(message);
        expect(window.location.pathname + window.location.search + window.location.hash).toBe('/search?q=ktor#top');

        await userEvent.click(screen.getByRole('button', { name: 'Close notification' }));
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });
});
