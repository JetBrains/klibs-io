import {useCallback, useEffect, useState} from 'react';

import {getCurrentUser, signOut} from '@/app/api';
import type {CurrentUser} from '@/app/types';

type AuthenticationState =
    | {status: 'loading' | 'disabled' | 'error'}
    | {status: 'ready'; user: CurrentUser | null};

export default function useAuthentication() {
    const [state, setState] = useState<AuthenticationState>({status: 'loading'});
    const [isSigningOut, setIsSigningOut] = useState(false);

    useEffect(() => {
        if (state.status !== 'loading') return;
        let active = true;
        getCurrentUser()
            .then(user => active && setState(
                user === undefined ? {status: 'disabled'} : {status: 'ready', user},
            ))
            .catch(() => active && setState({status: 'error'}));
        return () => { active = false; };
    }, [state.status]);

    useEffect(() => {
        if (state.status !== 'error') return;
        const retry = () => setState({status: 'loading'});
        const onVisibilityChange = () => {
            if (document.visibilityState === 'visible') retry();
        };
        window.addEventListener('online', retry);
        document.addEventListener('visibilitychange', onVisibilityChange);
        return () => {
            window.removeEventListener('online', retry);
            document.removeEventListener('visibilitychange', onVisibilityChange);
        };
    }, [state.status]);

    useEffect(() => {
        // Back can restore the page exactly as it was left for Hub, still showing the signed-out account.
        const onPageShow = (event: PageTransitionEvent) => {
            if (!event.persisted) return;
            setIsSigningOut(false);
            setState({status: 'loading'});
        };
        window.addEventListener('pageshow', onPageShow);
        return () => window.removeEventListener('pageshow', onPageShow);
    }, []);

    const logout = useCallback(async () => {
        setIsSigningOut(true);
        const result = await signOut().catch(() => 'failed');
        // Keep the current screen while the browser is leaving for Hub.
        if (result === 'redirecting') return true;
        const signedOut = result === 'signed-out';
        if (signedOut) {
            setState({status: 'ready', user: null});
        }
        setIsSigningOut(false);
        return signedOut;
    }, []);

    return {
        ...state,
        isSigningOut, logout,
    };
}
