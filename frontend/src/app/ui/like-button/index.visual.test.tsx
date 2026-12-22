import {render} from 'vitest-browser-react';
import {ReactNode} from 'react';
import {page} from 'vitest/browser';
import {beforeEach, expect, test, vi} from 'vitest';

import {getCurrentUser, getProjectLikeStatus} from '@/app/api';
import {
    currentUser, featuredProjectDetails, projectLikeState, projectPackages, projectReadme, projectSearchResult,
} from '@/test/fixtures';
import AuthenticationProvider from '@/app/ui/auth-provider';
import ProjectLikesProvider, {useProjectLikesPage} from '@/app/ui/project-likes-provider';
import ProjectCard from '@/app/ui/project-card';
import ProjectCardHorizontal from '@/app/ui/project-card-horizontal';
import Project from '@/app/project/[organization]/[projectName]/project-page-content';
import AuthControl from '@/app/ui/auth-control';
import LikeButton from './index';
import styles from './index.visual.module.css';

vi.mock('@/app/api', () => import('@/test/api'));
vi.mock('@/app/constants', async importOriginal => ({
    ...await importOriginal<typeof import('@/app/constants')>(), AUTH_ENABLED: true,
}));

beforeEach(() => {
    vi.mocked(getCurrentUser).mockResolvedValue(currentUser());
    vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 24})]);
});

test.each([390, 1280])('project card with a saved like (%s px)', async width => {
    await page.viewport(width, 720);
    await render(<AuthenticationProvider><ProjectLikesProvider>
        <LikesPage projects={[projectSearchResult()]}>
            <div className={styles.cardPreview}>
                <ProjectCard featuredProject={projectSearchResult()}/>
            </div>
        </LikesPage>
    </ProjectLikesProvider></AuthenticationProvider>);
    const like = page.getByRole('button', {name: 'Unlike project'});
    await expect.element(like).toBeEnabled();
    await expect.element(like).toHaveTextContent('24');
});

test.each([390, 1280])('horizontal project card with a saved like (%s px)', async width => {
    await page.viewport(width, 720);
    await render(<AuthenticationProvider><ProjectLikesProvider>
        <LikesPage projects={[projectSearchResult()]}>
            <div className={styles.horizontalPreview}><ProjectCardHorizontal project={projectSearchResult()}/></div>
        </LikesPage>
    </ProjectLikesProvider></AuthenticationProvider>);
    await expect.element(page.getByRole('button', {name: 'Unlike project'})).toBeEnabled();
});


test.each([
    {likedByMe: false, hover: false},
    {likedByMe: false, hover: true},
    {likedByMe: true, hover: false},
    {likedByMe: true, hover: true},
])('like appearance: selected=$likedByMe, hover=$hover', async ({likedByMe, hover}) => {
    await page.viewport(800, 200);
    vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likedByMe, likesCount: 2456})]);
    await render(<AuthenticationProvider><ProjectLikesProvider>
        <LikesPage projects={[projectSearchResult({likesCount: 2456})]}>
            <div className={styles.cardPreview}><LikeButton projectId={1} likesCount={2456}/></div>
        </LikesPage>
    </ProjectLikesProvider></AuthenticationProvider>);
    const like = page.getByRole('button', {name: likedByMe ? 'Unlike project' : 'Like project'});
    await expect.element(like).toBeEnabled();
    if (hover) await like.hover();
});

test.each([390, 1440])('like next to the edit link on the project page (%s px)', async width => {
    await page.viewport(width, 1000);
    vi.mocked(getProjectLikeStatus).mockResolvedValue([projectLikeState({likesCount: 2456})]);
    await render(<AuthenticationProvider><ProjectLikesProvider>
        <Project initialProject={featuredProjectDetails({likesCount: 2456})} initialPackages={projectPackages()}
            initialReadme={projectReadme()} projectName="arrow"/>
    </ProjectLikesProvider></AuthenticationProvider>);
    await expect.element(page.getByRole('button', {name: 'Unlike project'})).toHaveTextContent('2,456');
    await expect.element(page.getByText('Likes', {exact: true})).not.toBeInTheDocument();
});

test('a guest sees the existing notification style after clicking like', async () => {
    await page.viewport(390, 720);
    vi.mocked(getCurrentUser).mockResolvedValue(null);
    await render(<AuthenticationProvider><ProjectLikesProvider>
        <LikesPage projects={[projectSearchResult()]}>
            <AuthControl/>
            <div className={styles.cardPreview}><ProjectCard featuredProject={projectSearchResult()}/></div>
        </LikesPage>
    </ProjectLikesProvider></AuthenticationProvider>);
    const like = page.getByRole('button', {name: 'Like project'});
    await expect.element(like).toBeEnabled();
    await like.click();
    await expect.element(page.getByRole('alert')).toHaveTextContent('Please sign in to continue.');
});

function LikesPage({projects, children}: {
    projects: ReturnType<typeof projectSearchResult>[];
    children: ReactNode;
}) {
    useProjectLikesPage(projects);
    return children;
}
