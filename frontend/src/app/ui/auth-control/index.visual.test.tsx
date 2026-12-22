import { render } from 'vitest-browser-react';
import { page, userEvent } from 'vitest/browser';
import { beforeEach, expect, test, vi } from 'vitest';

import { getCurrentUser, signOut } from '@/app/api';
import { currentUser } from '@/test/fixtures';
import { setNavigation } from '@/test/next-navigation';
import Navbar from '@/app/ui/navbar';
import AuthenticationProvider from '@/app/ui/auth-provider';

vi.mock('@/app/api', () => import('@/test/api'));
vi.mock('@/app/constants', async (importOriginal) => ({
    ...await importOriginal<typeof import('@/app/constants')>(),
    AUTH_ENABLED: true,
}));

beforeEach(() => {
    window.history.replaceState(null, '', '/');
    vi.mocked(getCurrentUser).mockReset().mockResolvedValue(null);
    vi.mocked(signOut).mockReset().mockResolvedValue('signed-out');
});

const renderNavbar = (pathname: string) => {
    setNavigation({ pathname });
    return render(
        <div style={{ minHeight: 560 }}>
            <AuthenticationProvider><Navbar/></AuthenticationProvider>
        </div>,
    );
};

function expectWithinViewport(element: Element) {
    const bounds = element.getBoundingClientRect();
    expect(bounds.left).toBeGreaterThanOrEqual(0);
    expect(bounds.right).toBeLessThanOrEqual(window.innerWidth);
    expect(bounds.top).toBeGreaterThanOrEqual(0);
    expect(bounds.bottom).toBeLessThanOrEqual(window.innerHeight);
}

test.each([320, 1280])('account icon is visible while the session is loading (%s px)', async width => {
    vi.mocked(getCurrentUser).mockReturnValue(new Promise(() => {}));
    await page.viewport(width, 720);
    await renderNavbar('/');

    const icon = page.getByRole('img', {name: 'Loading account'});
    await expect.element(icon).toBeVisible();
    expect(icon.element().querySelector('svg')).not.toBeNull();
    expectWithinViewport(icon.element());
});

test('navbar on the home page for a signed-out user', async () => {
    await page.viewport(1280, 720);
    await renderNavbar('/');

    await expect.element(page.getByRole('link', {name: 'Sign in'})).toBeVisible();
});

test('navbar on an inner page for a signed-in user', async () => {
    vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
    await page.viewport(1280, 720);
    await renderNavbar('/project/arrow-kt/arrow');

    await page.getByRole('button', {name: 'Account menu'}).click();
    await expect.element(page.getByRole('menuitem', {name: 'Log out'})).toBeVisible();
    await expect.element(page.getByText('Jane Doe')).toBeVisible();
    await expect.element(page.getByRole('menu', {name: 'Account menu'})).toHaveStyle({
        'list-style-type': 'none', margin: '0px', padding: '0px',
    });

    const accountButton = page.getByRole('button', {name: 'Account menu'});
    await accountButton.hover();
    await expect.element(accountButton).toHaveStyle({
        backgroundColor: 'rgba(255, 255, 255, 0.05)',
        boxShadow: 'rgb(255, 255, 255) 0px -2px 0px 0px inset',
    });
    await page.getByText('Jane Doe').hover();
    await expect.element(accountButton).toHaveStyle({backgroundColor: 'rgba(0, 0, 0, 0)', boxShadow: 'none'});
});

test.each([320, 390, 430])('account control reuses the mobile navbar hover (%s px)', async width => {
    await page.viewport(width, 844);
    await renderNavbar('/');
    const signIn = page.getByRole('link', {name: 'Sign in'});
    await expect.element(signIn).toBeVisible();
    const menuButton = page.getByTestId('mobile-menu-button');
    const header = page.getByRole('navigation', {name: 'main navigation'}).element().getBoundingClientRect();
    const accountBounds = signIn.element().getBoundingClientRect();
    expect(accountBounds.top).toBeGreaterThanOrEqual(header.top);
    expect(accountBounds.bottom).toBeLessThanOrEqual(header.bottom);

    await menuButton.hover();
    const menuHover = getComputedStyle(menuButton.element());
    const backgroundColor = menuHover.backgroundColor;
    const boxShadow = menuHover.boxShadow;
    await signIn.hover();
    await expect.element(signIn).toHaveStyle({backgroundColor, boxShadow});
});

