import { vi } from 'vitest';

import { CurrentUser, PackageSearchResults, ProjectLikeState, ProjectSearchResults, TagsStats } from '@/app/types';

import { tagsStats } from './fixtures';

// Client components call these directly; every visual test answers them from fixtures.
export const getTagsStats = vi.fn(async (): Promise<TagsStats> => tagsStats());
export const searchProjects = vi.fn(async (): Promise<ProjectSearchResults[]> => []);
export const searchPackages = vi.fn(async (): Promise<PackageSearchResults[]> => []);
export const getSignInUrl = (returnTo: string) =>
    `https://api.klibs.test/auth/hub/sign-in?returnTo=${encodeURIComponent(returnTo)}`;
export const getCurrentUser = vi.fn(async (): Promise<CurrentUser | null | undefined> => null);
export const signOut = vi.fn<typeof import('@/app/api').signOut>(async () => 'signed-out');

export class AuthenticationRequiredError extends Error {}
export const getProjectLikeStatus = vi.fn<(projectIds: number[]) => Promise<ProjectLikeState[]>>(async () => []);
export const setProjectLiked = vi.fn(async (projectId: number, liked: boolean) => ({
    projectId, likesCount: liked ? 25 : 24, likedByMe: liked,
}));
