import { render } from 'vitest-browser-react';
import { page } from 'vitest/browser';
import { expect, test, vi } from 'vitest';

import { getCurrentUser } from '@/app/api';
import { setNavigation } from '@/test/next-navigation';
import Navbar from '@/app/ui/navbar';

vi.mock('@/app/api', () => import('@/test/api'));
vi.mock('@/app/constants', async (importOriginal) => ({
    ...await importOriginal<typeof import('@/app/constants')>(),
    AUTH_ENABLED: true,
}));

const renderNavbar = (pathname: string) => {
    setNavigation({ pathname });
    return render(
        <div style={{ minHeight: 560 }}>
            <Navbar/>
        </div>,
    );
};

test('navbar on the home page for a signed-out user', async () => {
    await page.viewport(1280, 720);
    await renderNavbar('/');

    await expect.element(page.getByText('Sign in')).toBeVisible();
});

test('navbar on an inner page for a signed-in user', async () => {
    vi.mocked(getCurrentUser).mockResolvedValue({ userId: '7b0c4f5e-1f9a-4d3c-9a57-0f3e2b1c8d4a' });
    await page.viewport(1280, 720);
    await renderNavbar('/project/arrow-kt/arrow');

    await expect.element(page.getByText('Sign out')).toBeVisible();
});

test('navbar on a phone after a cancelled sign-in', async () => {
    window.history.replaceState(null, '', '/?signInError=cancelled');
    await page.viewport(390, 844);
    await renderNavbar('/');

    await expect.element(page.getByRole('alert')).toHaveTextContent('Sign-in was cancelled.');
});