test.each([320, 390, 430])('sign-in failure notification on a phone (%s px)', async width => {
    window.history.replaceState(null, '', '/?signInError=failed');
    await page.viewport(width, 844);
    await renderNavbar('/');

    const alert = page.getByRole('alert');
    await expect.element(alert).toHaveTextContent('Sign-in failed. Please try again.');
    expectWithinViewport(alert.element());
    await expect.element(alert).toHaveStyle({borderRadius: '8px', backgroundColor: 'rgb(43, 45, 48)'});
});

test.each([320, 390, 430])('account menu on a phone (%s px)', async width => {
    vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
    await page.viewport(width, 844);
    await renderNavbar('/project/arrow-kt/arrow');

    await page.getByRole('button', {name: 'Account menu'}).click();

    await expect.element(page.getByText('jane@example.com')).toBeVisible();
    await expect.element(page.getByRole('button', {name: 'Account menu'})).toHaveTextContent('JD');
    const logout = page.getByRole('menuitem', {name: 'Log out'});
    await expect.element(logout).toHaveStyle({backgroundColor: 'rgba(0, 0, 0, 0)'});
    await logout.hover();
    await expect.element(logout).toHaveStyle({
        backgroundColor: 'rgba(255, 255, 255, 0.05)', color: 'rgb(255, 255, 255)',
    });
    await page.getByText('Jane Doe').hover();
    await expect.element(logout).toHaveStyle({backgroundColor: 'rgba(0, 0, 0, 0)'});
    await expect.element(page.getByRole('menuitem', {name: 'Log out'})).toBeVisible();
    expectWithinViewport(page.getByRole('menu', {name: 'Account menu'}).element());
});

test('pressing a key before hovering Log out does not leave a clipped focus ring', async () => {
    vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
    await page.viewport(1280, 720);
    await renderNavbar('/');
    await page.getByRole('button', {name: 'Account menu'}).click();
    const logout = page.getByRole('menuitem', {name: 'Log out'});
    await expect.element(logout).toBeVisible();

    await userEvent.keyboard('{Shift}');
    await logout.hover();

    await expect.element(logout).toHaveFocus();
    expect(logout.element().matches(':focus-visible')).toBe(true);
    await expect.element(logout).toHaveStyle({
        backgroundColor: 'rgba(255, 255, 255, 0.05)', boxShadow: 'none',
    });
});

test('sign-out failure notification on a phone', async () => {
    vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
    vi.mocked(signOut).mockResolvedValue('failed');
    await page.viewport(390, 844);
    await renderNavbar('/project/arrow-kt/arrow');

    await page.getByRole('button', {name: 'Account menu'}).click();
    await page.getByRole('menuitem', {name: 'Log out'}).click();

    const alert = page.getByRole('alert');
    await expect.element(alert).toHaveTextContent('Sign-out failed. Please try again.');
    expectWithinViewport(alert.element());
    await expect.element(alert).toHaveStyle({borderRadius: '8px', backgroundColor: 'rgb(43, 45, 48)'});
});

test('navbar shows a non-interactive account indicator after a temporary failure', async () => {
    vi.mocked(getCurrentUser).mockRejectedValue(new TypeError('Network error'));
    await page.viewport(1280, 720);
    await renderNavbar('/');

    await expect.element(page.getByRole('img', {name: 'Account unavailable'})).toBeVisible();
    await expect.element(page.getByRole('button', {name: 'Retry account check'})).not.toBeInTheDocument();
});

test('navbar survives an inherited property name in signInError', async () => {
    window.history.replaceState(null, '', '/?signInError=__proto__');
    await page.viewport(1280, 720);
    await renderNavbar('/');

    await expect.element(page.getByRole('navigation', {name: 'main navigation'})).toBeVisible();
    await expect.element(page.getByRole('alert')).toHaveTextContent('Sign-in failed. Please try again.');
});
