import {useCallback, useEffect, useEffectEvent, useRef, useState} from 'react';

import {getCurrentUser, signOut} from '@/app/api';
import type {CurrentUser} from '@/app/types';

type LoadedAccount =
    | {status: 'disabled'}
    | {status: 'ready'; user: CurrentUser | null};
type AuthenticationState = LoadedAccount | {status: 'loading' | 'error'};

export default function useAuthentication() {
    const [state, setState] = useState<AuthenticationState>({status: 'loading'});
    const [isSigningOut, setIsSigningOut] = useState(false);
    const accountRequest = useRef<Promise<LoadedAccount> | undefined>(undefined);

    const loadAccount = useCallback(() => {
        accountRequest.current ??= getCurrentUser()
            .then<LoadedAccount>(user => user === undefined ? {status: 'disabled'} : {status: 'ready', user})
            .finally(() => { accountRequest.current = undefined; });
        return accountRequest.current;
    }, []);

    useEffect(() => {
        if (state.status !== 'loading') return;
        let active = true;
        loadAccount()
            .then(account => active && setState(account))
            .catch(() => active && setState({status: 'error'}));
        return () => { active = false; };
    }, [state.status, loadAccount]);

    const retry = useEffectEvent(() => {
        if (state.status === 'error') setState({status: 'loading'});
    });

    useEffect(() => {
        const onVisibilityChange = () => {
            if (document.visibilityState === 'visible') retry();
        };
        window.addEventListener('online', retry);
        document.addEventListener('visibilitychange', onVisibilityChange);
        return () => {
            window.removeEventListener('online', retry);
            document.removeEventListener('visibilitychange', onVisibilityChange);
        };
    }, []);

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
        if (signedOut) setState({status: 'ready', user: null});
        setIsSigningOut(false);
        return signedOut;
    }, []);

    const expireSession = useCallback(() => setState({status: 'ready', user: null}), []);

    const getUserForAction = useCallback(async () => {
        const account = state.status === 'ready' || state.status === 'disabled' ? state : await loadAccount();
        setState(account);
        if (account.status === 'disabled') throw new Error('Authentication is disabled');
        return account.user;
    }, [state, loadAccount]);

    return {...state, isSigningOut, logout, expireSession, getUserForAction};
}
