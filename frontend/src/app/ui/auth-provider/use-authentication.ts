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

    const logout = useCallback(async () => {
        setIsSigningOut(true);
        const signedOut = await signOut().catch(() => false);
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
