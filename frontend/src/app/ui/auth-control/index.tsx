'use client'

import cn from 'classnames';
import {usePathname, useSearchParams} from 'next/navigation';
import React, {MouseEvent, Suspense, useEffect, useState} from 'react';
import {Button} from '@rescui/button';
import {CloseIcon, ErrorIcon, PersonIcon} from '@rescui/icons';

import {getSignInUrl} from '@/app/api';
import AuthMenu from '@/app/ui/auth-menu';
import {useAuthenticationContext} from '@/app/ui/auth-provider';
import {currentReturnTo} from '@/app/helpers';

import styles from './styles.module.css';

const SIGN_IN_ERROR_PARAMETER = 'signInError';

const SIGN_IN_FAILED_MESSAGE = 'Sign-in failed. Please try again.';
const SIGN_IN_EXPIRED_MESSAGE = 'Your sign-in attempt expired. Please try again.';
const SIGN_OUT_ERROR_MESSAGE = 'Sign-out failed. Please try again.';

// Reads the error the sign-in callback appended to the return URL, then drops it so a reload doesn't repeat it.
function consumeSignInError(): string | null {
    const url = new URL(window.location.href);
    const error = url.searchParams.get(SIGN_IN_ERROR_PARAMETER);
    if (error === null) return null;

    url.searchParams.delete(SIGN_IN_ERROR_PARAMETER);
    window.history.replaceState(window.history.state, '', url.pathname + url.search + url.hash);
    if (error === 'cancelled') return null;
    return error === 'expired' ? SIGN_IN_EXPIRED_MESSAGE : SIGN_IN_FAILED_MESSAGE;
}

function AuthControlContent({className}: { className?: string }) {
    const pathname = usePathname();
    const search = useSearchParams().toString();
    const auth = useAuthenticationContext();
    const {notification: toast, showNotification: showToast, closeNotification: closeToast} = auth;
    useEffect(() => {
        const error = consumeSignInError();
        if (error) showToast(error);
    }, [pathname, search, showToast]);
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
                <span className={styles.control} role="img" aria-label="Account unavailable">
                    <PersonIcon aria-hidden="true"/>
                </span>
            }
            {auth.status === 'ready' && (
                auth.user ?
                    <AuthMenu user={auth.user} isSigningOut={auth.isSigningOut}
                        onSignOut={onSignOut} className={className}/> :
                    <a href={getSignInUrl(returnTo)} onClick={onSignInClick} aria-label="Sign in"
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
