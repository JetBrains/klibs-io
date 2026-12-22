import {
    CategoriesResponse,
    CompareProjectResponse,
    CurrentUser,
    PackageDetails,
    PackageOverview,
    PackageSearchResults,
    ProjectDetails,
    ProjectLikeState,
    ProjectReference,
    ProjectSearchResults,
    SearchPackagesRequest,
    SearchParams,
    SearchProjectsRequest,
    TagsStats,
    toTargetGroupFilters
} from "@/app/types";

export const getProjectById = async(id: number) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/project/${id}/details`, {
        next: { revalidate: 600 }
    });

    return await res.json() as ProjectDetails;
}

export class NotFoundException {
    public res: Response;

    constructor(res: Response) {
        this.res = res;
    }
}

export type ProjectDetailsResp = ProjectDetails | NotFoundException;

export const getProjectDetails = async(ownerLogin: string, projectName: string): Promise<ProjectDetailsResp> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/project/${ownerLogin}/${projectName}/details`, {
        next: { revalidate: 600 }
    });
    if (!res.ok) {
        if (res.status === 404) return new NotFoundException(res);
    }

    return await res.json() as ProjectDetails;
}

export const getProjectPackages = async(ownerLogin: string, projectName: string) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/project/${ownerLogin}/${projectName}/packages`, {
        next: { revalidate: 600 }
    });

    return await res.json() as PackageOverview[];
}

export const getProjectReadme = async(ownerLogin: string, projectName: string): Promise<string> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/project/${ownerLogin}/${projectName}/readme/markdown`, {
        next: { revalidate: 86400 }
    });

    const text = await res.text();


    return text.toString();
}

export const getPackageDetails = async(groupId: string, artifactId: string) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/package/${groupId}/${artifactId}/details`, {
        next: { revalidate: 600 }
    });

    return await res.json() as PackageDetails;
}

export const getPackageVersionDetails = async(groupId: string, artifactId: string, version: string) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/package/${groupId}/${artifactId}/${version}/details`, {
        next: { revalidate: 600 }
    });

    return await res.json() as PackageDetails;
}

export const getPackageVersions = async(groupId: string, artifactId: string) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/package/${groupId}/${artifactId}/versions`, {
        next: { revalidate: 600 }
    });

    return await res.json() as PackageOverview[];
}

export const getGroupArtifacts = async(groupId: string) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/package/${groupId}/artifacts`, {
        next: { revalidate: 600 }
    });

    return await res.json() as PackageOverview[];
}

export const getOwnerDetails = async<T>(login: string) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/owner/${login}/details`, {
        next: { revalidate: 600 }
    });

    return await res.json() as T;
}

export const searchProjects = async(searchParams: SearchParams) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/search/projects?${toPageParams(searchParams)}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(toSearchProjectsRequest(searchParams))
    });

    return await res.json() as ProjectSearchResults[];
}

export const searchPackages = async(searchParams: SearchParams) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/search/packages?${toPageParams(searchParams)}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(toSearchPackagesRequest(searchParams))
    });

    return await res.json() as PackageSearchResults[];
}

// Returns projects in the requested order, or null if any of them can't be compared
export const compareProjects = async(projects: ProjectReference[]): Promise<CompareProjectResponse[] | null> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/compare/projects`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ projects }),
        next: { revalidate: 600 }
    });
    if (!res.ok) return null;

    const compared = await res.json() as CompareProjectResponse[];
    return projects.flatMap(ref => compared.filter(
        it => it.ownerLogin === ref.ownerLogin && it.projectName === ref.projectName
    ));
}

export const getTagsStats = async ({ limit }: { limit?: number}) => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/tags/stats${limit ? `?limit=${limit}` : ''}`, {
        next: { revalidate: 600 }
    });

    if (res.status !== 200) {
        return null;
    }

    return await res.json() as TagsStats;
}

export const getProjectsCount = async (): Promise<string> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/tags/stats?limit=0`, {
        next: { revalidate: 86400 }
    });
    const data = await res.json() as TagsStats;
    const rounded = Math.floor(data.totalProjectsCount / 100) * 100;
    return String(rounded);
};

