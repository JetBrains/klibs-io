export const GRANT_WINNERS_SLUG = 'grant-winners';
export const JETBRAINS_KOTLIN_OWNER_LOGINS = ['Kotlin', 'JetBrains'] as const;
export const ANDROIDX_OWNER_LOGIN = 'androidx';
export const MAX_COMPARE_ITEMS = 4;
export const HOME_RESET_EVENT = 'klibs:home-reset';

// Trending ranking parameters shown to users. Keep in sync with klibs.trending in the backend application.yml
// and TrendingScore: window size, min-new, min-pace and the minimum history.
export const TRENDING_WINDOW_DAYS = 14;
export const TRENDING_MIN_NEW_STARS = 10;
export const TRENDING_MIN_HISTORY_WEEKS = 4;
