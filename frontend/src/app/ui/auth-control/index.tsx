'use client'

import cn from 'classnames';
import {usePathname} from 'next/navigation';
import React, {MouseEvent, useCallback, useEffect, useState} from 'react';
import {Button} from '@rescui/button';
import {CloseIcon, EnterIcon, ExitIcon} from '@rescui/icons';
import {textCn} from '@rescui/typography';

import {getCurrentUser, getSignInUrl, signOut} from '@/app/api';

import styles from './styles.module.css';

const SIGN_IN_ERROR_PARAMETER = 'signInError';
const TOAST_TIMEOUT_MS = 8000;

const SIGN_IN_ERROR_MESSAGES: Record<string, string> = {
    cancelled: 'Sign-in was cancelled.',
    failed: 'Sign-in failed. Please try again.',
};
const SIGN_OUT_ERROR_MESSAGE = 'Sign-out failed. Please try again.';

// 'unavailable' covers a backend with auth disabled: the control stays hidden.
type AuthStatus = 'loading' | 'signed-in' | 'signed-out' | 'unavailable';

// The path and query to come back to after sign-in, without a leftover error from a previous attempt.
function currentReturnTo(): string {
    const url = new URL(window.location.href);
    url.searchParams.delete(SIGN_IN_ERROR_PARAMETER);
    return url.pathname + url.search;
}

// Reads the error the sign-in callback appended to the return URL, then drops it so a reload doesn't repeat it.
function consumeSignInError(): string | null {
    const url = new URL(window.location.href);
    const error = url.searchParams.get(SIGN_IN_ERROR_PARAMETER);
    if (error === null) return null;

    url.searchParams.delete(SIGN_IN_ERROR_PARAMETER);
    window.history.replaceState(window.history.state, '', url.pathname + url.search + url.hash);
    return SIGN_IN_ERROR_MESSAGES[error] ?? SIGN_IN_ERROR_MESSAGES.failed;
}

export default function AuthControl({className}: { className?: string }) {
    const pathname = usePathname();
    const [status, setStatus] = useState<AuthStatus>('loading');
    const [displayName, setDisplayName] = useState<string | null>(null);
    const [toast, setToast] = useState<string | null>(null);

    useEffect(() => {
        let active = true;
        getCurrentUser()
            .then(user => {
                if (!active) return;
                setDisplayName(user?.displayName ?? null);
                setStatus(user ? 'signed-in' : 'signed-out');
            })
            .catch(() => active && setStatus('unavailable'));
        return () => {
            active = false;
        };
    }, []);

    useEffect(() => {
        const error = consumeSignInError();
        if (error) setToast(error);
    }, [pathname]);

    useEffect(() => {
        if (!toast) return;
        const timeout = setTimeout(() => setToast(null), TOAST_TIMEOUT_MS);
        return () => clearTimeout(timeout);
    }, [toast]);

    // The rendered href only knows the path; the query is read at click time so it's never stale.
    const onSignInClick = useCallback((event: MouseEvent<HTMLAnchorElement>) => {
        event.currentTarget.href = getSignInUrl(currentReturnTo());
    }, []);

    const onSignOutClick = useCallback(async () => {
        const signedOut = await signOut().catch(() => false);
        if (signedOut) {
            setStatus('signed-out');
        } else {
            setToast(SIGN_OUT_ERROR_MESSAGE);
        }
    }, []);

    return (
        <>
            {status === 'signed-out' &&
                <a
                    href={getSignInUrl(pathname)}
                    onClick={onSignInClick}
                    className={cn(textCn('rs-link', {mode: 'clear'}), styles.control, className)}
                >
                    <EnterIcon className={styles.icon}/>
                    Sign in
                </a>
            }

            {status === 'signed-in' && displayName &&
                <span title={displayName} className={cn(textCn('rs-text-2'), styles.name)}>{displayName}</span>
            }

            {status === 'signed-in' &&
                <button
                    type="button"
                    onClick={onSignOutClick}
                    className={cn(textCn('rs-link', {mode: 'clear'}), styles.control, styles.button, className)}
                >
                    <ExitIcon className={styles.icon}/>
                    Sign out
                </button>
            }

            {toast &&
                <div role="alert" className={cn(textCn('rs-text-2', {hardness: 'hard'}), styles.toast)}>
                    <span>{toast}</span>
                    <Button
                        onClick={() => setToast(null)}
                        icon={<CloseIcon/>}
                        size={'s'}
                        mode={'clear'}
                        theme={'dark'}
                        aria-label={'Close notification'}
                    />
                </div>
            }
        </>
    );
}
