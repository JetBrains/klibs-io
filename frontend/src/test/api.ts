import { vi } from 'vitest';

import { CurrentUser, PackageSearchResults, ProjectSearchResults, TagsStats } from '@/app/types';

import { tagsStats } from './fixtures';

// Client components call these directly; every visual test answers them from fixtures.
export const getTagsStats = vi.fn(async (): Promise<TagsStats> => tagsStats());
export const searchProjects = vi.fn(async (): Promise<ProjectSearchResults[]> => []);
export const searchPackages = vi.fn(async (): Promise<PackageSearchResults[]> => []);
export const getSignInUrl = (returnTo: string) =>
    `https://api.klibs.test/auth/hub/sign-in?returnTo=${encodeURIComponent(returnTo)}`;
export const getCurrentUser = vi.fn(async (): Promise<CurrentUser | null | undefined> => null);
export const signOut = vi.fn<typeof import('@/app/api').signOut>(async () => 'signed-out');
