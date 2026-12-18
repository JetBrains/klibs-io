export const GRANT_WINNERS_SLUG = 'grant-winners';
export const JETBRAINS_KOTLIN_OWNER_LOGINS = ['Kotlin', 'JetBrains'] as const;
export const ANDROIDX_OWNER_LOGIN = 'androidx';
export const MAX_COMPARE_ITEMS = 4;
export const HOME_RESET_EVENT = 'klibs:home-reset';
// Hub sign-in UI; the backend must also run with klibs.auth.hub.enabled.
export const AUTH_ENABLED = process.env.NEXT_PUBLIC_AUTH_ENABLED === 'true';
