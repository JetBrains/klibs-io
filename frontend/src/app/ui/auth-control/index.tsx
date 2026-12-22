'use client'

import cn from 'classnames';
import {usePathname, useSearchParams} from 'next/navigation';
import React, {MouseEvent, Suspense, useEffect, useState} from 'react';
import {Button} from '@rescui/button';
import {CloseIcon, ErrorIcon, PersonIcon} from '@rescui/icons';

import {getSignInUrl} from '@/app/api';
import AuthMenu from '@/app/ui/auth-menu';
import useAuthentication from '@/app/ui/auth-control/use-authentication';

import styles from './styles.module.css';

const SIGN_IN_ERROR_PARAMETER = 'signInError';
const TOAST_TIMEOUT_MS = 8000;

const SIGN_IN_FAILED_MESSAGE = 'Sign-in failed. Please try again.';
const SIGN_IN_ERROR_MESSAGES = new Map([
    ['cancelled', 'Sign-in was cancelled.'],
    ['expired', 'Your sign-in attempt expired. Please try again.'],
    ['failed', SIGN_IN_FAILED_MESSAGE],
]);
const SIGN_OUT_ERROR_MESSAGE = 'Sign-out failed. Please try again.';

// The path and query to come back to after sign-in, without a leftover error from a previous attempt.
function currentReturnTo(): string {
    const url = new URL(window.location.href);
    url.searchParams.delete(SIGN_IN_ERROR_PARAMETER);
    return url.pathname + url.search + url.hash;
}

// Reads the error the sign-in callback appended to the return URL, then drops it so a reload doesn't repeat it.
function consumeSignInError(): string | null {
    const url = new URL(window.location.href);
    const error = url.searchParams.get(SIGN_IN_ERROR_PARAMETER);
    if (error === null) return null;

    url.searchParams.delete(SIGN_IN_ERROR_PARAMETER);
    window.history.replaceState(window.history.state, '', url.pathname + url.search + url.hash);
    return SIGN_IN_ERROR_MESSAGES.get(error) ?? SIGN_IN_FAILED_MESSAGE;
}

function useNotification(pathname: string, search: string) {
    const [toast, setToast] = useState<string | null>(null);
    useEffect(() => {
        const error = consumeSignInError();
        if (error) setToast(error);
    }, [pathname, search]);
    useEffect(() => {
        if (!toast) return;
        const timeout = setTimeout(() => setToast(null), TOAST_TIMEOUT_MS);
        return () => clearTimeout(timeout);
    }, [toast]);
    return {toast, showToast: setToast, closeToast: () => setToast(null)};
}

function AuthControlContent({className}: { className?: string }) {
    const pathname = usePathname();
    const search = useSearchParams().toString();
    const auth = useAuthentication();
    const {toast, showToast, closeToast} = useNotification(pathname, search);
    const [returnTo, setReturnTo] = useState(pathname);
    useEffect(() => { setReturnTo(currentReturnTo()); }, [pathname, search]);
    function onSignInClick(event: MouseEvent<HTMLAnchorElement>) {
        event.currentTarget.href = getSignInUrl(currentReturnTo());
    }
    async function onSignOut() {
        // A held Enter keeps clicking the item even while it is marked as disabled.
        if (auth.isSigningOut) return;
        closeToast();
        const signedOut = await auth.logout();
        if (!signedOut) showToast(SIGN_OUT_ERROR_MESSAGE);
    }

    return (
        <>
            {auth.status === 'loading' && <LoadingAccountIcon/>}
            {auth.status === 'error' &&
                <span className={styles.control} role="img" aria-label="Account unavailable"
                    title="Unable to load account information">
                    <PersonIcon aria-hidden="true"/>
                </span>
            }
            {auth.status === 'ready' && (
                auth.user ?
                    <AuthMenu user={auth.user} isSigningOut={auth.isSigningOut}
                        onSignOut={onSignOut} className={className}/> :
                    <a href={getSignInUrl(returnTo)} onClick={onSignInClick} aria-label="Sign in" title="Sign in"
                        className={cn(styles.control, className)}>
                        <PersonIcon aria-hidden="true"/>
                    </a>
            )}
            {toast &&
                <div role="alert" className={styles.toast}>
                    <ErrorIcon size="xs" className={styles.toastIcon} aria-hidden="true"/>
                    <span className={styles.toastMessage}>{toast}</span>
                    <Button onClick={closeToast} icon={<CloseIcon size="xs"/>} size="s" mode="clear" theme="dark"
                        className={styles.closeButton}
                        aria-label="Close notification"/>
                </div>
            }
        </>
    );
}

function LoadingAccountIcon() {
    return <span className={styles.placeholder} role="img" aria-label="Loading account">
        <PersonIcon aria-hidden="true"/>
    </span>;
}

export default function AuthControl({className}: { className?: string }) {
    return (
        <Suspense fallback={<LoadingAccountIcon/>}>
            <AuthControlContent className={className}/>
        </Suspense>
    );
}
