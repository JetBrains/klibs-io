'use client'

import {createContext, ReactNode, useCallback, useContext, useEffect, useRef, useState} from 'react';

import {AuthenticationRequiredError, getProjectLikeStatus, setProjectLiked} from '@/app/api';
import {AUTH_ENABLED} from '@/app/constants';
import type {ProjectLikeState} from '@/app/types';
import {useAuthenticationContext} from '@/app/ui/auth-provider';

const MAX_STATUS_PROJECTS = 100;

interface PageProject {
    id: number;
    likesCount: number;
}

const EMPTY_PROJECTS: readonly PageProject[] = [];

interface LoadedLikes {
    projects: readonly PageProject[];
    userId: string;
    status: 'loading' | 'ready' | 'error';
    states: Map<number, {likesCount: number; likedByMe: boolean}>;
}

interface LikesContextValue {
    registerPageProjects: (projects: readonly PageProject[]) => () => void;
    getProjectState: (id: number, fallbackCount: number) => ProjectLikeState;
    status: 'loading' | 'ready' | 'disabled' | 'error';
    savingProjectIds: Set<number>;
    changeLike: (id: number, liked: boolean) => Promise<void>;
}

const LikesContext = createContext<LikesContextValue | undefined>(undefined);

export function useProjectLikes() {
    const likes = useContext(LikesContext);
    if (!likes) throw new Error('ProjectLikesProvider is required');
    return likes;
}

export function useProjectLikesPage(projects: readonly PageProject[]) {
    const registerPageProjects = useContext(LikesContext)?.registerPageProjects;
    useEffect(() => registerPageProjects?.(projects), [registerPageProjects, projects]);
}

// Loading more results appends projects to the same list; any other change is a new page.
function startsWithProjects(projects: readonly PageProject[], previous: readonly PageProject[]) {
    return projects === previous || previous.every((project, index) => project === projects[index]);
}

async function loadStatuses(projects: readonly PageProject[]) {
    const ids = [...new Set(projects.map(project => project.id))];
    const batches = Array.from({length: Math.ceil(ids.length / MAX_STATUS_PROJECTS)}, (_, i) =>
        ids.slice(i * MAX_STATUS_PROJECTS, (i + 1) * MAX_STATUS_PROJECTS));
    return (await Promise.all(batches.map(batch => getProjectLikeStatus(batch)))).flat();
}

function EnabledProjectLikesProvider({children}: {children: ReactNode}) {
    const auth = useAuthenticationContext();
    const {expireSession} = auth;
    const userId = auth.status === 'ready' ? auth.user?.userId : undefined;
    const [pageProjects, setPageProjects] = useState(EMPTY_PROJECTS);
    const [loaded, setLoaded] = useState<LoadedLikes>();
    const [savingProjectIds, setSavingProjectIds] = useState(new Set<number>());
    const savingProjectsRef = useRef(new Set<number>());
    const writesStarted = useRef(0);
    if (loaded && !startsWithProjects(pageProjects, loaded.projects)) setLoaded(undefined);
    // Appended projects need only their own statuses; a refresh or another account needs all of them.
    const loadedCount = loaded?.status === 'ready' && loaded.userId === userId ? loaded.projects.length : 0;
    const currentPageLoaded = loaded?.projects === pageProjects && loaded?.userId === userId;
    const needsLoad = !currentPageLoaded || loaded?.status === 'loading';
    const reload = useCallback(() => setLoaded(current => current ? {...current, status: 'loading'} : current), []);

    const registerPageProjects = useCallback((projects: readonly PageProject[]) => {
        setPageProjects(projects);
        return () => setPageProjects(current => current === projects ? EMPTY_PROJECTS : current);
    }, []);

    useEffect(() => {
        if (!userId || !pageProjects.length || savingProjectsRef.current.size || !needsLoad) return;
        let active = true;
        const writesBeforeLoad = writesStarted.current;
        loadStatuses(pageProjects.slice(loadedCount))
            .then(states => {
                if (!active || writesStarted.current !== writesBeforeLoad) return;
                setLoaded(current => ({
                    projects: pageProjects,
                    userId,
                    status: 'ready',
                    states: new Map([
                        ...(loadedCount && current ? current.states : []),
                        ...states.map(({projectId, ...state}) => [projectId, state] as const),
                    ]),
                }));
            })
            .catch(error => {
                if (!active || writesStarted.current !== writesBeforeLoad) return;
                if (error instanceof AuthenticationRequiredError) expireSession();
                else setLoaded(current => ({
                    projects: pageProjects,
                    userId,
                    status: 'error',
                    states: current?.userId === userId ? current.states : new Map(),
                }));
            });
        return () => { active = false; };
    }, [userId, pageProjects, loadedCount, savingProjectIds.size, needsLoad, expireSession]);

    useEffect(() => {
        if (!userId || !pageProjects.length) return;
        const onVisibilityChange = () => {
            if (document.visibilityState === 'visible') reload();
        };
        window.addEventListener('online', reload);
        document.addEventListener('visibilitychange', onVisibilityChange);
        return () => {
            window.removeEventListener('online', reload);
            document.removeEventListener('visibilitychange', onVisibilityChange);
        };
    }, [userId, pageProjects, reload]);

    async function changeLike(id: number, liked: boolean) {
        if (savingProjectsRef.current.has(id)) return;
        savingProjectsRef.current.add(id);
        writesStarted.current++;
        setSavingProjectIds(new Set(savingProjectsRef.current));
        try {
            await auth.runAuthenticatedAction(async user => {
                const result = await setProjectLiked(id, liked);
                const state = {likesCount: result.likesCount, likedByMe: result.likedByMe};
                setLoaded(current => current?.userId === user.userId ? {
                    ...current,
                    states: new Map(current.states).set(id, state),
                } : current);
            });
        } catch {
            reload();
        } finally {
            savingProjectsRef.current.delete(id);
            setSavingProjectIds(new Set(savingProjectsRef.current));
        }
    }

    function getStatus(): LikesContextValue['status'] {
        if (auth.status !== 'ready') return auth.status;
        if (!userId) return 'ready';
        return currentPageLoaded ? loaded.status : 'loading';
    }

    function getProjectState(id: number, fallbackCount: number): ProjectLikeState {
        const state = loaded?.states.get(id);
        return {
            projectId: id,
            likesCount: state?.likesCount ?? fallbackCount,
            likedByMe: loaded?.userId === userId && (state?.likedByMe ?? false),
        };
    }

    return <LikesContext.Provider value={{
        registerPageProjects,
        getProjectState,
        status: getStatus(),
        savingProjectIds,
        changeLike,
    }}>
        {children}
    </LikesContext.Provider>;
}

export default function ProjectLikesProvider({children}: {children: ReactNode}) {
    return AUTH_ENABLED ? <EnabledProjectLikesProvider>{children}</EnabledProjectLikesProvider> : children;
}