export const getCategoriesWithProjects = async (): Promise<CategoriesResponse | null> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/categories/projects`, {
        next: { revalidate: 3600 }
    });

    if (res.status !== 200) {
        return null;
    }

    return await res.json() as CategoriesResponse;
};

// Auth calls run in the browser only: the session cookie lives on the API host, so SSR fetches never carry it.
export const getSignInUrl = (returnTo: string) =>
    `${process.env.NEXT_PUBLIC_API_URL}/auth/hub/sign-in?returnTo=${encodeURIComponent(returnTo)}`;

// null means signed out; undefined means auth is disabled. Other failures can be retried.
export const getCurrentUser = async (): Promise<CurrentUser | null | undefined> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/auth/current-user`, {
        credentials: 'include',
        cache: 'no-store'
    });
    if (res.status === 401) return null;
    if (res.status === 404) return undefined;
    if (!res.ok) throw new Error(`Current user request failed with ${res.status}`);

    return await res.json() as CurrentUser;
};

export const signOut = async (): Promise<'signed-out' | 'redirecting' | 'failed'> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/auth/sign-out`, {
        method: 'POST',
        credentials: 'include'
    });

    // Hub must receive a browser navigation to end its own session.
    const logoutUrl = res.headers.get('Location');
    if (res.ok && logoutUrl) {
        window.location.assign(logoutUrl);
        return 'redirecting';
    }
    return res.ok ? 'signed-out' : 'failed';
};

// Paging stays in the query string on both search endpoints; everything else moves to the body.
function toPageParams(searchParams: SearchParams): string {
    const pageParams = new URLSearchParams({ page: String(searchParams.page || 1) });
    if (searchParams.limit) {
        pageParams.set("limit", String(searchParams.limit));
    }

    return pageParams.toString();
}

function toSearchProjectsRequest(searchParams: SearchParams): SearchProjectsRequest {
    const request: SearchProjectsRequest = {
        sortBy: searchParams.sort || "relevance",
        tags: searchParams.tags || [],
        markers: searchParams.markers || [],
        targetGroupFilters: toTargetGroupFilters(searchParams.platforms)
    };

    // Only the nullable fields may be omitted.
    if (searchParams.query) request.query = searchParams.query;
    if (searchParams.owner) request.owner = searchParams.owner;

    return request;
}

// Packages have no tags or markers.
function toSearchPackagesRequest(searchParams: SearchParams): SearchPackagesRequest {
    const request: SearchPackagesRequest = {
        sortBy: searchParams.sort || "relevance",
        targetGroupFilters: toTargetGroupFilters(searchParams.platforms)
    };

    if (searchParams.query) request.query = searchParams.query;
    if (searchParams.owner) request.owner = searchParams.owner;

    return request;
}

export class AuthenticationRequiredError extends Error {}

function checkUserActionResponse(response: Response): void {
    if (response.status === 401) throw new AuthenticationRequiredError();
    if (!response.ok) throw new Error(`User action failed with ${response.status}`);
}

export const getProjectLikeStatus = async (projectIds: number[]): Promise<ProjectLikeState[]> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/user/project-likes/status`, {
        method: 'POST',
        credentials: 'include',
        cache: 'no-store',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({projectIds}),
    });
    checkUserActionResponse(res);

    return (await res.json() as {projects: ProjectLikeState[]}).projects;
};

export const setProjectLiked = async (projectId: number, liked: boolean): Promise<ProjectLikeState> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/user/project-likes`, {
        method: liked ? 'PUT' : 'DELETE',
        credentials: 'include',
        cache: 'no-store',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({projectId}),
    });
    checkUserActionResponse(res);

    return await res.json() as ProjectLikeState;
};
