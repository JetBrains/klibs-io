'use client'

import {createContext, ReactNode, useCallback, useContext, useEffect, useState} from 'react';

import {AuthenticationRequiredError} from '@/app/api';
import {AUTH_ENABLED} from '@/app/constants';
import type {CurrentUser} from '@/app/types';
import useAuthentication from '@/app/ui/auth-provider/use-authentication';

const NOTIFICATION_TIMEOUT_MS = 8000;
const SIGN_IN_REQUIRED_MESSAGE = 'Please sign in to continue.';

type Authentication = ReturnType<typeof useAuthentication> & {
    notification: string | null;
    showNotification: (message: string) => void;
    closeNotification: () => void;
    runAuthenticatedAction: <T>(action: (user: CurrentUser) => Promise<T>) => Promise<T | undefined>;
};

const AuthenticationContext = createContext<Authentication | undefined>(undefined);

export function useAuthenticationContext() {
    const auth = useContext(AuthenticationContext);
    if (!auth) throw new Error('AuthenticationProvider is required');
    return auth;
}

function EnabledAuthenticationProvider({children}: {children: ReactNode}) {
    const auth = useAuthentication();
    const [notification, setNotification] = useState<string | null>(null);
    const showNotification = useCallback((message: string) => setNotification(message), []);
    const closeNotification = useCallback(() => setNotification(null), []);

    useEffect(() => {
        if (!notification) return;
        const timeout = setTimeout(closeNotification, NOTIFICATION_TIMEOUT_MS);
        return () => clearTimeout(timeout);
    }, [notification, closeNotification]);

    async function runAuthenticatedAction<T>(action: (user: CurrentUser) => Promise<T>): Promise<T | undefined> {
        if (auth.isSigningOut) return;
        const user = await auth.getUserForAction();
        if (!user) {
            showNotification(SIGN_IN_REQUIRED_MESSAGE);
            return;
        }
        try {
            return await action(user);
        } catch (error) {
            if (!(error instanceof AuthenticationRequiredError)) throw error;
            auth.expireSession();
            showNotification(SIGN_IN_REQUIRED_MESSAGE);
        }
    }

    return <AuthenticationContext.Provider value={{
        ...auth,
        notification,
        showNotification,
        closeNotification,
        runAuthenticatedAction,
    }}>
        {children}
    </AuthenticationContext.Provider>;
}

export default function AuthenticationProvider({children}: {children: ReactNode}) {
    return AUTH_ENABLED ? <EnabledAuthenticationProvider>{children}</EnabledAuthenticationProvider> : children;
}
