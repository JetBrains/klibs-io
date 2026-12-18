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

    const logout = useCallback(async () => {
        setIsSigningOut(true);
        const signedOut = await signOut().catch(() => false);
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
