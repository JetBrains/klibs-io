import {
    CategoriesResponse,
    CompareProjectResponse,
    PackageDetails,
    PackageOverview,
    PackageSearchResults,
    ProjectDetails,
    ProjectReference,
    ProjectSearchResults,
    SearchPackagesRequest,
    SearchParams,
    SearchProjectsRequest,
    TagsStats,
    TrendingResponse,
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
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/readme/project/${ownerLogin}/${projectName}/markdown`, {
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

const REVALIDATE_HOURLY_SECONDS = 60 * 60;

export const getCategoriesWithProjects = async (): Promise<CategoriesResponse | null> => {
    const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/categories/projects`, {
        next: { revalidate: REVALIDATE_HOURLY_SECONDS }
    });

    if (res.status !== 200) {
        return null;
    }

    return await res.json() as CategoriesResponse;
};

export const isTrendingEnabled = () => process.env.NEXT_PUBLIC_TRENDING_ENABLED === "true";

// page starts at 1
export const getTrending = async (page: number, limit: number): Promise<TrendingResponse | null> => {
    if (!isTrendingEnabled()) {
        return null;
    }

    try {
        const res = await fetch(`${process.env.NEXT_PUBLIC_API_URL}/trending?page=${page}&limit=${limit}`, {
            next: { revalidate: REVALIDATE_HOURLY_SECONDS }
        });

        if (res.status !== 200) {
            return null;
        }

        return await res.json() as TrendingResponse;
    } catch {
        // The home page must render without the trending block.
        return null;
    }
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
